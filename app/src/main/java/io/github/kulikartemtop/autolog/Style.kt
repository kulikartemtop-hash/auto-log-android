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
import java.time.format.DateTimeFormatter
import java.util.Locale

val Night = Color(0xFF0D0E10)
val Slate = Color(0xFF1B1C20)
val Paper = Color(0xFFF9F7F2)
val Muted = Color(0xFFB2B3BB)
val Gold = Color(0xFFEAC58E)
val Line = Color(0xFF323338)
val Sage = Color(0xFF95D9BE)
val Rose = Color(0xFFFF9F90)
val Corners = RoundedCornerShape(22.dp)
val Small = RoundedCornerShape(15.dp)
private val ru = Locale.forLanguageTag("ru-RU")
fun Long.date(): String = LocalDate.ofEpochDay(this).format(DateTimeFormatter.ofPattern("d MMM yyyy", ru))
fun Int.digits() = "%,d".format(ru, this)
fun Int.distance() = digits() + " км"

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Manrope = FontFamily(Font(R.font.manrope, FontWeight.Bold,
    variationSettings = FontVariation.Settings(FontVariation.weight(700))))

@Composable fun AutoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Gold, onPrimary = Night, secondary = Gold,
            primaryContainer = Gold.copy(alpha = .14f), onPrimaryContainer = Gold,
            surface = Slate, surfaceContainerHigh = Slate, background = Night, onBackground = Paper,
            surfaceVariant = Line, onSurface = Paper, onSurfaceVariant = Muted,
            outline = Color(0xFF63646C), outlineVariant = Line, error = Rose),
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = Small, large = Corners),
        content = content
    )
}

@Composable fun Glyph(id: Int, desc: String? = null, color: Color = LocalContentColor.current, size: Int = 22) {
    Icon(painterResource(id), desc, Modifier.size(size.dp), tint = color)
}

@Composable fun Title(value: String, size: Int = 20, mod: Modifier = Modifier) {
    Text(value, mod, color = Paper, fontFamily = Manrope, fontSize = size.sp,
        lineHeight = (size + 8).sp, letterSpacing = (-0.45).sp, fontWeight = FontWeight.Bold)
}

@Composable fun Detail(value: String, color: Color = Muted, mod: Modifier = Modifier) {
    Text(value, mod, color = color, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable fun Tile(id: Int, color: Color = Gold) {
    Box(Modifier.size(44.dp).background(color.copy(alpha = .10f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center) { Glyph(id, color = color) }
}

@Composable fun Action(label: String, icon: Int, onClick: () -> Unit) {
    Button(onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = Small,
        contentPadding = PaddingValues(0.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Night)) {
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFFF5DDB3), Gold, Color(0xFFE7B87A))))
            .heightIn(min = 54.dp).padding(10.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon)
            Spacer(Modifier.width(9.dp))
            Text(label, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable fun Panel(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().clip(Corners).background(Slate).border(1.dp, Line, Corners)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable fun Artwork(photo: ImageBitmap? = null) {
    Box(Modifier.fillMaxWidth().aspectRatio(if (photo == null) 2.4f else 2f)) {
        if (photo == null) Image(painterResource(R.drawable.grand_tourer), null, Modifier.fillMaxSize())
        else Image(photo, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Night, .19f to Color.Transparent, .75f to Color.Transparent, 1f to Night)))
    }
}

fun symbol(title: String) = when {
    title.contains("масл", true) -> R.drawable.i_oil
    title.contains("фильтр", true) -> R.drawable.i_filter
    listOf("колёс", "колес", "шин", "тормоз").any { title.contains(it, true) } -> R.drawable.i_wheel
    else -> R.drawable.i_tools
}
