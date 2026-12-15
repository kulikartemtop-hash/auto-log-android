package io.github.kulikartemtop.autolog

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private const val repo = "kulikartemtop-hash/auto-log-android"
private const val asset = "AutoLog.apk"

enum class Stage { CHECK, CURRENT, FOUND, LOAD, VERIFY, READY, SETTINGS, INSTALL, SUCCESS, ERROR }

class Updates(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("updates", 0)
    private val file = File(app.cacheDir, "updates/$asset")
    private var started = false
    private var tag = ""
    private var size = 0L
    private var hash = ""
    var stage by mutableStateOf(Stage.CHECK)
        private set
    var message by mutableStateOf("")
        private set
    var visible by mutableStateOf(false)
    var percent by mutableIntStateOf(0)
        private set

    fun resume() {
        val pending = prefs.getString("pending", null)
        if (pending == BuildConfig.VERSION_NAME) {
            prefs.edit().remove("pending").apply()
            started = true
            visible = true
            stage = Stage.SUCCESS
            message = "Установлена версия $pending"
            file.delete()
            return
        }
        // Android can resume this Activity before package installation is finished.
        // Keep the marker until the new APK actually starts.
        if (stage == Stage.INSTALL) {
            stage = if (file.isFile) Stage.READY else Stage.ERROR
            message = "Android ещё не подтвердил установку. Если окно закрыто, попробуй снова."
        } else if (stage == Stage.SETTINGS) {
            stage = if (file.isFile) Stage.READY else Stage.ERROR
            message = if (app.packageManager.canRequestPackageInstalls()) "Можно установить $tag"
                else "Для установки нужно разрешение Android"
        } else if (!started) checkLatest()
    }

    private fun connection(url: String) = (URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 12000
        readTimeout = 25000
        setRequestProperty("User-Agent", "AutoLog/" + BuildConfig.VERSION_NAME)
    }

    fun checkLatest() {
        if (started && stage in setOf(Stage.CHECK, Stage.LOAD, Stage.VERIFY, Stage.INSTALL)) return
        started = true
        stage = Stage.CHECK
        message = "Проверяем обновления…"
        viewModelScope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    val c = connection("https://api.github.com/repos/$repo/releases/latest")
                    try { JSONObject(c.inputStream.bufferedReader().use { it.readText() }) }
                    finally { c.disconnect() }
                }
                tag = json.getString("tag_name")
                if (!isNewer(tag, BuildConfig.VERSION_NAME)) {
                    stage = Stage.CURRENT
                    message = "Установлена актуальная версия"
                    return@launch
                }
                val assets = json.getJSONArray("assets")
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .first { it.getString("name") == asset }
                size = apk.getLong("size")
                require(size in 1L..200_000_000L)
                hash = apk.getString("digest")
                require(hash.matches(Regex("sha256:[a-f0-9]{64}")))
                // Android may kill the Activity process in Settings or while
                // the installer is open. Reuse an existing file only after
                // fully checking it against the current release again.
                val cached = withContext(Dispatchers.IO) {
                    file.isFile && runCatching { verify(file) }.isSuccess
                }
                stage = if (cached) Stage.READY else Stage.FOUND
                message = if (cached) "Версия $tag готова к установке"
                    else "Доступно обновление $tag · " + "%.1f МБ".format(size / 1048576.0)
                visible = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stage = Stage.ERROR
                message = "Не удалось проверить обновления. Попробуй позже."
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(apk: File) {
        require(apkMatchesRelease(apk, size, hash))
        val pm = app.packageManager
        val current = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES)
        val next = requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES))
        require(next.packageName == app.packageName && next.versionCode > current.versionCode)
        require(next.versionName == tag.removePrefix("v"))
        require(!current.signatures.isNullOrEmpty() && current.signatures.contentEquals(next.signatures))

    }

    fun download() {
        if (stage != Stage.FOUND) return
        val partial = File(file.parentFile, "pending-$asset")
        stage = Stage.LOAD
        message = "Скачиваем $tag"
        percent = 0
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    file.parentFile!!.mkdirs()
                    val c = connection("https://github.com/$repo/releases/download/$tag/$asset")
                    try {
                        c.inputStream.use { input ->
                            partial.outputStream().use { output ->
                                val buf = ByteArray(65536)
                                var total = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    require(total <= size)
                                    output.write(buf, 0, n)
                                    percent = (total * 100 / size).toInt()
                                }
                                require(total == size)
                            }
                        }
                    } finally { c.disconnect() }
                }
                stage = Stage.VERIFY
                message = "Проверяем файл и подпись…"
                withContext(Dispatchers.IO) {
                    verify(partial)
                    java.nio.file.Files.move(partial.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
                stage = Stage.READY
                message = "Версия $tag готова к установке"
            } catch (e: CancellationException) {
                partial.delete()
                throw e
            } catch (e: Exception) {
                partial.delete()
                message = if (stage == Stage.VERIFY) "Файл или подпись не прошли проверку."
                    else "Загрузка прервалась. Проверь интернет и свободное место."
                stage = Stage.ERROR
            }
        }
    }

    fun install(context: android.content.Context) {
        if (stage != Stage.READY) return
        try {
            if (!app.packageManager.canRequestPackageInstalls()) {
                stage = Stage.SETTINGS
                message = "Разреши установку из Автожурнала в настройках Android"
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + app.packageName)))
                return
            }
            require(file.exists())
            val uri = FileProvider.getUriForFile(app, app.packageName + ".updates", file)
            prefs.edit().putString("pending", tag.removePrefix("v")).commit()
            stage = Stage.INSTALL
            message = "Подтверди установку в Android"
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,
                "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            prefs.edit().remove("pending").apply()
            stage = Stage.ERROR
            message = "Не удалось открыть установщик Android"
        }
    }
}

@Composable
fun UpdateButton(u: Updates) {
    val progress = if (u.stage == Stage.LOAD) u.percent.toString() + "%" else ""
    IconButton(onClick = { u.visible = true }) {
        BadgedBox(badge = {
            if (u.stage == Stage.LOAD) Badge(containerColor = Gold, contentColor = Night) { Text(progress) }
            else if (u.stage in listOf(Stage.FOUND, Stage.READY, Stage.SUCCESS)) Badge(containerColor = Gold)
        }) { Glyph(R.drawable.i_update, "Обновления. " + u.message + progress, Muted) }
    }
}
 
@Composable
fun UpdateStatus(u: Updates) {
    val context = LocalContext.current
    val progress = if (u.stage == Stage.LOAD) " · " + u.percent + "%" else ""
    if (u.visible) AlertDialog(
        containerColor = Slate, shape = Corners, icon = { Tile(R.drawable.i_update) },
        onDismissRequest = { u.visible = false },
        title = { Title("Обновление") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Текущая версия " + BuildConfig.VERSION_NAME)
                Text(u.message + progress)
                when (u.stage) {
                    Stage.LOAD -> LinearProgressIndicator(progress = { u.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Stage.CHECK, Stage.VERIFY, Stage.INSTALL -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    Stage.READY -> Text("Установку подтвердит Android. После неё снова открой Автожурнал.")
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (u.stage) {
                Stage.FOUND -> Button(onClick = { u.download() }) { Text("Скачать") }
                Stage.READY -> Button(onClick = { u.install(context) }) { Text("Установить") }
                Stage.ERROR, Stage.CURRENT, Stage.SUCCESS -> Button(onClick = { u.checkLatest() }) { Text("Проверить") }
                else -> Unit
            }
        },
        dismissButton = { TextButton(onClick = { u.visible = false }) { Text("Скрыть") } }
    )
}
