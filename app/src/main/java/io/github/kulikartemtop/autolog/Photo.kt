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
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.AtomicFile
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlinx.coroutines.*

private fun Context.photo(index: Int) = File(filesDir, "cover-$index.jpg")

private fun Context.storePhoto(index: Int, uri: Uri) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    val opts = BitmapFactory.Options().apply {
        inSampleSize = coverSampleSize(bounds.outWidth, bounds.outHeight)
    }
    val original = contentResolver.openInputStream(uri)!!.use { requireNotNull(BitmapFactory.decodeStream(it, null, opts)) }
    try {
        val exif = runCatching { contentResolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()
        val transform = Matrix().apply {
            if (exif?.isFlipped == true) postScale(-1f, 1f)
            postRotate(exif?.rotationDegrees?.toFloat() ?: 0f)
        }
        val bitmap = Bitmap.createBitmap(original, 0, 0, original.width, original.height, transform, true)
        try {
            val target = AtomicFile(photo(index))
            val stream = target.startWrite()
            try {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream))
                target.finishWrite(stream)
            } catch (e: Exception) {
                target.failWrite(stream)
                throw e
            }
        } finally {
            if (bitmap !== original) bitmap.recycle()
        }
    } finally { original.recycle() }
}

@Composable fun CarPicture(index: Int) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var pickerIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cover by key(index) { produceState<ImageBitmap?>(null, revision) {
        value = withContext(Dispatchers.IO) {
            val file = context.photo(index)
            if (file.exists()) BitmapFactory.decodeFile(file.path)?.asImageBitmap() else null
        }
    } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val selectedIndex = pickerIndex
        pickerIndex = null
        if (uri != null && selectedIndex != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    synchronized(GarageFileLock) { context.storePhoto(selectedIndex, uri) }
                }
                revision++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Не удалось открыть фото", Toast.LENGTH_SHORT).show()
            } finally { busy = false }
        }
    }
    Box(Modifier.fillMaxWidth().clip(Corners)) {
        Artwork(cover)
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton({ menu = true }, enabled = !busy) {
                Box(Modifier.size(34.dp).background(Color.Black.copy(.65f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Glyph(R.drawable.i_camera, "Фото автомобиля", Paper, 18)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = Small, containerColor = Slate) {
                DropdownMenuItem(text = { Text("Выбрать фото") }, onClick = {
                    menu = false
                    pickerIndex = index
                    picker.launch("image/*")
                })
                if (cover != null) DropdownMenuItem(text = { Text("Вернуть обложку") }, onClick = {
                    menu = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            synchronized(GarageFileLock) { context.photo(index).delete() }
                        }
                        revision++
                    }
                })
            }
        }
    }
}
