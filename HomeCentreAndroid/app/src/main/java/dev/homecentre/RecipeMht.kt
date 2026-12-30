package dev.homecentre

import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.james.mime4j.stream.EntityState.*
import org.apache.james.mime4j.stream.MimeConfig
import org.apache.james.mime4j.stream.MimeTokenStream
import org.apache.james.mime4j.stream.RawField
import org.apache.james.mime4j.stream.RawFieldParser
import org.jsoup.Jsoup
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.charset.Charset

private const val ARCHIVE_LIMIT_MB = 200

private data class Multipart(val selected: Boolean, val start: String?) {
    fun accepts(id: String?) = selected && (start == null || start == id)
}

private fun String.contentId() = trim().removeSurrounding("<",">").takeIf { it.isNotBlank() }

// Stream past resources without decoding them. Stop at the main document,
// respecting a multipart/related "start" ID even if an iframe is listed first.
internal suspend fun readRecipeMht(context: Context, input: InputStream): RecipeDraft {
    val job = currentCoroutineContext()
    val source = object : FilterInputStream(input) {
        private var total = 0L
        private fun count(n: Int) {
            job.ensureActive()
            if (n > 0) total += n
            checkFileSize(total,ARCHIVE_LIMIT_MB,"MHT")
        }
        override fun read() = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int) = super.read(b,off,len).also { count(it) }
    }
    val stream = MimeTokenStream(MimeConfig.custom().setMaxHeaderLen(128 * 1024)
        .setMaxLineLen(64 * 1024).setMaxHeaderCount(256).build())
    stream.parse(source)
    val parents = mutableListOf<Multipart>()
    var contentId: String? = null
    var start: String? = null
    var charset: String? = null
    fun selected() = parents.lastOrNull()?.accepts(contentId) ?: true
    while (true) {
        job.ensureActive()
        when (stream.next()) {
            T_START_HEADER -> {
                contentId = null
                start = null
                charset = null
            }
            T_FIELD -> {
                val field = stream.field
                when (field.name.lowercase()) {
                    "content-id" -> contentId = field.body.contentId()
                    "content-type" -> {
                        val body = RawFieldParser.DEFAULT.parseRawBody(RawField(field.name,field.body))
                        for (param in body.params) when (param.name.lowercase()) {
                            "start" -> start = param.value?.contentId()
                            "charset" -> charset = param.value?.trim()?.takeIf {
                                runCatching { Charset.isSupported(it) }.getOrDefault(false)
                            }
                        }
                    }
                }
            }
            T_START_MULTIPART -> {
                if (parents.size >= 12) throw ServiceError("This web archive has too many nested sections.")
                parents.add(Multipart(selected(),start))
            }
            T_END_MULTIPART -> parents.removeAt(parents.lastIndex)
            T_BODY -> {
                if (!selected() || stream.bodyDescriptor.mimeType.lowercase() !in
                    listOf("text/html","application/xhtml+xml")) continue
                // Only the decoded HTML is staged. Jsoup detects a BOM or meta
                // charset when the archive did not specify a character set.
                return withRecipeFile(context,stream.decodedInputStream,"HTML",HTML_LIMIT_MB) { file ->
                    recipeDraft(RecipePage(Jsoup.parse(file,charset,"")))
                }
            }
            T_END_OF_STREAM -> throw ServiceError("No HTML page found. Choose a saved .mht or .mhtml recipe.")
            else -> Unit
        }
    }
}
