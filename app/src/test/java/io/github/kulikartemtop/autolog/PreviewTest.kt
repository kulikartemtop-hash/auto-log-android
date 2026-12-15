package io.github.kulikartemtop.autolog

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.File
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w412dp-h892dp-xxhdpi")
class PreviewTest {
    @get:Rule val ui = createComposeRule()

    private fun capture(name: String) {
        ui.waitForIdle()
        val shot = ui.onAllNodes(isRoot()).apply { fetchSemanticsNodes() }.let { it[it.fetchSemanticsNodes().lastIndex] }
            .captureToImage().asAndroidBitmap()
        val dir = File("build/previews").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val today = LocalDate.now().toEpochDay()
    private val car = Car("Audi A5", 84620, listOf(
        Service("Замена масла", today - 330, 75000, "Масло и масляный фильтр", today + 16, 85000),
        Service("Замена тормозных колодок", today - 96, 81420),
        Service("Замена фильтра", today - 37, 83340, "Салонный фильтр", today + 120, 95000),
        Service("Шиномонтаж", today - 14, 84070)
    ))

    @Test fun overview() {
        ui.setContent { AutoTheme { Journal(listOf(car), null) { _, _ -> } } }
        capture("garage")
        ui.onNodeWithText("План ТО").performClick()
        ui.onNodeWithText("В плане").assertExists()
        capture("plan")
        ui.onNodeWithText("Журнал").performClick()
        capture("journal")
        ui.onNode(hasSetTextAction()).performTextInput("салонный")
        ui.onNodeWithText("Шиномонтаж").assertDoesNotExist()
        ui.onNodeWithText("Гараж").performClick()
        ui.onNodeWithText("Новая запись").performClick()
        ui.onNodeWithText("Дата работы").assertExists()
        capture("form")
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-xhdpi")
    fun compact() {
        ui.setContent { AutoTheme { Journal(listOf(car.copy(name = "Mercedes-Benz E 220 d")), null) { _, _ -> } } }
        ui.onNodeWithText("Изменить").assertIsDisplayed()
        capture("compact")
    }

    @Test fun welcome() {
        ui.setContent { AutoTheme { Journal(emptyList(), null) { _, _ -> } } }
        capture("welcome")
        ui.onNodeWithText("Добавить автомобиль").performClick()
        ui.onNodeWithText("Добавить в гараж").assertExists()
    }
}
