package dev.homecentre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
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

// The bundled recognizer reads Chinese and Latin text, including mixed units.
internal class RecipeOcr : Closeable {
    private val client = lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }
    fun read(bitmap: Bitmap) = Tasks.await(client.value.process(InputImage.fromBitmap(bitmap,0))).text.trim()
    override fun close() { if (client.isInitialized()) client.value.close() }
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
    RecipeOcr().use { ocr ->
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
