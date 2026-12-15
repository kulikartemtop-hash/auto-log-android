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

    private val oil = Bill(100000, listOf(Part("Моторное масло", 200000), Part("Масляный фильтр", 50000)))
    private val paid = Car("Audi A5", 84620, listOf(
        Service("Замена масла", today - 2, 84310, "Масло 5W-30", bill = oil),
        Service("Замена фильтра", today - 1, 84470, bill = Bill(30000, listOf(Part("Салонный фильтр", 85000)))),
        Service("Шиномонтаж", today, 84620, bill = Bill(240000))
    ))

    @Test fun expenseFlow() {
        ui.setContent { AutoTheme { Journal(listOf(paid), null) { _, _ -> } } }
        ui.onNodeWithText("Расходы").performClick()
        ui.onNodeWithText(705000L.rubles()).assertExists()
        capture("expenses")
        ui.onNodeWithText("День").performClick()
        ui.onNodeWithText("Позавчера").performClick()
        check(ui.onAllNodesWithText(350000L.rubles()).fetchSemanticsNodes().isNotEmpty())
        capture("day")
        ui.onNodeWithText("Отчёт").performClick()
        ui.onNodeWithText("Карточка · PNG").performClick()
        capture("export")
        ui.onNodeWithText("Закрыть").performClick()
        ui.onNodeWithText("Гараж").performClick()
        ui.onNodeWithText("Новая запись").performClick()
        ui.onNodeWithText("Масло").performClick()
        ui.onNodeWithText("В прошлый раз").assertExists()
        capture("hint")
        ui.onNodeWithText("Перенести в запись").performClick()
        ui.onNodeWithText("Стоимость работы").performScrollTo()
        ui.onNodeWithText("2000").assertExists()
        ui.onNodeWithText("Сохранить").performScrollTo().performClick()
        ui.onNodeWithText("Расходы").performClick()
        ui.onNodeWithText("Всё время").performClick()
        ui.onNodeWithText(1055000L.rubles()).assertExists()
    }

    @Test fun addPricesToExistingService() {
        var edited: Service? = null
        ui.setContent { AutoTheme {
            Journal(listOf(Car("Audi A5", 84620, listOf(Service("Замена масла", today, 84620)))), null) { cars, _ ->
                edited = cars.single().log.single()
            }
        } }
        ui.onNodeWithText("Журнал").performClick()
        ui.onNodeWithText("Добавить расходы").performClick()
        ui.onAllNodes(hasSetTextAction()).apply {
            val labor = fetchSemanticsNodes().lastIndex
            get(labor).performTextInput("1000")
            ui.onNodeWithText("Добавить запчасть").performClick()
            get(labor + 1).performTextInput("Моторное масло")
            get(labor + 2).performTextInput("2000")
            ui.onNodeWithText("Добавить запчасть").performScrollTo().performClick()
            get(labor + 3).performTextInput("Масляный фильтр")
            get(labor + 4).performTextInput("500")
        }
        ui.onNodeWithText("Сохранить расходы").performScrollTo()
        capture("prices")
        ui.onNodeWithText("Сохранить расходы").performClick()
        ui.runOnIdle { check(edited?.bill == oil) }
    }

    @Test fun fuelEntryAndConsumptionFlow() {
        val first = FuelFill(today - 8, 84320, 40_000, 240_000, true, DriveMode.CITY)
        var saved: Car? = null
        ui.setContent { AutoTheme {
            Journal(listOf(paid.copy(fuel = listOf(first))), null) { cars, _ -> saved = cars.single() }
        } }
        ui.onNodeWithText("Топливо").performClick()
        ui.onNodeWithText("День").performClick()
        ui.onNodeWithText("Добавить заправку").performClick()
        ui.onNodeWithText("Заправлено, л").performScrollTo().performTextInput("24,5")
        ui.onNodeWithText("Общая стоимость, ₽").performScrollTo().performTextInput("1470")
        ui.onNodeWithText("До полного бака").performScrollTo().performClick()
        ui.onNodeWithText("Трасса").performScrollTo().performClick()
        ui.onNodeWithText("Сохранить заправку").performScrollTo().performClick()
        ui.runOnIdle {
            check(saved?.fuel?.last() == FuelFill(today, 84620, 24_500, 147_000, true, DriveMode.HIGHWAY))
        }
        ui.onNodeWithText("День").assertIsSelected()
        ui.onNodeWithText(147000L.rubles()).assertExists()
        ui.onAllNodesWithText("8,2 л/100 км").assertCountEquals(2)
        capture("fuel")
    }

    @Test fun files() {
        val s = paid.statement(Period.ALL, LocalDate.now())
        val dir = File("build/previews").apply { mkdirs() }
        File(dir,"sample.xlsx").outputStream().use { s.writeExcel(it) }
        val picture = ImageReport(s)
        check(picture.count == 1)
        File(dir,"report.png").outputStream().use { picture.write(0, it) }
        check(ImageReport(s.copy(entries = List(25) { s.entries.last() })).count > 1)
    }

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
