package dev.homecentre

import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.LifecycleResumeEffect

const val AIRPLAYER = "io.github.seancheung.airplayer"
const val AIRSCREEN = "com.ionitech.airscreen"
internal const val LEANCAST = "app.solocraft.leancast"
private const val AIRSCREEN_STORE = "https://play.google.com/store/apps/details?id=com.ionitech.airscreen"

fun receiverPackages(protocol: Sheet) = when(protocol) {
    Sheet.AIRPLAY -> listOf(AIRPLAYER, AIRSCREEN)
    Sheet.CAST -> listOf(AIRSCREEN)
    else -> emptyList()
}

private fun receiverName(id: String) = when(id) {
    AIRPLAYER -> "AirPlayer"
    AIRSCREEN -> "AirScreen"
    LEANCAST -> "LeanCast"
    else -> null
}

// LeanCast runs its own DLNA service. Launching it does not start either built-in receiver.
@Composable private fun leanCastIntent(): Intent? {
    val pm = activity.packageManager
    var launch by remember { mutableStateOf<Intent?>(null) }
    LifecycleResumeEffect(pm) {
        launch = pm.getLaunchIntentForPackage(LEANCAST) ?: pm.getLeanbackLaunchIntentForPackage(LEANCAST)
        onPauseOrDispose { }
    }
    return launch
}

@Composable fun DlnaShortcut() {
    val nav = cardActions
    val ctx = activity
    val h = hub
    val launch = leanCastIntent()
    if (launch == null) {
        Shortcut(icons.Tv, "Get LeanCast for DLNA", {
            ctx.open("https://github.com/addozhang/leancast/releases/latest")
        }, "Open the Android receiver releases for Bilibili and other DLNA apps")
    } else {
        Shortcut(icons.Tv, "Open LeanCast · DLNA", {
            nav.back()
            ctx.launch(launch)
        }, "In Bilibili, tap TV (投屏) and select LeanCast on the same trusted Wi-Fi.")
    }
}

@Composable fun ReceiverSetup(protocol: Sheet) {
    val nav = cardActions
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
    val shared = Casting.session(airplay)
    BackgroundOption()
    Text(if (airplay) "Use your music app’s AirPlay menu for track info; Screen Mirroring skips it. Trusted Wi-Fi only."
        else "Plays HTTPS links from Cast senders. No Apple Music, DRM or mirroring. Trusted Wi-Fi only.")
    Button({
        nav.back()
        ctx.startActivity(Intent(ctx, ReceiverActivity::class.java)
            .putExtra("airplay", airplay).putExtra("shared", shared != null))
    }, Modifier.fillMaxWidth(), enabled = shared != null || !Casting.enabled(ctx)) {
        Text(if (shared != null) "View full screen" else if (airplay) "Start AirPlay here" else "Start Cast here")
    }
    Text("Other receiver apps", style = MaterialTheme.typography.titleMedium)
    if (!airplay) DlnaShortcut()
    receivers.forEach { (id, launch) ->
        OutlinedButton({ nav.back(); ctx.launch(launch) }, Modifier.fillMaxWidth()) {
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
    Text("These apps run separately. Use their controls to stop sharing.",
        style = MaterialTheme.typography.bodyMedium)
    if (!h.music.allowed) TextButton({ nav.open(Sheet.MUSIC) }) { Text("Set up playback controls") }
}

@Composable private fun Vinyl(modifier: Modifier) {
    val labelColour = peach
    val shades = LocalAccents.current
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(shades.shadow)
        for (i in 10..23) drawCircle(shades.secondary.copy(.36f), r*i/24, style = Stroke(.65.dp.toPx()))
        for (start in listOf(105f,285f)) drawArc(shades.frost.copy(.10f),start,32f,true)
        drawCircle(labelColour,r*.42f)
        drawCircle(shades.ink,r*.075f)
    }
}

internal fun MediaMetadata.artwork() = getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
    ?: getBitmap(MediaMetadata.METADATA_KEY_ART)
    ?: getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

@Composable internal fun AirPlayReceiver?.displayTrack(): AirPlayTrack? {
    if (this == null) return null
    val fallback = when {
        mirroring.collectAsState().value -> "Screen mirroring"
        audioActive.collectAsState().value -> "AirPlay audio"
        else -> return null
    }
    val current = track.collectAsState().value
    return AirPlayTrack(current?.title ?: fallback, current?.artist)
}

@Composable internal fun BoxScope.AirPlayBackdrop(art: android.graphics.Bitmap) {
    Image(art.asImageBitmap(), null, Modifier.matchParentSize()
        .blur(12.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle), contentScale = ContentScale.Crop)
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
        Color.Black.copy(.65f), Color.Black.copy(.60f), Color.Black.copy(.78f)
    ))))
}

private val AlbumCoverShape = RoundedCornerShape(14)

@Composable internal fun AirPlayCover(art: android.graphics.Bitmap, modifier: Modifier) {
    Image(art.asImageBitmap(), "AirPlay album artwork",
        modifier.clip(AlbumCoverShape).border(1.dp, Color.White.copy(.18f), AlbumCoverShape),
        contentScale = ContentScale.Crop)
}

@Composable internal fun BoxScope.MediaBackdrop() {
    val air = Casting.session(true)?.air ?: return
    val cast = Casting.session(false)?.player?.nowPlaying?.collectAsState()?.value
    if (cast?.state in listOf("BUFFERING", "PLAYING", "PAUSED")) return
    if (air.audioActive.collectAsState().value || air.mirroring.collectAsState().value) {
        air.cover.collectAsState().value?.let { AirPlayBackdrop(it) }
    }
}

@Composable internal fun PlaybackSettingsButton() {
    val nav = cardActions
    IconButton({ nav.open(Sheet.MUSIC) }) { Icon(icons.MoreHoriz, "Playback settings") }
}

// Android can hand us a fresh controller wrapper on each tick. Observe the
// actual session so its (potentially large) cover crosses IPC only on change.
internal val LocalMediaMetadata = compositionLocalOf<MediaMetadata?> { null }

@Composable internal fun sessionMetadata(player: MediaController?): MediaMetadata? {
    if (player == null) return null
    var info by remember(player.sessionToken) { mutableStateOf(player.metadata) }
    DisposableEffect(player.sessionToken) {
        val listener = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) { info = metadata }
        }
        player.registerCallback(listener)
        onDispose { player.unregisterCallback(listener) }
    }
    return info
}

@Composable internal fun MusicWidget(player: MediaController?, focused: Boolean = false) {
    val h = hub
    val ctx = activity
    val apple = Casting.session(true)?.air
    val cast = Casting.session(false)?.player
    val media = cast?.nowPlaying?.collectAsState()?.value
    val casting = media?.state in listOf("BUFFERING", "PLAYING", "PAUSED")
    val air = if (!casting) apple.displayTrack() else null
    val metadata = LocalMediaMetadata.current
    val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val localTime = player?.let { remember(h.now,it,duration) { Playhead(it.position(),duration,it.playing) } }
    val lyrics = if (casting) null else if (air != null) apple?.lyricTarget() else player?.lyricTarget(metadata)
    val cover = when {
        casting -> null
        air != null -> apple?.cover?.collectAsState()?.value
        else -> metadata?.artwork()
    }
    val title = when {
        casting -> media?.title ?: "Google Cast"
        air != null -> air.title.orEmpty()
        player != null -> metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Now playing"
        else -> "Apple Music"
    }
    val artist = when {
        casting -> null
        air != null -> air.artist
        player != null -> metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: receiverName(player.packageName)
        else -> "Play here or stream from a phone"
    }
    val idle = !casting && air == null && player == null
    val full = LocalFullWidget.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (!focused && !full && cover != null && air != null) AirPlayBackdrop(cover)
        val compact = maxHeight < 300.dp || maxWidth < 315.dp
        val wall = focused && !full
        val pad = if (wall) 10.dp else if (compact) 14.dp else 20.dp
        val gap = if (compact || wall) 12.dp else 16.dp
        val showArtwork = !wall || maxWidth >= 184.dp && maxHeight >= 154.dp
        // Use a share of the card width and fit the square into the space
        // left by the playback controls. Track details keep the rest.
        val artwork = if (wall) Modifier.widthIn(max = minOf(maxWidth * .44f,(maxWidth - 120.dp).coerceAtLeast(0.dp))).aspectRatio(1f)
            else Modifier.size(minOf(maxWidth*.32f,
                (maxHeight - pad*2 - if (compact) 112.dp else 148.dp).coerceAtLeast(48.dp)))
        @Composable fun Artwork() {
            when {
                cover == null -> Vinyl(artwork)
                air != null -> AirPlayCover(cover, artwork)
                else -> Image(cover.asImageBitmap(),"Album art",artwork.clip(AlbumCoverShape),contentScale = ContentScale.Crop)
            }
        }
        @Composable fun Details(modifier: Modifier) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold.adjusted(), fontFamily = headingFamily,
                    fontSize = if (compact || wall) 19.sp else 23.sp,
                    lineHeight = 1.12.em, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                if (!artist.isNullOrBlank()) Text(artist,
                    color = if (cover != null && air != null) Color.White.copy(.86f) else sky,
                    fontSize = if (compact || wall) 14.sp else 15.sp,
                    lineHeight = 1.24.em, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (lyrics != null && h.lyrics && h.sheet != Sheet.LYRICS) {
                    key(lyrics.song,h.member.id) { LyricContent(lyrics,false) }
                }
            }
        }
        @Composable fun Controls() {
            when {
                casting && cast != null && media != null -> {
                    val pos = (media.position*1000).toLong()
                    val length = (media.duration*1000).toLong()
                    val seekable = length > 0 && cast.exoPlayer.isCurrentMediaItemSeekable
                    val playing = cast.exoPlayer.playWhenReady
                    PlayerControls(Playhead(pos,length,playing), compact,
                        seek = if (seekable) ({ cast.seek(it/1000f) }) else null,
                        previous = if (seekable) ({ cast.seek((media.position-10).coerceAtLeast(0f)) }) else null,
                        toggle = if (playing) cast::pause else cast::play,
                        next = if (seekable) ({ cast.seek((media.position+10).coerceAtMost(media.duration)) }) else null,
                        cast = true)
                }
                air != null && apple != null -> AirPlayback(apple,compact)
                player != null && localTime != null -> {
                    val actions = player.playbackState?.actions ?: 0L
                    fun supports(flag: Long) = actions and flag != 0L
                    val transport = player.transportControls
                    val playPause = PlaybackState.ACTION_PLAY_PAUSE or
                        if (localTime.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
                    PlayerControls(localTime,compact,
                        seek = if (supports(PlaybackState.ACTION_SEEK_TO)) transport::seekTo else null,
                        previous = if (supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) transport::skipToPrevious else null,
                        toggle = if (supports(playPause)) ({ if (player.playing) transport.pause() else transport.play() }) else null,
                        next = if (supports(PlaybackState.ACTION_SKIP_TO_NEXT)) transport::skipToNext else null)
                }
                else -> IdleSources()
            }
        }
        if (full) {
            val time = when {
                casting && media != null -> Playhead((media.position*1000).toLong(), (media.duration*1000).toLong(), media.state == "PLAYING")
                air != null -> remember(h.now,apple,air) { apple?.clock?.read(android.os.SystemClock.elapsedRealtime()) }
                else -> localTime
            }
            VinylPlayer(title,artist,cover,time,lyrics,when {
                casting -> "Google Cast"
                air != null -> "AirPlay"
                idle -> "Listen"
                else -> "Now playing"
            }) { Controls() }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = pad).padding(
                top = if (focused) 0.dp else pad, bottom = pad)) {
                if (idle && !focused) Row(verticalAlignment = Alignment.CenterVertically) {
                    Emblem(icons.GraphicEq,36.dp,peach,ink)
                    Spacer(Modifier.width(10.dp))
                    Text("Music", fontFamily = headingFamily, fontWeight = FontWeight.SemiBold.adjusted(),
                        fontSize = 21.sp, modifier = Modifier.weight(1f))
                    PlaybackSettingsButton()
                }
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    if (showArtwork) Artwork()
                    Details(Modifier.weight(1f))
                    if (!focused && !idle) PlaybackSettingsButton()
                    if (idle && !focused) FilledIconButton({ ctx.apple() },Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = mint,contentColor = ink)) {
                        Icon(icons.PlayArrow,"Open Apple Music",Modifier.size(24.dp))
                    }
                }
                Controls()
            }
        }
    }
}

@Composable private fun IdleSources() {
    val nav = cardActions
    val h = hub
    val ctx = activity
    val dlna = leanCastIntent()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        if (h.focusMode) FilledIconButton(ctx::apple) { Icon(icons.PlayArrow, "Open Apple Music") }
        TextButton({ nav.open(Sheet.AIRPLAY) }, contentPadding = PaddingValues(6.dp)) {
            Icon(icons.Airplay, "AirPlay",Modifier.size(19.dp),tint = mint)
            if (!h.focusMode) Text("AirPlay",Modifier.padding(start = 6.dp),color = frost)
        }
        TextButton({ nav.open(Sheet.CAST) }, contentPadding = PaddingValues(6.dp)) {
            Icon(icons.Cast,"Google Cast",Modifier.size(19.dp),tint = mint)
            if (!h.focusMode) Text("Google Cast",Modifier.padding(start = 6.dp),color = frost)
        }
        if (dlna != null) TextButton({ ctx.launch(dlna) },contentPadding = PaddingValues(6.dp)) {
            Text("DLNA",color = frost)
        }
    }
}
