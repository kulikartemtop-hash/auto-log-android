package io.github.kulikartemtop.autolog

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun ReminderSettingsDialog(dismiss: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ReminderNotifications.enabled(context)) }
    var lead by remember { mutableIntStateOf(ReminderNotifications.lead(context)) }
    var permitted by remember { mutableStateOf(ReminderNotifications.permitted(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted = ReminderNotifications.permitted(context)
        ReminderNotifications.refresh(context)
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permitted = ReminderNotifications.permitted(context)
        ReminderNotifications.refresh(context)
    }
    fun openSettings() {
        val targets = listOf(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderNotifications.CHANNEL_ID),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        )
        targets.firstOrNull { target -> runCatching { settings.launch(target) }.isSuccess }
    }
    fun setEnabled(on: Boolean) {
        enabled = on
        if (on) ReminderNotifications.ensureChannel(context)
        ReminderNotifications.configure(context, on, lead)
        permitted = ReminderNotifications.permitted(context)
        if (on && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Напоминания") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(value = enabled, role = Role.Switch, onValueChange = ::setEnabled),
                    verticalAlignment = Alignment.CenterVertically) {
                    Title("Уведомления", 16, Modifier.weight(1f))
                    Switch(enabled, onCheckedChange = null)
                }
                if (enabled && !permitted) {
                    Detail("Android блокирует уведомления. Разреши их в системных настройках.")
                    TextButton(::openSettings) { Text("Настройки Android") }
                }
                Detail("Напоминать до даты")
                ReminderNotifications.leadOptions.chunked(2).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { days ->
                            FilterChip(
                                selected = lead == days,
                                enabled = enabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    lead = days
                                    ReminderNotifications.configure(context, enabled, days)
                                },
                                label = { Text(if (days == 0) "В день" else "$days дн.", textAlign = TextAlign.Center) }
                            )
                        }
                    }
                }
                Detail("По пробегу напомню, когда сохранишь новый пробег и достигнешь порога. Время доставки уведомления может меняться из-за ограничений Android.")
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Готово") } }
    )
}
