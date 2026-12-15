package io.github.kulikartemtop.autolog

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w320dp-h640dp-xhdpi")
class GarageToolsUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun openTools() = ui.onNodeWithContentDescription("Инструменты гаража").performClick()
    private fun tap(text: String) = ui.onNodeWithText(text).performClick()
    private fun await(text: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun allToolsHaveOneEntryPointEvenWithoutACar() {
        ui.setContent { AutoTheme { Journal(emptyList(), null) { _, _ -> } } }
        openTools()
        ui.onNodeWithText("Инструменты гаража").assertIsDisplayed()
        ui.onNodeWithText("Сервисная книжка").assertIsNotEnabled()
        tap("Напоминания")
        ui.onNodeWithText("Уведомления").assertIsDisplayed()
        tap("Готово")
        tap("Резервная копия")
        ui.onNodeWithText("Сохранить копию").assertIsDisplayed()
        ui.onNodeWithText("Выбрать копию").assertIsDisplayed()
    }

    @Test fun openBackupThenCancelOrReplaceAndPreviewTheCorrectCar() {
        val now = LocalDate.now().toEpochDay()
        val original = Car("Kyron", 81000)
        val first = Car("Lada", 24000)
        val second = Car("Volvo S60", 91000, listOf(Service("Замена масла", now - 1, 90900, "Личная заметка")),
            fuel = listOf(FuelFill(now, 91000, 25_000, 120_000L, true, DriveMode.CITY)))
        val source = File(ui.activity.cacheDir, "restore-scenario.json").apply {
            writeBytes(BackupGarage(listOf(first, second), 1, emptyMap()).encodeBackup())
        }
        val prefs = ui.activity.getSharedPreferences("journal", Context.MODE_PRIVATE)
        val before = Json.encodeToString(listOf(original))
        prefs.edit().putString("cars", before).commit()
        var restored: List<Car>? = null
        ui.setContent { AutoTheme {
            Journal(listOf(original), null, afterRestore = { restored = it }) { _, _ -> }
        } }
        openTools()
        tap("Резервная копия")
        fun pick() {
            tap("Выбрать копию")
            ui.runOnIdle {
                val activity = shadowOf(ui.activity)
                val request = checkNotNull(activity.peekNextStartedActivityForResult())
                check(request.intent.action == Intent.ACTION_OPEN_DOCUMENT)
                activity.receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(source)))
                activity.nextStartedActivityForResult
            }
            await("Заменить данные")
        }
        pick()
        ui.runOnIdle { check(restored == null && prefs.getString("cars", null) == before) }
        tap("Отмена")
        ui.runOnIdle { check(restored == null && prefs.getString("cars", null) == before) }
        pick()
        tap("Заменить данные")
        await("Журнал восстановлен")
        ui.runOnIdle {
            check(restored == listOf(first, second))
            check(prefs.getInt("current", -1) == 1)
            check(Json.decodeFromString<List<Car>>(prefs.getString("cars", null)!!) == listOf(first, second))
        }
        tap("Сервисная книжка")
        ui.onNodeWithText("Записей в истории: 1").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Замена масла").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Личная заметка").assertDoesNotExist()
        ui.onNodeWithContentDescription("Назад").performScrollTo().performClick()
        ui.onNodeWithText("Инструменты гаража").assertExists()
    }
}
