package io.github.kulikartemtop.autolog

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.LocalDate
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val workbookType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val pictureType = "image/png"

@Composable
fun ExportButton(report: Statement) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by rememberSaveable { mutableStateOf(false) }
    var excel by rememberSaveable { mutableStateOf(true) }
    var working by remember { mutableStateOf(false) }
    var prepared by rememberSaveable { mutableStateOf("") }

    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null && prepared.isNotBlank()) {
            val file = File(prepared)
            scope.launch {
                working = true
                try {
                    withContext(Dispatchers.IO) {
                        file.inputStream().use { input ->
                            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    menu = false
                    notice("Отчёт сохранён")
                } catch (e: Exception) {
                    notice("Не удалось сохранить файл. Выбери другую папку.")
                } finally {
                    file.delete()
                    working = false
                    prepared = ""
                }
            }
        }
    }

    fun export(share: Boolean) {
        if (working) return
        working = true
        val table = excel
        scope.launch {
            try {
                val files = withContext(Dispatchers.IO) {
                    val root = File(context.cacheDir, "reports")
                    root.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
                        ?.forEach { it.deleteRecursively() }
                    val dir = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
                    if (table) {
                        listOf(File(dir, "AutoLog.xlsx").apply { outputStream().buffered().use { report.writeExcel(it) } })
                    } else {
                        val images = ImageReport(report)
                        if (share || images.count == 1) {
                            List(images.count) { i ->
                                File(dir, "AutoLog-${i+1}.png").apply { outputStream().buffered().use { images.write(i, it) } }
                            }
                        } else {
                            listOf(File(dir, "AutoLog-PNG.zip").apply {
                                ZipOutputStream(outputStream().buffered()).use { zip ->
                                    repeat(images.count) { i ->
                                        zip.putNextEntry(ZipEntry("AutoLog-${i+1}.png"))
                                        images.write(i, zip)
                                        zip.closeEntry()
                                    }
                                }
                            })
                        }
                    }
                }
                val mime = if (table) workbookType else if (files.first().extension == "zip") "application/zip" else pictureType
                if (share) {
                    val uris = ArrayList(files.map { FileProvider.getUriForFile(context, context.packageName + ".updates", it) })
                    val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
                        type = mime
                        if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first())
                        else putParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM, uris)
                        clipData = ClipData.newRawUri("Автожурнал", uris.first()).apply {
                            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                        }
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Поделиться отчётом"))
                    menu = false
                } else {
                    prepared = files.first().absolutePath
                    destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        type = mime
                        addCategory(Intent.CATEGORY_OPENABLE)
                        putExtra(Intent.EXTRA_TITLE, files.first().name)
                    })
                }
            } catch (e: Exception) {
                notice("Не удалось создать отчёт. Попробуй выбрать период короче.")
            } finally { working = false }
        }
    }

    TextButton(onClick = { menu = true }) {
        Glyph(R.drawable.i_send, size = 17)
        Spacer(Modifier.width(6.dp))
        Text("Отчёт")
    }
    if (menu) AlertDialog(
        containerColor = Slate, shape = Corners, onDismissRequest = { if (!working) menu = false },
        title = { Title("Отчёт о расходах", 22) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Detail(report.car + "  ·  " + report.period, Gold)
                Title(report.total.rubles(), 26)
                listOf(true, false).forEach { isTable ->
                    Row(Modifier.fillMaxWidth().clip(Small).background(if (excel == isTable) Gold.copy(.09f) else Night)
                        .clickable(enabled = !working) { excel = isTable }.padding(13.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (isTable) R.drawable.i_journal else R.drawable.i_camera, color = Gold)
                        Text(if (isTable) "Excel · XLSX" else "Карточка · PNG", Modifier.weight(1f), color = Paper)
                        if (excel == isTable) Glyph(R.drawable.i_check, "Выбрано", Gold)
                    }
                }
                Detail(if (excel) "Два листа с работами, заметками и ценами по каждой позиции."
                    else "Даты, работы, пробег и суммы без заметок. Длинный отчёт сохранится в ZIP с несколькими картинками.")
                if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    Action("Сохранить", R.drawable.i_save) { export(false) }
                    OutlinedButton({ export(true) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = Small) {
                        Glyph(R.drawable.i_send, size = 18)
                        Spacer(Modifier.width(8.dp))
                        Text("Поделиться")
                    }
                }
            }
        },
        confirmButton = { TextButton({ menu = false }, enabled = !working) { Text("Закрыть") } }
    )
}
