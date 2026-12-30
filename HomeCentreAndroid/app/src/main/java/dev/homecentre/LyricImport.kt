package dev.homecentre

import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class LyricMatch(val song: SongKey, val album: String, val sheet: LyricSheet)

internal fun lyricMatches(json: String): List<LyricMatch> {
    val records = JSONArray(json)
    return (0 until records.length()).mapNotNull { index ->
        val item = records.optJSONObject(index) ?: return@mapNotNull null
        fun field(name: String) = if (item.isNull(name)) "" else item.optString(name).trim()
        val key = SongKey(field("trackName"),field("artistName"),item.optLong("duration"))
        if (key.title.isEmpty() || key.artist.isEmpty()) return@mapNotNull null
        val timed = field("syncedLyrics")
        val plain = field("plainLyrics")
        if (timed.length + plain.length > 180000) return@mapNotNull null
        val cues = parseCues(timed)
        val sheet = when {
            item.optBoolean("instrumental") -> LyricSheet(message = "Instrumental")
            cues.isEmpty() && plain.isEmpty() -> return@mapNotNull null
            else -> LyricSheet(cues,plain)
        }
        LyricMatch(key,field("albumName"),sheet)
    }
}

// Keep explicitly imported text separate from the automatic memory cache.
internal class LyricFile(storage: Household, member: Member, song: SongKey) {
    private val dir = storage.lyricFiles(member.id)
    private val file = AtomicFile(dir.resolve(UUID.nameUUIDFromBytes(
        JSONArray(listOf(song.title.lowercase(),song.artist.lowercase(),song.seconds)).toString().toByteArray()
    ).toString()+".lyrics"))

    fun read(): LyricSheet? = runCatching {
        val json = JSONObject(String(file.readFully(),Charsets.UTF_8))
        val cues = json.getJSONArray("cues")
        LyricSheet(List(cues.length()) { i ->
            val pair = cues.getJSONArray(i)
            Cue(pair.getLong(0),pair.getString(1))
        },json.getString("plain"), saved = true)
    }.getOrNull()

    fun save(sheet: LyricSheet?) {
        if (sheet == null) return file.delete()
        val lines = JSONArray()
        sheet.cues.forEach { lines.put(JSONArray().put(it.start).put(it.text)) }
        val bytes = JSONObject().put("cues",lines).put("plain",sheet.plain).toString().toByteArray()
        dir.mkdirs()
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}

@Composable internal fun LyricImport(song: SongKey, lines: LyricSheet?, refresh: () -> Unit) {
    val h = hub
    val member = h.member
    var search by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var results by remember { mutableStateOf(emptyList<LyricMatch>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun runTask(block: suspend () -> Unit) {
        busy = true
        message = ""
        scope.launch {
            try { block() }
            catch (e: Exception) {
                ensureActive()
                message = "Couldn’t complete the request. Please try again."
            } finally { busy = false }
        }
    }
    fun save(sheet: LyricSheet?) = runTask {
        withContext(Dispatchers.IO) { LyricFile(h.storage,member,song).save(sheet) }
        h.lyricCache.remove(song)
        search = false
        refresh()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (lines?.saved == true) OutlinedButton({ save(null) },enabled = !busy) { Text("Remove offline copy") }
        else if (lines != null && lines.message.isEmpty()) {
            Button({ save(lines) },enabled = !busy) { Text("Save lyrics offline") }
        }
        if (h.lyrics) TextButton({ search = !search },enabled = !busy) {
            Text(if (search) "Close search" else "Find another version")
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (message.isNotBlank()) Text(message)
    if (!search || !h.lyrics) return
    OutlinedTextField(title,{ title = it.take(240) },label = { Text("Track title") },singleLine = true,enabled = !busy)
    OutlinedTextField(artist,{ artist = it.take(240) },label = { Text("Artist") },singleLine = true,enabled = !busy)
    Button({
        val query = SongKey(title.trim(),artist.trim(),0)
        runTask {
            results = emptyList()
            results = withContext(Dispatchers.IO) { lyricMatches(searchLyrics(query)).filter { it.sheet.message.isBlank() } }
            if (results.isEmpty()) message = "No lyrics found. Try a shorter title."
        }
    },enabled = !busy && title.isNotBlank()) { Text("Search LRCLIB") }
    if (results.isNotEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 268.dp)) {
        items(results) { match ->
            Row(Modifier.fillMaxWidth(),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(match.song.title,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Text(listOf(match.song.artist,match.album).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,maxLines = 2,overflow = TextOverflow.Ellipsis)
                    val s = match.song.seconds
                    Text("%d:%02d · ".format(s/60,s%60) + if (match.sheet.cues.isEmpty()) "Plain" else "Timed",
                        style = MaterialTheme.typography.labelMedium)
                }
                TextButton({ save(match.sheet) },enabled = !busy) { Text("Import") }
            }
        }
    }
}
