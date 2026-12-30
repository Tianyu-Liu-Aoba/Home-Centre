package dev.homecentre

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Sleeve(val base: Color, val glow: Color, val accent: Color)
private val dusk = Sleeve(Color(0xff253c50),Color(0xffbd7266),Color(0xffffd6aa))

// Use a tiny software sample once per cover. No live blurs or full-size copies on each frame.
private fun sleeve(cover: Bitmap): Sleeve {
    val small = Bitmap.createScaledBitmap(cover,36,36,true)
    val sample = if (small.config == Bitmap.Config.HARDWARE) small.copy(Bitmap.Config.ARGB_8888,false) else small
    val pixels = IntArray(36*36)
    sample.getPixels(pixels,0,36,0,0,36,36)
    val picks = wallpaperChoices(pixels)
    return Sleeve(lerp(Color(0xff121320),picks[0],.56f),picks[4],lerp(picks[4],Color.White,.65f))
}

@Composable private fun BoxScope.RecordBackground(colors: Sleeve) {
    val base by animateColorAsState(colors.base,tween(680),label = "Sleeve colour")
    val glow by animateColorAsState(colors.glow,tween(680),label = "Light")
    Canvas(Modifier.matchParentSize()) {
        drawRect(Brush.linearGradient(listOf(lerp(base,Color.Black,.26f),Color(0xff12131b),base),
            Offset.Zero,Offset(size.width,size.height)))
        drawRect(Brush.radialGradient(listOf(glow.copy(.57f),Color.Transparent),
            Offset(size.width*.75f,size.height*.45f),size.maxDimension*.5f))
        drawRect(Brush.radialGradient(listOf(glow.copy(.35f),Color.Transparent),
            Offset(0f,size.height*1.05f),size.maxDimension*.54f))
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(.06f),Color.Black.copy(.38f))))
    }
}

// The stylus and reflections stay fixed over the moving label. Read the
// animation only in the graphics layer, never in the wall or the lyric list.
@Composable private fun Record(cover: Bitmap?, time: Playhead?, modifier: Modifier) {
    val spinning = time?.playing == true
    var stoppedAt by remember { mutableFloatStateOf(0f) }
    val rotation = if (spinning) {
        val turn = rememberInfiniteTransition(label = "Turntable").animateFloat(stoppedAt,stoppedAt+360f,
            infiniteRepeatable(tween(11400,easing = LinearEasing)),label = "Record label")
        DisposableEffect(turn) { onDispose { stoppedAt = turn.value % 360f } }
        turn
    } else null
    val elapsed = if (time == null || time.duration <= 0) 0f else (time.position.toFloat()/time.duration).coerceIn(0f,1f)
    val arm = animateFloatAsState(if (spinning) 9f*elapsed else -24f,spring(.78f,98f),label = "Tonearm")
    Box(modifier.wrapContentSize().aspectRatio(1f,matchHeightConstraintsFirst = true).testTag("record"),contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val r = size.minDimension*.437f
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(.75f),Color.Black.copy(.58f),Color.Transparent),
                center + Offset(0f,r*.07f),r*1.13f),r*1.13f,center+Offset(0f,r*.07f))
            drawCircle(Color(0xff09090b),r)
            drawCircle(Color(0xff252428),r*.989f,style = Stroke(r*.005f))
            drawCircle(Brush.sweepGradient(listOf(Color(0xff111113),Color(0xff302e32),Color(0xff121216),
                Color(0xff111114),Color(0xff242529),Color(0xff101013),Color(0xff111113))),r*.98f)
            for (i in 0..72) {
                val groove = r*(.61f+i*.005f)
                val band = i % 18 == 0
                drawCircle(if (band) Color.Black.copy(.47f) else Color.White.copy(if (i%3==1) .074f else .041f),
                    groove,style = Stroke(r*(if (band) .006f else .0017f)))
            }
            drawCircle(Color.Black,r*.595f)
        }
        Box(Modifier.fillMaxSize(.506f).graphicsLayer { rotationZ = rotation?.value ?: stoppedAt }
            .clip(CircleShape),contentAlignment = Alignment.Center) {
            if (cover != null) Image(cover.asImageBitmap(),"Album art",Modifier.fillMaxSize(),contentScale = ContentScale.Crop)
            else Canvas(Modifier.fillMaxSize()) {
                val d = size.width
                drawRect(Brush.verticalGradient(listOf(Color(0xff9b4c63),Color(0xffffb07c),Color(0xffffe1a4))))
                drawCircle(Color(0xffffe7ae),d*.148f,Offset(d*.64f,d*.35f))
                listOf(Color(0xffbd6364),Color(0xff823553),Color(0xff263451),Color(0xff142239)).forEachIndexed { i,color ->
                    val y = d*(.44f+.11f*i)
                    val hill = Path().apply {
                        moveTo(0f,y)
                        cubicTo(d*.45f,y-d*.22f,d*.6f,y+d*.27f,d,y)
                        lineTo(d,d); lineTo(0f,d); close()
                    }
                    drawPath(hill,color)
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            drawCircle(Color.Black.copy(.50f),d*.018f)
            drawCircle(Brush.linearGradient(listOf(Color.White,Color.DarkGray),center-Offset(d*.01f,d*.01f),
                center+Offset(d*.01f,d*.01f)),d*.011f)
            val pivot = Offset(d*.865f,d*.057f)
            val tip = Offset(d*.73f,d*.222f)
            rotate(arm.value,pivot) {
                val rod = Path().apply {
                    moveTo(pivot.x,pivot.y)
                    lineTo(d*.83f,d*.177f)
                    quadraticTo(d*.826f,d*.19f,d*.804f,d*.198f)
                    lineTo(tip.x,tip.y)
                }
                translate(d*.007f,d*.015f) {
                    drawPath(rod,Color.Black.copy(.38f),style = Stroke(d*.023f,cap = StrokeCap.Round))
                }
                drawPath(rod,Color(0xffadb0b5),style = Stroke(d*.017f,cap = StrokeCap.Round))
                translate(-d*.003f,0f) { drawPath(rod,Color(0xfff8f2ea),style = Stroke(d*.009f,cap = StrokeCap.Round)) }
                val pin = tip - Offset(d*.019f,-d*.006f)
                drawLine(Color(0xffdad9d7),tip+Offset(d*.04f,-d*.014f),pin,d*.045f,StrokeCap.Round)
                drawLine(Color.White.copy(.64f),tip+Offset(d*.035f,-d*.022f),pin-Offset(0f,d*.008f),d*.009f,StrokeCap.Round)
                drawCircle(Color(0xff3d3c41),d*.009f,pin)
            }
            drawCircle(Color.Black.copy(.25f),d*.045f,pivot+Offset(0f,d*.005f))
            drawCircle(Brush.linearGradient(listOf(Color.White,Color(0xffb2b4b9)),pivot-Offset(d*.02f,d*.02f),
                pivot+Offset(d*.02f,d*.02f)),d*.039f,pivot)
            drawCircle(Color(0xff29282d),d*.016f,pivot)
        }
    }
}

@Composable private fun StageText(target: LyricTarget, accent: Color, small: Boolean) {
    val h = hub
    if (h.sheet == Sheet.LYRICS) return
    key(target.song,h.member.id) {
        LyricContent(target,false) { sheet,index ->
            val text = when {
                sheet == null -> if (h.lyrics) "Finding lyrics…" else ""
                sheet.message.isNotEmpty() -> sheet.message
                else -> ""
            }
            if (sheet == null || text.isNotBlank()) {
                if (text.isNotBlank()) TextButton({ h.sheet = Sheet.LYRICS }) {
                    Icon(icons.Lyrics,null,tint = accent)
                    Spacer(Modifier.width(10.dp))
                    Text(text,color = accent,fontSize = 17.sp)
                }
            } else {
                val plain = remember(sheet) { sheet.plain.lines().filter(String::isNotBlank) }
                val timed = sheet.cues.isNotEmpty()
                val active = if (timed) index else 0
                AnimatedContent(active, transitionSpec = {
                    (slideInVertically(spring(.88f,310f)) { it/4 } + fadeIn()) togetherWith
                        (slideOutVertically { -it/4 } + fadeOut())
                },label = "Lyric line") { first ->
                    Column(Modifier.fillMaxWidth().clickable { h.sheet = Sheet.LYRICS }.testTag("stage-lyrics"),
                        verticalArrangement = Arrangement.spacedBy(if (small) 9.dp else 16.dp)) {
                        for (i in 0..if (small) 1 else 3) {
                            val line = if (timed) sheet.cues.getOrNull(first+i)?.text else plain.getOrNull(i)
                            if (i == 0 || !line.isNullOrBlank()) Text(line?.takeIf { it.isNotBlank() } ?: "•  •  •",
                                color = if (i == 0) Color.White else Color.White.copy(.81f-.14f*i),
                                fontFamily = FontFamily.Serif,fontSize = if (small) 20.sp else if (i==0) 29.sp else 24.sp,
                                lineHeight = 1.25.em,maxLines = if (i==0) 3 else 1,overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun VinylPlayer(title: String, artist: String?, cover: Bitmap?, time: Playhead?,
    lyrics: LyricTarget?, source: String, controls: @Composable () -> Unit) {
    val h = hub
    val theme by produceState(dusk,cover) {
        value = if (cover == null) dusk else withContext(Dispatchers.Default) {
            runCatching { sleeve(cover) }.getOrDefault(dusk)
        }
    }
    val accent by animateColorAsState(theme.accent,tween(520),label = "Record accent")
    val shades = LocalAccents.current.copy(main = accent, frost = Color.White,ink = Color(0xff1a1820))
    CompositionLocalProvider(LocalAccents provides shades,LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            RecordBackground(theme)
            val wide = maxWidth >= 660.dp && maxWidth > maxHeight
            val small = !wide || maxHeight < 580.dp
            val inset = if (wide) maxWidth*.083f else 24.dp
            @Composable fun Info(modifier: Modifier) {
                Column(modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.Center) {
                    Text(source.uppercase(),color = accent,fontSize = 13.sp,fontWeight = FontWeight.Bold,letterSpacing = 3.sp)
                    Spacer(Modifier.height(if (small) 8.dp else 18.dp))
                    Text(title,fontFamily = FontFamily.Serif,fontSize = if (small) 31.sp else 44.sp,lineHeight = 1.1.em,
                        fontWeight = FontWeight.SemiBold,maxLines = 3,overflow = TextOverflow.Ellipsis)
                    if (!artist.isNullOrBlank()) Text(artist,Modifier.padding(top = 9.dp),fontFamily = FontFamily.Serif,
                        color = accent,fontSize = if (small) 20.sp else 26.sp,maxLines = 2,lineHeight = 1.2.em,overflow = TextOverflow.Ellipsis)
                    if (lyrics != null) {
                        Spacer(Modifier.height(if (small) 12.dp else 34.dp))
                        StageText(lyrics,accent,small)
                    }
                }
            }
            Column(Modifier.fillMaxSize().padding(top = 60.dp,bottom = 18.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                if (wide) Row(Modifier.weight(1f).fillMaxWidth().padding(start = inset,end = inset*.65f),
                    verticalAlignment = Alignment.CenterVertically) {
                    Info(Modifier.weight(.92f).fillMaxHeight())
                    Record(cover,time,Modifier.weight(1.12f))
                } else {
                    Record(cover,time,Modifier.weight(1.04f))
                    Info(Modifier.fillMaxWidth().weight(1f).padding(horizontal = inset))
                }
                Column(Modifier.widthIn(max = 470.dp).fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) { controls() }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(16.dp).background(Color.Black.copy(.24f),CircleShape)) {
                if (lyrics != null) IconButton({ h.sheet = Sheet.LYRICS }) { Icon(icons.Lyrics,"Lyrics") }
                PlaybackSettingsButton()
            }
        }
    }
}
