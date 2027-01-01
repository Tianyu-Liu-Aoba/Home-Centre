package dev.homecentre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.webkit.MimeTypeMap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.*
import org.jsoup.Jsoup
import java.io.Closeable
import java.io.File
import java.io.InputStream

internal const val OCR_SIDE = 2000
internal const val RECIPE_TEXT_LIMIT = 24000
internal const val HTML_LIMIT_MB = 12
internal enum class RecipeFile(val label: String) { PDF("PDF"), PHOTOS("photos"), HTML("HTML"), MHT("MHT") }
internal data class RecipeDraft(val text: String, val details: String = "")

private val htmlStart = Regex("""(?is)^\s*(?:<!doctype\s+html|<(?:html|head|body|main|article|section|div|script|h1|h2)\b)""")
internal fun looksLikeRecipeHtml(text: String) = htmlStart.containsMatchIn(text)

private fun fileKind(name: String, mime: String?): RecipeFile? {
    val extension = name.substringAfterLast('.', "").lowercase()
    when (extension) {
        "pdf" -> return RecipeFile.PDF
        "html", "htm", "xhtml" -> return RecipeFile.HTML
        "mht", "mhtml" -> return RecipeFile.MHT
    }
    if (MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.startsWith("image/") == true) {
        return RecipeFile.PHOTOS
    }
    return when (val type = mime?.substringBefore(';')?.trim()?.lowercase()) {
        "application/pdf" -> RecipeFile.PDF
        "text/html", "application/xhtml+xml" -> RecipeFile.HTML
        "multipart/related", "message/rfc822", "application/x-mimearchive", "application/x-mht",
        "application/mht", "application/mhtml", "text/mhtml", "text/x-mht" -> RecipeFile.MHT
        else -> RecipeFile.PHOTOS.takeIf { type?.startsWith("image/") == true }
    }
}

internal suspend fun selectedRecipeKind(context: Context, uris: List<Uri>): RecipeFile = withContext(Dispatchers.IO) {
    if (uris.isEmpty() || uris.any { it.scheme != "content" }) throw ServiceError("Choose files from your device.")
    if (uris.size > RECIPE_PAGES) throw ServiceError("Select up to $RECIPE_PAGES photos for one recipe.")
    val resolver = context.contentResolver
    val kinds = uris.map { uri ->
        ensureActive()
        val name = runCatching {
            resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { row ->
                val column = row.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && row.moveToFirst()) row.getString(column) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        fileKind(name,runCatching { resolver.getType(uri) }.getOrNull())
            ?: throw ServiceError("Choose a PDF, photo, HTML or MHT file.")
    }
    if (kinds.size > 1 && kinds.any { it != RecipeFile.PHOTOS }) {
        throw ServiceError("Choose one PDF, HTML or MHT file, or select photos together.")
    }
    kinds.first()
}

internal suspend fun readRecipeFiles(
    context: Context, kind: RecipeFile, uris: List<Uri>,
    choose: suspend (Int) -> IntRange, report: (String) -> Unit
): RecipeDraft = withContext(Dispatchers.IO) {
    try {
        require(uris.isNotEmpty() && uris.all { it.scheme == "content" })
        when (kind) {
            RecipeFile.PDF -> RecipeDraft(readRecipePdf(context,uris.single(),choose,report))
            RecipeFile.PHOTOS -> RecipeDraft(readRecipePhotos(context,uris,report))
            RecipeFile.MHT -> requireNotNull(context.contentResolver.openInputStream(uris.single())).use { input ->
                readRecipeMht(context,input)
            }
            RecipeFile.HTML -> requireNotNull(context.contentResolver.openInputStream(uris.single())).use { input ->
                withRecipeFile(context,input,"HTML",HTML_LIMIT_MB) { file ->
                    // Detect the saved page's BOM or declared charset. Never execute
                    // scripts, open embedded URLs or keep a copy of the raw page.
                    recipeDraft(RecipePage(Jsoup.parse(file,null,"")))
                }
            }
        }
    } catch (e: ServiceError) {
        throw e
    } catch (_: RecipeVerification) {
        throw ServiceError("This file contains a verification page. Save the page after the recipe is visible.")
    } catch (e: Exception) {
        ensureActive()
        throw ServiceError(when (kind) {
            RecipeFile.PDF -> "Couldn’t read this PDF. Choose an unlocked PDF or paste the recipe text."
            RecipeFile.PHOTOS -> "Couldn’t read the photos. Try a clear JPEG or PNG with the full recipe in view."
            RecipeFile.HTML -> "Couldn’t read this file. Choose a saved HTML page or paste the recipe text."
            RecipeFile.MHT -> "Couldn’t read this web archive. Choose a complete .mht or .mhtml file."
        })
    }
}

internal fun checkFileSize(size: Long, limitMb: Int, kind: String) {
    if (size > limitMb * 1024L * 1024L) throw ServiceError("Choose a $kind file of up to $limitMb MB.")
}

// Enforce the limit even when the document provider cannot report a size.
internal suspend fun <T> withRecipeFile(context: Context, input: InputStream, kind: String, limitMb: Int,
    read: suspend (File) -> T): T {
    val file = File.createTempFile("recipe-", "." + kind.lowercase(), context.cacheDir)
    try {
        file.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                checkFileSize(size,limitMb,kind)
                output.write(buffer,0,count)
            }
        }
        currentCoroutineContext().ensureActive()
        return read(file)
    } finally {
        file.delete()
    }
}

private val ocrLanguages = listOf("chi_sim", "chi_tra", "eng")
private val ocrAssetsLock = Any()
private val hanText = Regex("""\p{IsHan}""")
private val spacesBetweenHan = Regex("""(?<=\p{IsHan})[ \t]+(?=\p{IsHan})""")

private fun recipeOcrData(context: Context): File = synchronized(ocrAssetsLock) {
    val data = File(context.filesDir, "recipe-ocr-best-4.1.0")
    val models = File(data, "tessdata")
    for (language in ocrLanguages) {
        val name = "$language.traineddata"
        val model = File(models, name)
        if (model.isFile) continue
        val output = AtomicFile(model)
        val stream = output.startWrite()
        try {
            context.assets.open("tessdata/$name").use { it.copyTo(stream) }
            output.finishWrite(stream)
        } catch (error: Throwable) {
            output.failWrite(stream)
            throw error
        }
    }
    data
}

internal class RecipeOcr(context: Context) : Closeable {
    private val data by lazy { recipeOcrData(context) }
    private val chinese = lazy {
        val locale = context.resources.configuration.locales[0]
        val traditional = locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")
        engine(if (traditional) "chi_tra" else "chi_sim")
    }
    private val latin = lazy { engine("eng") }

    private fun engine(language: String): TessBaseAPI {
        val engine = TessBaseAPI()
        return try {
            check(engine.init(data.absolutePath, language, TessBaseAPI.OEM_LSTM_ONLY))
            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            engine
        } catch (error: Throwable) {
            engine.recycle()
            throw error
        }
    }

    fun read(bitmap: Bitmap): String {
        val client = chinese.value
        client.setImage(bitmap)
        var sample = bitmap
        try {
            // At camera resolution, large print can be too tall for the recogniser.
            // Use the median line height so ordinary small print keeps its detail.
            val regions = client.textlines
            val heights = try { regions.boxRects.map { it.height() }.sorted() } finally { regions.recycle() }
            val height = heights.getOrNull(heights.size / 2) ?: 0
            if (height > 45) {
                val scale = 35f / height
                sample = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                client.setImage(sample)
            }
            val text = client.getUTF8Text().orEmpty().trim()
            if (hanText.containsMatchIn(text)) return text.replace(spacesBetweenHan, "")
            return with(latin.value) {
                setImage(sample)
                try { getUTF8Text().orEmpty().trim().ifBlank { text } } finally { clear() }
            }
        } finally {
            client.clear()
            if (sample !== bitmap) sample.recycle()
        }
    }

    override fun close() {
        if (chinese.isInitialized()) chinese.value.recycle()
        if (latin.isInitialized()) latin.value.recycle()
    }
}

internal fun StringBuilder.addRecipePage(text: String, page: String) {
    if (text.isBlank()) throw ServiceError("No readable text on $page. Try a clearer image or paste the recipe text.")
    if (isNotEmpty()) append("\n\n")
    if (length + text.length > RECIPE_TEXT_LIMIT)
        throw ServiceError("More than 24,000 characters. Choose just the recipe pages or crop the photos.")
    append(text)
}

internal fun decodeRecipePhoto(source: ImageDecoder.Source): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        // ImageDecoder applies the photo's orientation. Limit resolution before
        // allocating the bitmap, including for high-resolution phone cameras.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (width,height) = info.size.let { it.width to it.height }
        val longest = maxOf(width,height)
        if (longest > OCR_SIDE) decoder.setTargetSize(
            (width.toLong() * OCR_SIDE / longest).toInt().coerceAtLeast(1),
            (height.toLong() * OCR_SIDE / longest).toInt().coerceAtLeast(1))
    }

private suspend fun readRecipePhotos(context: Context, photos: List<Uri>, report: (String) -> Unit): String {
    if (photos.size > RECIPE_PAGES) throw ServiceError("Select up to $RECIPE_PAGES photos for one recipe.")
    val text = StringBuilder()
    RecipeOcr(context).use { ocr ->
        photos.forEachIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            report("Reading photo " + (index + 1) + " of " + photos.size + "…")
            val image = decodeRecipePhoto(ImageDecoder.createSource(context.contentResolver,uri))
            try {
                text.addRecipePage(ocr.read(image),"photo " + (index + 1))
            } finally { image.recycle() }
        }
    }
    return text.toString()
}

internal fun recipeDraft(page: RecipePage): RecipeDraft {
    val recipe = page.read()
    val text = if (recipe == null) page.visibleLines().joinToString("\n") else {
        val chinese = recipe.name.any { it in '\u4e00'..'\u9fff' }
        listOf(recipe.name, if (chinese) "用料" else "Ingredients", recipe.ingredients.joinToString("\n"),
            if (chinese) "做法" else "Method", recipe.steps.joinToString("\n")).joinToString("\n")
    }
    if (text.isBlank()) throw ServiceError("This HTML file has no readable recipe text.")
    if (text.length > RECIPE_TEXT_LIMIT) throw ServiceError("This page has too much text. Paste just the recipe.")
    return RecipeDraft(text,recipe?.details.orEmpty())
}
