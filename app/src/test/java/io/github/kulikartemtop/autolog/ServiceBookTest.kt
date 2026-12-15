package io.github.kulikartemtop.autolog

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun exampleBookCar() = Car("Тестовая машина", 15600, listOf(
    Service("Замена масла", LocalDate.of(2026, 12, 1).toEpochDay(), 15600,
        "Секретные заметки", bill = Bill(45789, listOf(Part("Секретная запчасть", 200)))),
    Service("Диагностика", LocalDate.of(2026, 11, 1).toEpochDay(), 15300)
))

class ServiceBookTest {
    @Test fun projectsOnlyPublicServiceFields() {
        val car = exampleBookCar().let { it.copy(log = it.log.reversed()) }
        val book = car.serviceBook()
        assertEquals(ServiceBook("Тестовая машина", listOf(
            BookWork(car.log[1].day, 15600, "Замена масла"),
            BookWork(car.log[0].day, 15300, "Диагностика")
        )), book)
    }

    @Test fun pageBoundariesAndContinuationsKeepEachLineExactlyOnce() {
        val first = BookWork(10, 123, "Normal")
        val long = BookWork(20, 200, "Very long title")
        val second = BookWork(30, 250, "Normal")
        val lines = List(77) { "Работа № ${it + 1}" }
        val pages = ServiceBook("Авто", listOf(first, long, second)).bookPages {
            if (it == long.title) lines else listOf(it)
        }
        assertTrue(pages.size > 2)
        assertTrue(pages.all { it.isNotEmpty() })
        val segments = pages.flatten().filter { it.work == long }
        assertEquals(lines, segments.flatMap { it.lines })
        assertFalse(segments.first().continuation)
        assertTrue(segments.drop(1).all { it.continuation })
        assertEquals(listOf(first, long, second), pages.flatten().map { it.work }.distinct())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w320dp-h640dp-xhdpi")
class ServiceBookUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun previewShowsOnlyPublicDetailsAndOpensPdfFilePicker() {
        ui.setContent { AutoTheme {
            androidx.compose.foundation.layout.Column {
                ServiceBookScreen(exampleBookCar())
            }
        } }
        ui.onNodeWithText("Сервисная книжка").assertIsDisplayed()
        ui.onNodeWithText("Записей в истории: 2").assertIsDisplayed()
        ui.onNodeWithText("Секретные заметки").assertDoesNotExist()
        ui.onNodeWithText("Секретная запчасть").assertDoesNotExist()
        ui.onNodeWithText("Сохранить PDF").performClick()
        ui.runOnIdle {
            val request = checkNotNull(shadowOf(ui.activity).nextStartedActivityForResult)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
            assertEquals("application/pdf", request.intent.type)
            assertTrue(request.intent.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".pdf"))
        }
    }

    @Test fun emptyBookDoesNotOfferExport() {
        ui.setContent { AutoTheme { ServiceBookScreen(Car("Авто", 0)) } }
        ui.onNodeWithText("Пока нет работ").assertIsDisplayed()
        ui.onNodeWithText("Сохранить PDF").assertDoesNotExist()
    }
}
