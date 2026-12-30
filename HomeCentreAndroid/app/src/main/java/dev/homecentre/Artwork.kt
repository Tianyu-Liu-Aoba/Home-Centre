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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.*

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
    if (h.focusMode) Text("Drag to focus. Tap to add up to four tiles, double-tap for one or triple-tap for full screen. Use the size button on each focused tile to resize it. Hold and drag to swap positions.",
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

@Composable fun ClockFace() {
    val h = hub
    val local = localTime(h.now)
    val dial = h.analogue
    val dialTint = mint
    val full = LocalFullWidget.current
    BoxWithConstraints(Modifier.fillMaxSize().widgetSurface("Switch clock style") {
        h.analogue = !dial
        h.storage.setting(h.member, "analogue", !dial)
    }.padding(25.dp)) {
        val stacked = full && dial && maxWidth < maxHeight
        val diameter = if (stacked) minOf(maxWidth,maxHeight*.74f) else minOf(maxWidth*.52f,maxHeight)
        val digits = local.format(DateTimeFormatter.ofPattern("HH:mm"))
        val centred = full && (!dial || stacked)
        Box(Modifier.fillMaxSize()) {
            val info = if (stacked) Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                else Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(end = if (dial) diameter+10.dp else 0.dp)
            Column(info, horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(if (dial) 12.dp else 2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (local.hour in 6..18) icons.WbSunny else icons.Nightlight, null, tint = peach)
                    Text(local.format(DateTimeFormatter.ofPattern("EEEE")), color = peach, fontFamily = headingFamily,
                        fontWeight = FontWeight.SemiBold.adjusted(), fontSize = if (full) 32.sp else 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!dial) BasicText(digits, if (full) Modifier.fillMaxWidth().weight(1f,fill = false) else Modifier,
                    style = TextStyle(fontFamily = numberFont, fontSize = 104.sp, letterSpacing = (-.05f).em,
                    textAlign = if (full) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                    color = frost, fontWeight = FontWeight.Medium.adjusted()), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(28.sp, if (full) 420.sp else 155.sp, 2.sp))
                Text(local.format(DateTimeFormatter.ofPattern("d MMMM yyyy")), color = sky, fontSize = if (full) 27.sp else if (dial) 21.sp else 19.sp)
            }
            val ink = LocalAccents.current.ink
            val secondHand = LocalAccents.current.strong
            if (dial) Canvas(Modifier.align(if (stacked) Alignment.TopCenter else Alignment.CenterEnd).size(diameter)) {
                val r = size.width/2
                flower(12, dialTint, .035f)
                fun unit(n:Float): Offset {
                    val a = (n*PI/30).toFloat()
                    return Offset(sin(a), -cos(a))
                }
                for(i in 0 until 60 step 5) drawCircle(ink, if(i%15 == 0) r*.035f else r*.02f, center+unit(i.toFloat())*r*.8f)
                fun hand(n: Float,len:Float,thick:Float,c:Color) =
                    drawLine(c,center,center+unit(n)*len*r, thick*r,cap=StrokeCap.Round)
                hand(local.hour*5+local.minute/12f,.42f,.105f,ink)
                hand(local.minute+local.second/60f,.65f,.065f,ink)
                hand(local.second.toFloat(),.74f,.026f,secondHand)
                drawCircle(ink,r*.07f)
            }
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
