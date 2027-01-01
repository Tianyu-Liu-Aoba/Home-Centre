package dev.homecentre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RecipePdfTest {
    @Test fun readsTextAcrossPages() = checkRecipe(false)
    @Test fun readsScannedRecipe() = checkRecipe(true)

    private fun checkRecipe(scan: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("test-recipe", ".pdf", context.cacheDir)
        try {
            val document = PdfDocument()
            try {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f }
                val pages = listOf(listOf("Tomato Soup", "Ingredients", "6 tomatoes"), listOf("Method", "Chop the tomatoes."))
                pages.forEachIndexed { i, lines ->
                    val page = document.startPage(PdfDocument.PageInfo.Builder(600, 780, i + 1).create())
                    val image = if (scan) Bitmap.createBitmap(600, 780, Bitmap.Config.ARGB_8888) else null
                    val canvas = image?.let { Canvas(it) } ?: page.canvas
                    canvas.drawColor(Color.WHITE)
                    lines.forEachIndexed { j, line -> canvas.drawText(line, 40f, 80f + j * 50, paint) }
                    if (image != null) page.canvas.drawBitmap(image, 0f, 0f, null)
                    document.finishPage(page)
                }
                file.outputStream().use { document.writeTo(it) }
            } finally { document.close() }
            val source = runBlocking { extractRecipePdf(context,file) }
            val recipe = importRecipe(source, null, allowLink = false)
            assertEquals(source, "Tomato Soup", recipe.name)
            assertEquals(source, listOf("6 tomatoes"), recipe.ingredients)
            assertEquals(source, listOf("Chop the tomatoes."), recipe.steps)
        } finally { file.delete() }
    }
}
