package dev.homecentre

import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import java.util.Locale

private fun mediaTime(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s/3600, s/60%60, s%60)
    else String.format(Locale.ROOT, "%d:%02d", s/60, s%60)
}

@Composable internal fun AirPlayback(air: AirPlayReceiver, compact: Boolean) {
    val h = hub
    val controls by air.remote.available.collectAsState()
    val time by produceState(air.clock.read(SystemClock.elapsedRealtime()), air) {
        while (true) {
            value = air.clock.read(SystemClock.elapsedRealtime())
            delay(250)
        }
    }
    fun send(action: AirAction) = air.remote.send(action) {
        h.tell("The AirPlay sender didn’t accept the playback command.")
    }
    PlayerControls(time, compact, seek = null,
        previous = if (controls) ({ send(AirAction.Previous) }) else null,
        toggle = if (controls) ({ send(AirAction.Toggle) }) else null,
        next = if (controls) ({ send(AirAction.Next) }) else null)
}

@Composable internal fun PlayerControls(
    time: Playhead, compact: Boolean, seek: ((Long) -> Unit)?,
    previous: (() -> Unit)?, toggle: (() -> Unit)?, next: (() -> Unit)?,
    cast: Boolean = false
) {
    val active = mint
    val background = frost.copy(.16f)
    val big = LocalFullWidget.current
    val wall = LocalCardActions.current != null && !big
    val height = if (big) 56.dp else 48.dp
    val gap = if (compact) 4.dp else if (big) 8.dp else 6.dp
    WaveProgress(time, seek, compact)
    Spacer(Modifier.height(gap))
    val roundness by animateDpAsState(if (time.playing) (if (big) 20.dp else 15.dp) else height/2,
        spring(dampingRatio = .7f, stiffness = 430f), label = "Play shape")
    @Composable fun Side(icon: ImageVector, name: String, action: (() -> Unit)?, left: Boolean) {
        val end = height/2
        val shape = if (left) RoundedCornerShape(end, 12.dp, 12.dp, end) else RoundedCornerShape(12.dp, end, end, 12.dp)
        FilledTonalIconButton(onClick = { action?.invoke() }, enabled = action != null,
            modifier = if (big) Modifier.size(height*1.18f,height-2.dp) else Modifier.size(48.dp),
            shape = shape, colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = background, contentColor = frost,
                disabledContainerColor = frost.copy(.08f), disabledContentColor = frost.copy(.45f))) {
            Icon(icon, name, Modifier.size(height*.48f))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        Side(if (cast) icons.Replay10 else icons.SkipPrevious, if (cast) "Back 10 seconds" else "Previous", previous, true)
        FilledIconButton(onClick = { toggle?.invoke() }, enabled = toggle != null,
            modifier = Modifier.size(if (big) height*1.52f else if (compact || wall) 56.dp else 64.dp,height),
            shape = RoundedCornerShape(roundness),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = active, contentColor = ink,
                disabledContainerColor = active.copy(.36f), disabledContentColor = frost.copy(.7f))) {
            Icon(if (time.playing) icons.Pause else icons.PlayArrow,
                if (time.playing) "Pause" else "Play", Modifier.size(if (big) height*.64f else 26.dp))
        }
        Side(if (cast) icons.Forward10 else icons.SkipNext, if (cast) "Forward 10 seconds" else "Next", next, false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun WaveProgress(time: Playhead, seek: ((Long) -> Unit)?, compact: Boolean) {
    val total = time.duration
    val progress = if (total > 0) (time.position.toFloat()/total).coerceIn(0f, 1f) else 0f
    var drag by remember(total) { mutableStateOf<Float?>(null) }
    val fraction = drag ?: progress
    val accent = mint
    val remaining = frost.copy(.42f)
    val wave = if (time.playing && drag == null && progress > 0f) {
        rememberInfiniteTransition(label = "Playback").animateFloat(0f, 1f,
            infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "Travelling wave")
    } else null
    val height = if (compact) 42.dp else 52.dp
    Box(Modifier.fillMaxWidth().height(height).testTag("media-timeline")) {
        val interactive = seek != null && total > 0
        val semantics = when {
            interactive -> Modifier
            total > 0 -> Modifier.progressSemantics(progress)
            else -> Modifier.progressSemantics()
        }
        val path = remember { Path() }
        Canvas(Modifier.fillMaxWidth().height(height - 16.dp).then(semantics)) {
            val padding = 6.dp.toPx()
            val end = size.width - padding
            val x = padding + (end-padding)*fraction
            val y = center.y
            val stroke = 4.dp.toPx()
            val gap = 7.dp.toPx()
            val unplayed = if (total > 0) x + gap else padding
            if (unplayed < end) drawLine(remaining, Offset(unplayed,y),Offset(end,y),stroke, StrokeCap.Round)
            if (x - gap > padding) {
                val period = 24.dp.toPx()
                val amplitude = 3.6.dp.toPx()
                path.reset()
                var start = padding + ((wave?.value ?: 0f)-1f)*period
                path.moveTo(start, y)
                while (start < x) {
                    path.cubicTo(start+period*.18f,y-amplitude*1.34f,start+period*.32f,y-amplitude*1.34f,start+period*.5f,y)
                    path.cubicTo(start+period*.68f,y+amplitude*1.34f,start+period*.82f,y+amplitude*1.34f,start+period,y)
                    start += period
                }
                clipRect(left = padding, right = x-gap) {
                    drawPath(path, accent, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            if (total > 0) {
                val half = if (compact) 9.dp.toPx() else 11.dp.toPx()
                drawLine(accent,Offset(x,y-half),Offset(x,y+half),4.dp.toPx(),StrokeCap.Round)
            }
        }
        Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter), horizontalArrangement = Arrangement.SpaceBetween) {
            val elapsed = if (drag == null) time.position else (fraction*total).toLong()
            Text(mediaTime(elapsed), fontFamily = numberFont, color = frost, fontSize = 12.sp)
            Text(if (total > 0) mediaTime(total) else "–:––", fontFamily = numberFont, color = frost, fontSize = 12.sp)
        }
        if (interactive) {
            Slider(value = fraction, onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { seek?.invoke((it*total).toLong()) }
                    drag = null
                }, modifier = Modifier.fillMaxSize().semantics { contentDescription = "Seek" },
                thumb = { Spacer(Modifier.width(12.dp)) }, track = { Spacer(Modifier.fillMaxWidth()) })
        }
    }
}
