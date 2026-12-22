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

import android.media.MediaMetadata
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.LifecycleResumeEffect

const val AIRPLAYER = "io.github.seancheung.airplayer"
const val AIRSCREEN = "com.ionitech.airscreen"
private const val AIRSCREEN_STORE = "https://play.google.com/store/apps/details?id=com.ionitech.airscreen"

fun receiverPackages(protocol: Sheet) = when(protocol) {
    Sheet.AIRPLAY -> listOf(AIRPLAYER, AIRSCREEN)
    Sheet.CAST -> listOf(AIRSCREEN)
    else -> emptyList()
}

private fun receiverName(id: String) = when(id) {
    AIRPLAYER -> "AirPlayer"
    AIRSCREEN -> "AirScreen"
    else -> null
}

@Composable fun ReceiverSetup(protocol: Sheet) {
    val h = hub
    val ctx = activity
    val airplay = protocol == Sheet.AIRPLAY
    var receivers by remember { mutableStateOf(emptyList<Pair<String, Intent>>()) }
    LifecycleResumeEffect(protocol) {
        receivers = receiverPackages(protocol).mapNotNull { id ->
            val launch = ctx.packageManager.getLaunchIntentForPackage(id)
                ?: ctx.packageManager.getLeanbackLaunchIntentForPackage(id)
            launch?.let { id to it }
        }
        onPauseOrDispose { }
    }
    val player = remember(h.now) { h.music.current() }
    val session = player?.takeIf { it.packageName in receiverPackages(protocol) }
    if (session != null) {
        Text("${receiverName(session.packageName)} · ${session.song ?: "Media session"}")
        Transport()
    }
    Text(if (airplay) "Open a receiver, then choose its name in AirPlay or Screen Mirroring on your iPhone, iPad or Mac."
        else "Start Cast in AirScreen. In a compatible Android app or in Chrome, tap Cast and choose the name shown on the tablet.")
    Text("Keep both devices on the same trusted Wi-Fi. Use the receiver app to stop sharing.")
    receivers.forEach { (id, launch) ->
        Button({ h.sheet = null; ctx.launch(launch) }, Modifier.fillMaxWidth()) {
            Text("Open ${receiverName(id)}")
        }
    }
    if (receivers.none { it.first == AIRSCREEN }) {
        OutlinedButton({ ctx.open(AIRSCREEN_STORE) }) { Text("Get AirScreen on Google Play") }
    }
    if (airplay && receivers.none { it.first == AIRPLAYER }) {
        OutlinedButton({ ctx.open("https://github.com/seancheung/airplayer/releases/latest") }) {
            Text("AirPlayer releases")
        }
    }
    Text("These receivers run separately. Support varies by tablet and sender, especially for protected content.",
        style = MaterialTheme.typography.bodyMedium)
    if (!h.music.allowed) TextButton({ h.sheet = Sheet.MUSIC }) { Text("Set up playback controls") }
}

@Composable private fun Vinyl(modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(Color(0xff070f20))
        for (i in 10..23) drawCircle(Color(0xff454e69), r*i/24, style = Stroke(.65.dp.toPx()))
        for (start in listOf(105f,285f)) drawArc(Color.White.copy(.10f),start,32f,true)
        drawCircle(peach,r*.42f)
        drawCircle(ink,r*.075f)
    }
}

@Composable fun MusicWidget() {
    val h = hub
    val ctx = activity
    val player = remember(h.now) { h.music.current() }
    val metadata = player?.metadata
    val cover = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    val source = player?.packageName?.let { receiverName(it) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp)) {
        val compact = maxWidth < 352.dp
        val side = if (compact) 72.dp else minOf(maxWidth*.27f, maxHeight*.49f)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icons.GraphicEq, null, tint = peach)
                Spacer(Modifier.width(10.dp))
                Text(source ?: if(player == null) "Music" else "Now playing",
                    fontWeight = FontWeight.SemiBold, fontSize = 21.sp, modifier = Modifier.weight(1f))
                IconButton({ h.sheet = Sheet.MUSIC }) { Icon(icons.MoreHoriz, "Playback settings") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 20.dp)) {
                if (cover == null) Vinyl(Modifier.size(side))
                else Image(cover.asImageBitmap(),null,Modifier.size(side).clip(RoundedCornerShape(22.dp)),contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(player?.song ?: if (player == null) "Apple Music" else "Media session",
                        fontSize = if(compact) 20.sp else 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(player?.artist ?: if (player == null) "Play here or stream from a phone" else "On this tablet",
                        color = sky, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (player != null) Transport()
                }
                if (player == null) FilledIconButton({ ctx.apple() }, Modifier.size(if(compact) 48.dp else 64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = peach, contentColor = ink)) {
                    Icon(icons.PlayArrow, "Open Apple Music", Modifier.size(32.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Sheet.AIRPLAY, Sheet.CAST).forEach { protocol ->
                    val apple = protocol == Sheet.AIRPLAY
                    Button({ h.sheet = protocol }, Modifier.weight(1f).height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (player?.packageName in receiverPackages(protocol)) mint else frost.copy(.14f),
                            contentColor = if (player?.packageName in receiverPackages(protocol)) ink else frost),
                        shape = RoundedCornerShape(19.dp), contentPadding = PaddingValues(4.dp)) {
                        Icon(if(apple) icons.Airplay else icons.Cast,null,Modifier.size(21.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if(apple) "AirPlay" else "Google Cast", fontSize = if (compact) 14.sp else 16.sp)
                    }
                }
            }
        }
    }
}
