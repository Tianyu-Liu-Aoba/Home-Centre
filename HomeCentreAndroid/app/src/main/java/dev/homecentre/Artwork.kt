package dev.homecentre

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.*


import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.*
import java.time.ZonedDateTime

fun localTime(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())

@Composable fun Wallpaper(modifier: Modifier) {
    val h = hub
    val resolver = activity.contentResolver
    val name = h.wallpaper
    val photo by produceState<ImageBitmap?>(null, name) {
        value = null
        if (name.startsWith("content:")) value = withContext(Dispatchers.IO) {
            runCatching {
                val source = ImageDecoder.createSource(resolver, Uri.parse(name))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val ratio = 2300f / max(info.size.width,info.size.height)
                    if (ratio < 1) decoder.setTargetSize(max(1,(info.size.width*ratio).toInt()),max(1,(info.size.height*ratio).toInt()))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier) {
        val image = photo
        if (image != null) Image(image,null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Canvas(Modifier.fillMaxSize()) {
            drawWaves(name)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent,ink.copy(.38f)))))
    }
}

internal fun DrawScope.drawWaves(name: String) {
    val warm = name == "ember"
    val w = size.width
    val hgt = size.height
    drawRect(Brush.linearGradient(if (warm) listOf(Color(0xff511e46),Color(0xffeb8278),Color(0xff41336f))
        else listOf(Color(0xff262f6b),Color(0xff6785bf),Color(0xff5c4496))))
    fun wave(top: Float, rise: Float, slope: Float, a: Color, b: Color) {
        val path = Path().apply {
            moveTo(0f,hgt*top)
            cubicTo(w*.37f,hgt*(top-rise), w*.64f,hgt*(slope+rise), w,hgt*slope)
            lineTo(w,hgt); lineTo(0f,hgt); close()
        }
        drawPath(path, Brush.linearGradient(listOf(a,b),Offset(0f,hgt*top),Offset(w,hgt*slope)))
    }
    wave(.1f,.65f,.24f, if(warm) Color(0xffffb495) else Color(0xff9adedd), Color(0xff574ca0))
    wave(.54f,.3f,.06f, if(warm) Color(0xffb6495a) else Color(0xff245575), if(warm) Color(0xffffb495) else Color(0xffa89afb))
    wave(.79f,.1f,.31f, Color(0xff141e49), if(warm) Color(0xffd76050) else Color(0xff444092))
    wave(.92f,.65f,.64f,if(warm) Color(0xffb44868) else Color(0xff428d96), Color(0xff251947))
    wave(1.1f,.37f,.84f, Color(0xff173447), Color(0xff433571))
}

@Composable fun Appearance() {
    val h = hub
    val ctx = activity
    fun choose(name: String) {
        h.wallpaper = name
        if (h.accent < 3) h.chooseAccent(3)
        h.dynamic = false
        h.storage.setting(h.member, "dynamic", false)
        h.storage.value(h.member, "wallpaper", name)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            choose(uri.toString())
        }.onFailure { h.tell("Choose a photo that is stored on the tablet.") }
    }
    Text("Clock", fontWeight = FontWeight.SemiBold.adjusted())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Digital","Analogue").forEachIndexed { index, label ->
            FilterChip(h.analogue == (index == 1), {
                h.analogue = index == 1
                h.storage.setting(h.member,"analogue",h.analogue)
            }, { Text(label) })
        }
    }
    Toggle("Focus wall", h.focusMode, h::useFocusMode)
    if (h.focusMode) Text("Drag to focus, tap to add up to four, double-tap for one, triple-tap for full screen. Hold and drag to swap.",
        style = MaterialTheme.typography.bodyMedium)
    Text("Wallpaper for ${h.member.name}", fontWeight = FontWeight.SemiBold.adjusted())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(h.wallpaper.isEmpty(), { choose("") }, { Text("Lagoon") })
        FilterChip(h.wallpaper == "ember", { choose("ember") }, { Text("Sunset") })
    }
    FilledTonalButton({ picker.launch(arrayOf("image/*")) }) { Text("Choose a photo") }
    ColourPicker()
    ApplyWallpaper()
    OutlinedButton({ h.sheet = Sheet.FONTS }) { Text("Typography") }
    Button({ h.sheet = null }) { Text("Done") }
}

fun DrawScope.flower(petals: Int, shade: Color, depth: Float = .055f) {
    val r = size.minDimension / 2f
    val path = Path()
    for(i in 0..360) {
        val a = i * PI.toFloat() / 180
        val p = center + Offset(cos(a), sin(a)) * r * (1f - depth + depth*cos(petals*a))
        if (i == 0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
    }
    path.close()
    drawPath(path,shade)
}

@Composable internal fun AnalogueClockDisplay(local: ZonedDateTime, modifier: Modifier = Modifier) {
    val fixedLabels = LocalCardActions.current != null && !LocalFullWidget.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (maxWidth <= 0.dp || maxHeight <= 0.dp) return@BoxWithConstraints
        val line = if (fixedLabels) with(LocalDensity.current) { 24.sp.toDp() } else minOf(49.dp, maxHeight * .13f)
        val spacing = minOf(14.dp, maxHeight * .04f)
        val diameter = minOf(maxWidth * .92f, maxHeight - line * 2 - spacing).coerceAtLeast(0.dp)
        val typeSize = if (fixedLabels) 20.sp else with(LocalDensity.current) { (line * .8f).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnalogueDial(local, Modifier.size(diameter))
            Spacer(Modifier.height(spacing))
            ClockDateLine(local.format(DateTimeFormatter.ofPattern("EEEE")), mint, line, typeSize,
                FontWeight.SemiBold.adjusted(), fixedLabels)
            ClockDateLine(local.format(DateTimeFormatter.ofPattern("d MMMM yyyy")), sky, line, typeSize * .7f,
                FontWeight.Medium.adjusted(), fixedLabels)
        }
    }
}

@Composable private fun ClockDateLine(label: String, tone: Color, height: Dp, textSize: TextUnit,
    weight: FontWeight, fixedSize: Boolean) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        BasicText(label, Modifier.fillMaxWidth(), style = TextStyle(color = tone, fontFamily = headingFamily,
            fontWeight = weight, textAlign = TextAlign.Center, fontSize = textSize), maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = if (fixedSize) null else TextAutoSize.StepBased(minOf(8f,textSize.value).sp,textSize,1.sp))
    }
}

@Composable private fun AnalogueDial(local: ZonedDateTime, modifier: Modifier) {
    val accents = LocalAccents.current
    val time = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    Canvas(modifier.semantics { contentDescription = time }) {
        val radius = size.minDimension / 2f
        flower(12, accents.main, .035f)
        fun direction(mark: Float): Offset {
            val angle = (mark * PI / 30).toFloat()
            return Offset(sin(angle), -cos(angle))
        }
        for (mark in 0 until 60 step 5) {
            val point = center + direction(mark.toFloat()) * radius * .8f
            drawCircle(accents.ink, radius * if (mark % 15 == 0) .035f else .02f, point)
        }
        fun hand(mark: Float, length: Float, thickness: Float, color: Color) =
            drawLine(color, center, center + direction(mark) * length * radius, thickness * radius, StrokeCap.Round)
        hand(local.hour * 5 + local.minute / 12f, .42f, .105f, accents.ink)
        hand(local.minute + local.second / 60f, .65f, .065f, accents.ink)
        hand(local.second.toFloat(), .74f, .026f, accents.strong)
        drawCircle(accents.ink, radius * .07f)
    }
}

@Composable fun ClockFace() {
    val h = hub
    val local = localTime(h.now)
    val dial = h.analogue
    val full = LocalFullWidget.current
    val wall = LocalCardActions.current != null && !full
    val clockTap = if (wall) Modifier else Modifier.widgetSurface("Switch clock style") {
        h.analogue = !dial
        h.storage.setting(h.member, "analogue", !dial)
    }
    val surface = Modifier.fillMaxSize().then(clockTap).padding(if (wall) 12.dp else 25.dp)
    if (dial && full) {
        AnalogueClockDisplay(local, surface)
        return
    }
    BoxWithConstraints(surface) {
        val diameter = minOf(maxWidth * .52f, maxHeight)
        val digits = local.format(DateTimeFormatter.ofPattern("HH:mm"))
        Box(Modifier.fillMaxSize()) {
            val info = Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(end = if (dial) diameter+10.dp else 0.dp)
            Column(info, horizontalAlignment = if (full) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(if (dial) 12.dp else 2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (local.hour in 6..18) icons.WbSunny else icons.Nightlight, null, tint = peach)
                    Text(local.format(DateTimeFormatter.ofPattern("EEEE")), color = peach, fontFamily = headingFamily,
                        fontWeight = FontWeight.SemiBold.adjusted(), fontSize = if (full) 32.sp else 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!dial) BasicText(digits, if (full) Modifier.fillMaxWidth().weight(1f,fill = false) else Modifier,
                    style = TextStyle(fontFamily = numberFont, fontSize = if (wall) 36.sp else 104.sp, letterSpacing = (-.05f).em,
                    textAlign = if (full) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                    color = frost, fontWeight = FontWeight.Medium.adjusted()), maxLines = 1,
                    autoSize = if (wall) null else TextAutoSize.StepBased(28.sp, if (full) 420.sp else 155.sp, 2.sp))
                Text(local.format(DateTimeFormatter.ofPattern("d MMMM yyyy")), color = sky, fontSize = if (full) 27.sp else if (dial) 21.sp else 19.sp)
            }
            if (dial) AnalogueDial(local, Modifier.align(Alignment.CenterEnd).size(diameter))
        }
    }
}

@Composable fun Transport() {
    val h = hub
    val player = remember(h.now) { h.music.current() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton({ h.music.command("previous") },Modifier.size(48.dp)) { Icon(icons.SkipPrevious, "Previous",Modifier.size(24.dp)) }
        FilledIconButton({ h.music.command("toggle") }, Modifier.size(48.dp)) {
            if (player?.playing == true) Icon(icons.Pause, "Pause",Modifier.size(24.dp))
            else Icon(icons.PlayArrow, "Play",Modifier.size(24.dp))
        }
        FilledTonalIconButton({ h.music.command("next") },Modifier.size(48.dp)) { Icon(icons.SkipNext, "Next",Modifier.size(24.dp)) }
    }
}
