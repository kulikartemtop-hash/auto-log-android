package io.github.kulikartemtop.autolog

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        ui.waitForIdle()
        val shot = ui.runOnIdle {
            val root = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            WindowInspector.getGlobalWindowViews().filter { it !== root && it.isShown }.forEach { view ->
                val xy = IntArray(2)
                view.getLocationOnScreen(xy)
                canvas.save()
                canvas.translate(xy[0].toFloat(), xy[1].toFloat())
                view.draw(canvas)
                canvas.restore()
            }
            bitmap
        }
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
        ui.onNodeWithText("В плане").performScrollTo().assertExists()
        capture("plan")
        ui.onNodeWithText("Журнал").performClick()
        capture("journal")
        ui.onNode(hasSetTextAction()).performTextInput("салонный")
        ui.onNodeWithText("Шиномонтаж").assertDoesNotExist()
        ui.onNodeWithText("Гараж").performClick()
        ui.onNodeWithText("Новая запись").performClick()
        ui.onNodeWithText("Дата работы").assertExists()
        ui.onNodeWithText("Масло").performClick()
        ui.onNodeWithText("Напомнить о ТО").performClick()
        ui.onNodeWithText("На пробеге, км").performScrollTo()
        ui.onAllNodes(hasSetTextAction())[3].performTextInput("94620")
        ui.onNodeWithText("Сохранить").performScrollTo()
        capture("form")
        ui.onNodeWithText("Сохранить").performClick()
        ui.onNodeWithText("План ТО").performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        ui.onNodeWithText(94620.distance()).assertExists()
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
        ui.onAllNodes(hasSetTextAction())[0].performTextInput("Volvo S60")
        ui.onAllNodes(hasSetTextAction())[1].performTextInput("51000")
        ui.onNodeWithText("Добавить в гараж").performClick()
        ui.onNodeWithText(51000.distance()).assertExists()
    }
}
