package dev.homecentre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.*
import java.io.File

internal const val PDF_LIMIT_MB = 200
internal const val RECIPE_PAGES = 12

// Keep the descriptor open while the user picks a range. Cancelling the import
// releases it and any temporary copy, including while waiting for a selection.
internal suspend fun readRecipePdf(context: Context, uri: Uri, choose: suspend (Int) -> IntRange,
    report: (String) -> Unit): String {
    val descriptor = requireNotNull(context.contentResolver.openFileDescriptor(uri,"r"))
    return descriptor.use { fd ->
        val size = fd.statSize
        checkFileSize(size,PDF_LIMIT_MB,"PDF")
        if (size >= 0L) {
            // A regular file is already seekable, even for a large cookbook.
            extractPages(context,fd,choose,report)
        } else {
            // Cloud document providers can return a pipe. PdfRenderer needs random access.
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
                withRecipeFile(context,input,"PDF",PDF_LIMIT_MB) { file ->
                    extractRecipePdf(context,file,choose,report)
                }
            }
        }
    }
}

internal suspend fun extractRecipePdf(context: Context, file: File, choose: suspend (Int) -> IntRange = {
    throw ServiceError("Select up to $RECIPE_PAGES pages for one recipe.")
}, report: (String) -> Unit = {}): String {
    checkFileSize(file.length(),PDF_LIMIT_MB,"PDF")
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
        extractPages(context,it,choose,report)
    }
}

internal fun validPageRange(first: Int, last: Int, total: Int) =
    first in 1..total && last in first..total && last - first < RECIPE_PAGES

private suspend fun extractPages(context: Context, fd: ParcelFileDescriptor, choose: suspend (Int) -> IntRange,
    report: (String) -> Unit): String = PdfRenderer(fd).use { pdf ->
    val total = pdf.pageCount
    if (total == 0) throw ServiceError("This PDF has no pages.")
    val pages = if (total <= RECIPE_PAGES) 1..total else choose(total)
    if (!validPageRange(pages.first,pages.last,total))
        throw ServiceError("Select up to $RECIPE_PAGES consecutive pages from this PDF.")
    val text = StringBuilder()
    RecipeOcr(context).use { ocr ->
        for (number in pages) {
            currentCoroutineContext().ensureActive()
            report("Reading page $number of $total…")
            val lines = pdf.openPage(number - 1).use { it.readText(ocr) }
            text.addRecipePage(lines,"page $number")
        }
    }
    text.toString()
}

private fun PdfRenderer.Page.readText(ocr: RecipeOcr): String {
    if (Build.VERSION.SDK_INT >= 35) {
        val embedded = textContents.joinToString("\n") { it.text }.trim()
        if (embedded.isNotBlank()) return embedded
    }
    val scale = OCR_SIDE.toDouble() / maxOf(width, height)
    val image = Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1),
        (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        image.eraseColor(Color.WHITE)
        render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return ocr.read(image)
    } finally {
        image.recycle()
    }
}
