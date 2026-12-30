package dev.homecentre

import android.util.AtomicFile
import biweekly.Biweekly
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.time.*
import java.util.Date
import java.util.TimeZone
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

data class Appointment(val name: String, val start: Instant, val end: Instant,
                       val allDay: Boolean, val location: String)
data class CalendarFeed(val id: String, val name: String, val subscribed: Boolean,
                        val updated: Long, val events: List<Appointment>, val stale: Boolean = false)
data class ParsedCalendar(val title: String?, val events: List<Appointment>)

fun subscriptionUrl(input: String): String {
    val value = input.trim().replaceFirst(Regex("^webcal://",RegexOption.IGNORE_CASE),"https://")
    val uri = URI(value)
    require(uri.scheme.equals("https",true) && uri.host != null && uri.rawUserInfo == null && uri.rawFragment == null)
    return uri.toASCIIString()
}

private const val MAX_ICS = 5 * 1024 * 1024
fun readCalendar(stream: InputStream): String = stream.use {
    val bytes = ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    while (true) {
        val n = it.read(chunk)
        if (n < 0) break
        require(bytes.size() + n <= MAX_ICS) { "Maximum calendar size is 5 MiB" }
        bytes.write(chunk,0,n)
    }
    bytes.toString("UTF-8").removePrefix("\uFEFF")
}

private fun downloadCalendar(link: String): String {
    var address = URI(subscriptionUrl(link))
    repeat(5) {
        val conn = address.toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept","text/calendar, text/plain, */*")
            when (conn.responseCode) {
                in 200..299 -> return readCalendar(conn.inputStream)
                301,302,303,307,308 -> {
                    val next = address.resolve(requireNotNull(conn.getHeaderField("Location")))
                    address = URI(subscriptionUrl(next.toString()))
                }
                else -> throw ServiceError("Calendar returned HTTP ${conn.responseCode}. Check its private iCal link.")
            }
        } finally { conn.disconnect() }
    }
    throw ServiceError("Too many calendar redirects.")
}

fun parseCalendar(raw: String, day: LocalDate = LocalDate.now()): ParsedCalendar {
    val text = raw.trim()
    require(text.startsWith("BEGIN:VCALENDAR", true) && text.endsWith("END:VCALENDAR",true))
    val calendar = requireNotNull(Biweekly.parse(text).first())
    val zone = ZoneId.systemDefault()
    val first = day.minusDays(7).atStartOfDay(zone).toInstant()
    val last = day.plusDays(91).atStartOfDay(zone).toInstant()
    val overrides = calendar.events.mapNotNull { event ->
        event.recurrenceId?.value?.let { event.uid?.value to it.time }
    }.toSet()
    val events = mutableListOf<Appointment>()
    for (event in calendar.events) {
        if (event.status?.isCancelled == true) continue
        val property = event.dateStart ?: continue
        val start = property.value ?: continue
        val allDay = !start.hasTime()
        val info = calendar.timezoneInfo
        val tz = info.getTimezone(property)?.timeZone ?: if (allDay || info.isFloating(property))
            TimeZone.getDefault() else TimeZone.getTimeZone("UTC")
        val end = event.dateEnd?.value
        val duration = (end?.let { it.time - start.time } ?: event.duration?.value?.toMillis()
            ?: if (allDay) 86400000L else 0L).coerceAtLeast(0)
        val title = event.summary?.value?.trim()?.take(300).orEmpty().ifBlank { "Untitled event" }
        fun include(whenMs: Long) {
            if (event.recurrenceId == null && (event.uid?.value to whenMs) in overrides) return
            val date = Instant.ofEpochMilli(whenMs)
            val finish = if(allDay) date.atZone(zone).plusDays(((duration + 43200000L) / 86400000L).coerceAtLeast(1)).toInstant()
                else date.plusMillis(duration)
            if (date >= last || finish < first) return
            events += Appointment(title,date,finish,allDay,event.location?.value.orEmpty().take(200))
            require(events.size <= 20000)
        }
        if (event.recurrenceRule == null && event.recurrenceDates.isEmpty()) include(start.time)
        else {
            val rule = event.recurrenceRule?.value
            if (rule != null && rule.frequency.name in setOf("SECONDLY","MINUTELY")) {
                throw ServiceError("This calendar repeats more often than hourly.")
            }
            val iterator = event.getDateIterator(tz) ?: continue
            iterator.advanceTo(Date.from(first.minusMillis(duration)))
            var count = 0
            while (iterator.hasNext() && count++ < 5000) {
                val item = iterator.next()
                if (item.time >= last.toEpochMilli()) break
                include(item.time)
            }
        }
    }
    val title = calendar.names.firstOrNull()?.value ?: calendar.getExperimentalProperty("X-WR-CALNAME")?.value
    return ParsedCalendar(title?.take(80),events.distinct().sortedBy { it.start })
}

private data class Source(val link: String, val label: String, val body: String, val updated: Long)

class CalendarFiles(private val store: Household, private val member: Member,
                    private val download: (String) -> String = ::downloadCalendar) {
    private val dir = store.calendarFiles(member.id)
    private fun file(id: String) = AtomicFile(File(dir, "$id.feed"))
    private fun load(id: String): Source {
        val data = JSONObject(store.decrypt("${member.id}/$id",file(id).readFully()))
        return Source(data.getString("link"),data.getString("name"),data.getString("body"),data.getLong("updated"))
    }
    private suspend fun save(id: String, source: Source) {
        val json = JSONObject().put("link",source.link).put("name",source.label)
            .put("body",source.body).put("updated",source.updated)
        val bytes = store.encrypt("${member.id}/$id", json.toString())
        coroutineContext.ensureActive()
        if (!store.members().any { it.id == member.id }) return
        dir.mkdirs()
        val target = file(id)
        val out = target.startWrite()
        try { out.write(bytes); target.finishWrite(out) }
        catch (e: Exception) { target.failWrite(out); throw e }
    }
    private fun ids() = dir.listFiles().orEmpty().filter { it.extension == "feed" }.map { it.nameWithoutExtension }
    fun remove(id:String) = file(id).delete()
    suspend fun add(label: String, url: String, content: String?) {
        val link = if (content == null) subscriptionUrl(url) else ""
        val body = content ?: download(link)
        val parsed = parseCalendar(body)
        val existing = if (link.isNotEmpty()) ids().firstOrNull { runCatching { load(it).link == link }.getOrDefault(false) } else null
        val id = existing ?: UUID.randomUUID().toString()
        val name = label.trim().ifBlank { parsed.title ?: if (link.isEmpty()) "Imported calendar" else URI(link).host }
        save(id, Source(link,name,body,System.currentTimeMillis()))
    }
    suspend fun list(force: Boolean, offline: Boolean = false): List<CalendarFeed> = ids().map { id ->
        coroutineContext.ensureActive()
        val source = try { load(id) } catch (_: Exception) {
            return@map CalendarFeed(id, "Unreadable calendar",false,0,emptyList(),true)
        }
        val remote = source.link.isNotBlank()
        var stale = false
        if (!offline && remote && (force || System.currentTimeMillis()-source.updated >= 3600000L)) {
            try {
                val data = download(source.link)
                val parsed = parseCalendar(data)
                val now = System.currentTimeMillis()
                save(id,source.copy(body=data,updated=now))
                return@map CalendarFeed(id,source.label,true,now,parsed.events)
            } catch (_: Exception) { coroutineContext.ensureActive(); stale = true }
        }
        val parsed = runCatching { parseCalendar(source.body) }.getOrNull()
        CalendarFeed(id,source.label,remote,source.updated,parsed?.events.orEmpty(),stale || parsed == null)
    }.sortedBy { it.name }
}
