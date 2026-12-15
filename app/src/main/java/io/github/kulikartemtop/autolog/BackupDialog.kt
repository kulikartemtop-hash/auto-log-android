package io.github.kulikartemtop.autolog

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.*

@Composable
internal fun BackupDialog(cars: List<Car>, selected: Int, close: () -> Unit,
                          restored: (List<Car>, Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupGarage?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var restartRequired by remember { mutableStateOf(false) }
    val prefs = remember(context) { context.getSharedPreferences("journal", Context.MODE_PRIVATE) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    val bytes = context.captureGarageBackup(cars, selected).encodeBackup()
                    parseGarageBackup(bytes)
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        check(it.readBackupLimited().contentEquals(bytes))
                    }
                }
                message = "Копия сохранена и проверена."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Не удалось сохранить и проверить копию. Не используй этот файл для восстановления." }
            finally { busy = false }
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = null
            preview = null
            try {
                preview = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        parseGarageBackup(it.readBackupLimited())
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Не удалось прочитать копию: файл повреждён, слишком большой или не поддерживается. Данные не изменены." }
            finally { busy = false }
        }
    }

    val pending = preview
    AlertDialog(
        onDismissRequest = {
            if (!busy && !restartRequired) {
                if (preview == null) close() else preview = null
            }
        },
        containerColor = Slate,
        titleContentColor = Paper,
        title = { Title(if (pending == null) "Резервная копия" else "Проверка копии", 22) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pending == null) {
                    Detail("В копию входят все автомобили, записи, заправки, планы, пробег и выбранные обложки. Файл может читать любой, у кого есть к нему доступ.")
                    OutlinedButton({ create.launch("AutoLog-${LocalDate.now()}.json") }, enabled = !busy && !restartRequired,
                        modifier = Modifier.fillMaxWidth()) { Text("Сохранить копию") }
                    OutlinedButton({ open.launch(arrayOf("*/*")) }, enabled = !busy && !restartRequired,
                        modifier = Modifier.fillMaxWidth()) { Text("Выбрать копию") }
                } else {
                    PriceLine("Автомобили", pending.cars.size.toString())
                    PriceLine("Записи журнала", pending.cars.sumOf { it.log.size }.toString())
                    PriceLine("Заправки", pending.cars.sumOf { it.fuel.size }.toString())
                    PriceLine("Плановые расходы", pending.cars.sumOf { it.plans.size }.toString())
                    PriceLine("Показания пробега", pending.cars.sumOf { it.odometer.size }.toString())
                    PriceLine("Обложки", pending.covers.size.toString())
                    pending.cars.getOrNull(pending.selected)?.let { Detail("Выбранный автомобиль: ${it.name}") }
                    HorizontalDivider(color = Line)
                    if (pending.cars.isEmpty()) Detail("В копии нет автомобилей. Восстановление удалит все текущие записи.", Gold)
                    else Detail("Копия заменит текущий гараж целиком, не объединяя записи.")
                    Detail("Если нужно сохранить текущие данные, сначала сохрани их отдельной копией.")
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Detail(it, Gold) }
            }
        },
        confirmButton = {
            if (pending == null) TextButton(close, enabled = !busy && !restartRequired) { Text("Готово") }
            else Button({
                if (!BackupRestoreSession.begin()) return@Button
                busy = true
                message = null
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        withContext(NonCancellable + Dispatchers.IO) {
                            synchronized(GarageFileLock) {
                                val before = context.captureGarageBackup(cars, selected)
                                context.restoreGarageBackup(prefs, before, pending)
                            }
                        }
                        restored(pending.cars, pending.selected)
                    } catch (e: CancellationException) { throw e }
                    catch (_: BackupRecoveryPendingException) {
                        preview = null
                        restartRequired = true
                        message = "Не удалось завершить восстановление. Полностью закрой и снова открой приложение: оно попробует вернуть прежние данные."
                    }
                    catch (_: Exception) {
                        preview = null
                        message = "Не удалось восстановить копию. Прежние данные сохранены."
                    } finally {
                        BackupRestoreSession.end()
                        busy = false
                    }
                }
            }, enabled = !busy) { Text("Заменить данные") }
        },
        dismissButton = {
            if (pending != null) TextButton({ preview = null }, enabled = !busy) { Text("Отмена") }
        }
    )
}
