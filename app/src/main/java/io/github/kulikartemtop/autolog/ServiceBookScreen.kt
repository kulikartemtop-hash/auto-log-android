package io.github.kulikartemtop.autolog

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@Composable
internal fun ServiceBookScreen(car: Car) {
    val book = remember(car) { car.serviceBook() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var saveResult by rememberSaveable { mutableStateOf<Boolean?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        selecting = false
        if (uri != null && book.entries.isNotEmpty() && !working) {
            working = true
            saveResult = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val pdf = File.createTempFile("service-book-", ".pdf", context.cacheDir)
                        try {
                            pdf.outputStream().buffered().use(book::writePdf)
                            val output = context.contentResolver.openOutputStream(uri, "wt")
                                ?: throw IOException("Document destination returned no stream")
                            output.use { dest -> pdf.inputStream().use { src -> src.copyTo(dest) } }
                        } finally { pdf.delete() }
                    }
                    saveResult = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    saveResult = false
                } finally { working = false }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel {
            Benefit(R.drawable.i_journal, "Сервисная книжка", "PDF для покупателя")
            HorizontalDivider(color = Line)
            Title(book.vehicle, 20)
            Detail("Записей в истории: ${book.entries.size}", Gold)
            Detail("В PDF будут только название машины, даты, пробег и названия работ. Цены, заметки, фото и заправки не попадут в файл. Перед отправкой проверь названия работ.")
        }
        if (book.entries.isEmpty()) {
            Hint(R.drawable.i_journal, "Пока нет работ", "Добавь хотя бы одну работу в журнал, чтобы сохранить сервисную книжку.")
        } else {
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (!selecting) Action("Сохранить PDF", R.drawable.i_save) {
                try {
                    saveResult = null
                    selecting = true
                    save.launch("AutoLog-Сервисная-книжка.pdf")
                } catch (_: Exception) {
                    selecting = false
                    saveResult = false
                }
            }
            saveResult?.let { ok ->
                Detail(if (ok) "PDF сохранён" else "Не удалось сохранить PDF. Попробуй выбрать другую папку.", if (ok) Sage else Rose)
            }
            Panel {
                Title("Что попадёт в PDF", 18)
                book.entries.take(3).forEachIndexed { index, work ->
                    if (index > 0) HorizontalDivider(color = Line)
                    Detail(work.day.date() + "  ·  " + work.km.distance(), Gold)
                    Text(work.title, color = Paper, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                if (book.entries.size > 3) Detail("В файле будут и остальные работы.")
            }
        }
    }
}
