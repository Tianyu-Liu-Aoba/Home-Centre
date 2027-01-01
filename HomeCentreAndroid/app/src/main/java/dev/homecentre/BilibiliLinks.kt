package dev.homecentre

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

internal const val BILIBILI_HOME = "https://www.bilibili.com/"
internal const val BILIBILI_PLAYER = "https://player.bilibili.com/player.html"

internal sealed interface BilibiliLink {
    val pageUrl: String

    data class Video(val id: String, val part: Int? = null, val seconds: Long? = null) : BilibiliLink {
        private val parameters = listOfNotNull(part?.let { "p=$it" }, seconds?.let { "t=$it" })
        override val pageUrl = BILIBILI_HOME + "video/$id/" +
            if (parameters.isEmpty()) "" else parameters.joinToString("&", prefix = "?")

        val playerUrl: String
            get() {
                val video = if (id.startsWith("BV")) "bvid=$id" else "aid=${id.drop(2)}"
                return (listOf(video, "autoplay=0") + parameters).joinToString("&", prefix = "$BILIBILI_PLAYER?")
            }
    }

    data class Short(val code: String) : BilibiliLink {
        override val pageUrl = "https://b23.tv/$code"
    }
}

private val videoId = Regex("(?i:BV)[A-Za-z0-9]{10}|(?i:av)[0-9]{1,19}")
private val videoPath = Regex("/video/(${videoId.pattern})/?")
private val shortPath = Regex("/([A-Za-z0-9]{1,32})/?")
private val sharedAddress = Regex("https?://[^\\s<>\"，。！？【】《》]+", RegexOption.IGNORE_CASE)
private val videoHosts = setOf("bilibili.com", "www.bilibili.com", "m.bilibili.com")

internal fun bilibiliLink(input: String): BilibiliLink? {
    val value = input.trim()
    val id = normalizedVideoId(value)
    if (id != null) return BilibiliLink.Video(id)
    return sharedAddress.findAll(value).firstNotNullOfOrNull { match ->
        parseBilibiliAddress(match.value.trimEnd('.', ',', ')', ']', '）', '！', '。'))
    }
}

private fun normalizedVideoId(value: String): String? {
    if (!videoId.matches(value)) return null
    val suffix = value.drop(2)
    if (value.startsWith("BV", ignoreCase = true)) return "BV$suffix"
    return suffix.toLongOrNull()?.takeIf { it > 0 }?.let { "av$it" }
}

private fun parseBilibiliAddress(address: String): BilibiliLink? {
    val uri = runCatching { URI(address) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null || uri.port != -1) return null
    val host = uri.host?.lowercase() ?: return null
    val path = uri.rawPath.orEmpty()
    if (host == "b23.tv") return shortPath.matchEntire(path)?.groupValues?.get(1)?.let { BilibiliLink.Short(it) }
    if (host !in videoHosts) return null
    val id = videoPath.matchEntire(path)?.groupValues?.get(1)?.let(::normalizedVideoId) ?: return null
    val query = uri.rawQuery.orEmpty().split('&')
    fun parameter(name: String) = query.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
    return BilibiliLink.Video(id, parameter("p")?.toIntOrNull()?.takeIf { it > 0 },
        parameter("t")?.toLongOrNull()?.takeIf { it >= 0 })
}

internal fun bilibiliSearch(query: String): String = if (query.isBlank()) BILIBILI_HOME else
    "https://search.bilibili.com/all?keyword=${URLEncoder.encode(query.trim(), "UTF-8")}"

internal suspend fun BilibiliLink.resolveVideo(): BilibiliLink.Video? = withContext(Dispatchers.IO) {
    var link = this@resolveVideo
    repeat(4) {
        val current = link
        if (current is BilibiliLink.Video) return@withContext current
        val origin = URI(current.pageUrl)
        val request = origin.toURL().openConnection() as HttpURLConnection
        val location = try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 5_000
            request.readTimeout = 5_000
            if (request.responseCode !in setOf(301, 302, 303, 307, 308)) return@withContext null
            request.getHeaderField("Location") ?: return@withContext null
        } finally {
            request.disconnect()
        }
        link = parseBilibiliAddress(origin.resolve(location).toString()) ?: return@withContext null
    }
    link as? BilibiliLink.Video
}
