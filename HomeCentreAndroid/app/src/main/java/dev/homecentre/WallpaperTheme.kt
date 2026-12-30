package dev.homecentre

import android.app.WallpaperManager
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.ArrowDropDown
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class Accents(
    val main: Color = Color(0xffa5f1d1), val highlight: Color = Color(0xffffb495),
    val secondary: Color = Color(0xffc5d4ff), val glass: Color = Color(0xff223453),
    val shadow: Color = Color(0xff12172e), val strong: Color = Color(0xff5c3eaa),
    val ink: Color = Color(0xff192136), val frost: Color = Color(0xffeff3ff)
)

internal val LocalAccents = staticCompositionLocalOf { Accents() }
internal val LocalSeeds = staticCompositionLocalOf { emptyList<Color>() }
val mint @Composable get() = LocalAccents.current.main
val peach @Composable get() = LocalAccents.current.highlight
val sky @Composable get() = LocalAccents.current.secondary

internal enum class SourceMode(val title: String) {
    DOMINANT("Dominant"), COLOURFUL("Colourful"), DARKEST("Darkest"), LIGHTEST("Lightest"),
    SATURATED("Most saturated"), MUTED("Least saturated"), VIVID("Most vivid")
}

private data class Sample(val colour: Color, val count: Int) {
    val high = maxOf(colour.red, colour.green, colour.blue)
    val low = minOf(colour.red, colour.green, colour.blue)
    val saturation = if (high == 0f) 0f else (high - low) / high
    val light = colour.luminance()
}

// Return three manual swatches followed by one seed for each automatic mode.
// Ignore tiny specks so a single dead pixel never becomes the darkest colour.
internal fun wallpaperChoices(pixels: IntArray): List<Color> {
    val ranked = com.google.android.material.color.utilities.QuantizerCelebi.quantize(pixels, 24)
        .map { Sample(Color(it.key), it.value) }.sortedByDescending { it.count }
    val samples = ranked.filter { it.count >= pixels.size / 100 }.ifEmpty { ranked.take(1) }
    val manual = mutableListOf<Color>()
    for (s in samples) {
        if (manual.all { kotlin.math.abs(it.red-s.colour.red) + kotlin.math.abs(it.green-s.colour.green) +
                kotlin.math.abs(it.blue-s.colour.blue) > .30f }) manual += s.colour
        if (manual.size == 3) break
    }
    return List(3) { manual.getOrElse(it) { manual.first() } } + SourceMode.entries.map { mode ->
        when (mode) {
            SourceMode.DOMINANT -> samples.first()
            SourceMode.COLOURFUL -> samples.maxBy { (it.high - it.low) * kotlin.math.sqrt(it.count.toFloat()) }
            SourceMode.DARKEST -> samples.minBy { it.light }
            SourceMode.LIGHTEST -> samples.maxBy { it.light }
            SourceMode.SATURATED -> samples.maxBy { it.saturation }
            SourceMode.MUTED -> samples.minBy { it.saturation }
            SourceMode.VIVID -> samples.maxBy { it.high }
        }.colour
    }
}

internal fun wallpaperBitmap(resolver: android.content.ContentResolver, name: String, width: Int, height: Int): android.graphics.Bitmap {
    if (name.startsWith("content:")) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, Uri.parse(name))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = (maxOf(width, height).toFloat() / maxOf(info.size.width,info.size.height)).coerceAtMost(1f)
            decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1), (info.size.height*scale).toInt().coerceAtLeast(1))
        }
    }
    val result = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        Canvas(result.asImageBitmap()), androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat())
    ) { drawWaves(name) }
    return result
}

@Composable internal fun wallpaperSeeds(name: String): List<Color> {
    val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
    val seeds by produceState<List<Color>>(emptyList(), name) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = wallpaperBitmap(resolver, name, 144, 96)
                val pixels = IntArray(bitmap.width * bitmap.height)
                try { bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
                finally { bitmap.recycle() }
                wallpaperChoices(pixels)
            }.getOrElse { List(10) { Color(0xff6785bf) } }
        }
    }
    return seeds
}

@Composable private fun OptionList(title: String, labels: List<String>, previews: List<List<Color>>,
    index: Int, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    @Composable fun dots(i: Int) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            previews[i].forEach { Box(Modifier.size(19.dp).background(it,CircleShape)
                .border(1.dp,colors.outline.copy(.3f),CircleShape)) }
        }
    }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1f))
            if (index in labels.indices) {
                dots(index)
                Text(labels[index], Modifier.padding(start = 8.dp))
            }
            Icon(icons.ArrowDropDown, null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            labels.forEachIndexed { i, label ->
                DropdownMenuItem({ Text(label) }, { choose(i); expanded = false },
                    leadingIcon = { dots(i) }, trailingIcon = { if (index == i) Icon(icons.Check,null) })
            }
        }
    }
}

@Composable internal fun ColourPicker() {
    val h = hub
    val seeds = LocalSeeds.current
    if (seeds.isEmpty()) return
    Text("Wallpaper colours", style = MaterialTheme.typography.titleMedium)
    fun apply(index: Int) {
        h.chooseAccent(index)
        if (h.dynamic) {
            h.dynamic = false
            h.storage.setting(h.member,"dynamic",false)
        }
    }
    OptionList("Pick from wallpaper", SourceMode.entries.map { it.title },
        seeds.drop(3).map { listOf(it) }, h.accent - 3) { apply(it + 3) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.Center) {
        seeds.take(3).distinct().forEachIndexed { i, seed ->
            val chosen = h.accent == i
            Box(Modifier.size(48.dp).border(2.dp, if (chosen) colors.primary else Color.Transparent, CircleShape)
                .padding(5.dp).background(seed, CircleShape)
                .semantics { contentDescription = "Wallpaper colour ${i+1}"; selected = chosen }
                .clickable { apply(i) }, contentAlignment = Alignment.Center) {
                if (chosen) Icon(icons.Check, null, Modifier.size(24.dp).background(ink,CircleShape).padding(3.dp), tint = frost)
            }
        }
        FilterChip(h.accent < 0, { apply(-1) }, { Text("Classic") })
    }
    val seed = seeds.getOrNull(h.accent) ?: return
    val previews = remember(seed) {
        PaletteStyle.entries.map { accents(seed,it).run { listOf(main,secondary,highlight,glass) } }
    }
    OptionList("Palette", PaletteStyle.entries.map { it.title }, previews, h.scheme.ordinal) {
        apply(h.accent)
        h.scheme = PaletteStyle.entries[it]
        h.storage.value(h.member, "scheme", h.scheme.name)
    }
}

@Composable internal fun ApplyWallpaper() {
    val ctx = activity
    val h = hub
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    TextButton({ confirm = true }, enabled = !busy) { Text("Set Android home wallpaper") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Change the Android home wallpaper?") },
        text = { Text("This changes the home screen for this Android user. Android chooses its own system colours and themed icons on supported launchers.") },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        confirmButton = { Button({
            confirm = false
            busy = true
            val name = h.wallpaper
            val size = ctx.resources.displayMetrics
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    runCatching {
                        val image = wallpaperBitmap(ctx.contentResolver, name, size.widthPixels, size.heightPixels)
                        try { WallpaperManager.getInstance(ctx).setBitmap(image, null, true, WallpaperManager.FLAG_SYSTEM) != 0 }
                        finally { image.recycle() }
                    }.getOrDefault(false)
                }
                busy = false
                h.tell(if (success) "Android wallpaper updated" else "Android couldn’t set the wallpaper.")
            }
        }) { Text("Apply") } })
}
