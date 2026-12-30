package dev.homecentre

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs

data class SongKey(val title: String, val artist: String, val seconds: Long)
data class Cue(val start: Long, val text: String)
data class LyricSheet(val cues: List<Cue> = emptyList(), val plain: String = "", val message: String = "", val saved: Boolean = false) {
    fun current(position: Long): Int {
        val found = cues.binarySearchBy(position) { it.start }
        return if (found >= 0) found else -found - 2
    }
}

private val timestamp = Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
fun parseCues(lrc: String) = lrc.lineSequence().flatMap { line ->
    val text = line.replace(timestamp, "").trim()
    timestamp.findAll(line).map { match ->
        val (minutes, seconds, fraction) = match.destructured
        Cue(minutes.toLong()*60000 + seconds.toLong()*1000 + fraction.padEnd(3,'0').toLong(), text)
    }
}.sortedBy { it.start }.toList()

internal fun matchLyrics(song: SongKey, json: String): LyricSheet {
    return lyricMatches(json).asSequence()
        .filter { song.title.equals(it.song.title,true) && song.artist.equals(it.song.artist,true) }
        .filter { song.seconds <= 0 || abs(it.song.seconds-song.seconds) <= 6 }
        .minWithOrNull(compareBy<LyricMatch>({ it.sheet.cues.isEmpty() },
            { if (song.seconds > 0) abs(it.song.seconds-song.seconds) else 0L }))
        ?.sheet ?: LyricSheet(message = "No matching lyrics")
}

internal fun searchLyrics(song: SongKey): String {
    val url = Uri.parse("https://lrclib.net/api/search").buildUpon()
        .appendQueryParameter("track_name", song.title)
        .apply { if (song.artist.isNotBlank()) appendQueryParameter("artist_name",song.artist) }.build()
    val conn = URL(url.toString()).openConnection() as HttpsURLConnection
    return try {
        conn.connectTimeout = 6000
        conn.readTimeout = 9000
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("User-Agent","HomeCentre/0.11 (Android tablet)")
        check(conn.responseCode == 200)
        val reply = conn.inputStream.bufferedReader().use { reader ->
            buildString {
                val buffer = CharArray(8192)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    require(length + count <= 2000000)
                    append(buffer, 0, count)
                }
            }
        }
        reply
    } finally { conn.disconnect() }
}

internal data class LyricTarget(val song: SongKey, val position: () -> Long, val seek: ((Long) -> Unit)? = null)

internal fun AirPlayReceiver.lyricTarget(): LyricTarget? {
    val current = track.value ?: return null
    val title = current.title?.takeIf { it.isNotBlank() } ?: return null
    val artist = current.artist?.takeIf { it.isNotBlank() } ?: return null
    val song = SongKey(title,artist,clock.read(SystemClock.elapsedRealtime()).duration/1000)
    return LyricTarget(song,{ clock.read(SystemClock.elapsedRealtime()).position })
}

internal fun MediaController.lyricTarget(info: MediaMetadata? = metadata): LyricTarget? {
    val title = info?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val singer = info.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val key = SongKey(title, singer, info.getLong(MediaMetadata.METADATA_KEY_DURATION)/1000)
    val canSeek = (playbackState?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L
    return LyricTarget(key,::position,if (canSeek) transportControls::seekTo else null)
}

internal fun MediaController.position(): Long {
    val state = playbackState ?: return 0L
    val delta = if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0)
        ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0L
    return (state.position + delta).coerceAtLeast(0)
}

@Composable fun LyricsOption() {
    val h = hub
    Toggle("Online lyrics", h.lyrics) {
        h.lyrics = it
        h.storage.setting(h.member, "lyrics", it)
        if (!it) h.lyricCache.evictAll()
    }
    Text("Send the track title and artist to LRCLIB when shown in Music. Imported lyrics remain available offline for this profile.",
        style = MaterialTheme.typography.bodyMedium)
}

@Composable fun LyricsPage() {
    val h = hub
    val cast = Casting.session(false)?.player?.nowPlaying?.collectAsState()?.value
    val air = Casting.session(true)?.air
    val target = when {
        cast?.state in listOf("PLAYING","BUFFERING","PAUSED") -> null
        air.displayTrack() != null -> air?.lyricTarget()
        else -> remember(h.now) { h.music.current()?.lyricTarget() }
    }
    if (target == null) Text("The source hasn’t supplied a track title and artist.")
    else key(target.song,h.member.id) {
        if (!h.lyrics) LyricsOption()
        LyricContent(target,true)
    }
}

@Composable internal fun LyricContent(target: LyricTarget, expanded: Boolean,
    stage: @Composable ((LyricSheet?, Int) -> Unit)? = null) {
    val nav = cardActions
    val h = hub
    val song = target.song
    val user = h.member
    val online = h.lyrics
    var attempt by remember { mutableIntStateOf(0) }
    val lines by produceState<LyricSheet?>(null,song,attempt,online) {
        value = null
        val cached = h.lyricCache.get(song)
        if (cached != null && (online || cached.saved)) {
            value = cached
            return@produceState
        }
        val local = withContext(Dispatchers.IO) { LyricFile(h.storage,user,song).read() }
        if (local != null) {
            h.lyricCache.put(song,local)
            value = local
        } else if (!online) {
            value = LyricSheet(message = "Find lyrics")
        } else {
            delay(650)
            try {
                val result = withContext(Dispatchers.IO) { matchLyrics(song,searchLyrics(song)) }
                h.lyricCache.put(song,result)
                value = result
            } catch (e: Exception) {
                ensureActive()
                value = LyricSheet(message = "Couldn’t load lyrics")
            }
        }
    }
    val sheet = lines
    val currentTarget by rememberUpdatedState(target)
    var index by remember { mutableIntStateOf(-1) }
    LaunchedEffect(song,sheet) {
        index = -1
        if (sheet?.cues?.isNotEmpty() == true) while (isActive) {
            index = sheet.current(currentTarget.position())
            delay(250)
        }
    }
    if (stage != null) {
        stage(sheet,index)
        return
    }
    if (!expanded) {
        val preview = sheet?.cues?.getOrNull(index)?.text?.takeIf { it.isNotBlank() }
            ?: if (sheet == null) "Finding lyrics…" else sheet.message.ifEmpty { "View lyrics" }
        Text(preview, Modifier.fillMaxWidth().widgetSurface { nav.open(Sheet.LYRICS) },
            maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, color = mint)
        return
    }
    Text(song.title + "  ·  " + song.artist, style = MaterialTheme.typography.titleMedium)
    LyricImport(song,sheet) { attempt++ }
    when {
        sheet == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        sheet.message.isNotBlank() -> if (online) {
            Text(sheet.message)
            TextButton({ h.lyricCache.remove(song); attempt++ }) { Text("Try again") }
        }
        sheet.cues.isEmpty() -> Text(sheet.plain)
        else -> {
            val state = rememberLazyListState()
            var follow by remember { mutableStateOf(true) }
            LaunchedEffect(index,follow) {
                if (follow && index >= 0) state.animateScrollToItem((index - 2).coerceAtLeast(0))
            }
            Toggle("Follow playback", follow) { follow = it }
            LazyColumn(Modifier.height(300.dp), state) {
                itemsIndexed(sheet.cues) { i, cue ->
                    Text(cue.text, Modifier.fillMaxWidth().clickable(enabled = target.seek != null) {
                        target.seek?.invoke(cue.start)
                    }.padding(vertical = 8.dp), fontSize = 19.sp,
                        fontWeight = if (index == i) FontWeight.Bold else FontWeight.Normal,
                        color = if (index == i) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
    }
    if (online || sheet?.saved == true) Text(if (sheet?.saved == true) "Offline · LRCLIB" else "Lyrics via LRCLIB",
        style = MaterialTheme.typography.labelMedium)
}
