package dev.homecentre

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.OutputStream
import java.util.UUID

@SdkSuppress(minSdkVersion = 29)
class RecipeFileTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun withDocuments(test: (add: (String, String, (OutputStream) -> Unit) -> Uri) -> Unit) {
        val resolver = context.contentResolver
        val uris = mutableListOf<Uri>()
        try {
            test { type,extension,write ->
                val collection = if (type.startsWith("image/")) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val uri = requireNotNull(resolver.insert(collection,ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME,"recipe-test-" + UUID.randomUUID() + extension)
                    put(MediaStore.MediaColumns.MIME_TYPE,type)
                    put(MediaStore.MediaColumns.IS_PENDING,1)
                }))
                uris.add(uri)
                requireNotNull(resolver.openOutputStream(uri)).use(write)
                uri
            }
        } finally {
            uris.forEach { resolver.delete(it,null,null) }
        }
    }

    @Test fun largeCookbookReadsOnlyTheRequestedPages() = withDocuments { add ->
        val uri = add("application/pdf",".pdf") { output ->
            val document = android.graphics.pdf.PdfDocument()
            try {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f }
                for (i in 1..16) {
                    val page = document.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(600,780,i).create())
                    val lines = when (i) {
                        13 -> listOf("Herb Soup","Ingredients","1 onion")
                        14 -> listOf("Method","Chop the onion.")
                        else -> listOf("Unrelated page")
                    }
                    lines.forEachIndexed { n,line -> page.canvas.drawText(line,40f,80f + n * 50,paint) }
                    document.finishPage(page)
                }
                val raw = java.io.ByteArrayOutputStream().apply { document.writeTo(this) }.toByteArray()
                // Pad before startxref, leaving every object offset and the trailer pointer intact.
                val split = String(raw,Charsets.ISO_8859_1).lastIndexOf("startxref")
                require(split > 0)
                output.write(raw,0,split)
                val blank = ByteArray(65536) { 32 }
                repeat(336) { output.write(blank) }
                output.write(raw,split,raw.size-split)
            } finally { document.close() }
        }
        val pages = mutableListOf<String>()
        val draft = runBlocking {
            val files = listOf(uri)
            val kind = selectedRecipeKind(context,files)
            assertEquals(RecipeFile.PDF,kind)
            readRecipeFiles(context,kind,files,{ assertEquals(16,it); 13..14 },pages::add)
        }
        assertEquals(2,pages.size)
        assertFalse(draft.text.contains("Unrelated"))
        assertEquals("Herb Soup",importRecipe(draft.text,null,false).name)
    }

    @Test fun readsMhtFromADocumentProviderWithGenericType() = withDocuments { add ->
        val archive = """MIME-Version: 1.0
            Content-Type: multipart/related;
             boundary="test-boundary"; type="text/html"

            --test-boundary
            Content-Type: text/html; charset=UTF-8
            Content-Transfer-Encoding: quoted-printable

            <h1>Peach &amp; oat crumble</h1><h2>Ingredients</h2><ul><li>=C2=BD cup oats</li></ul>
            <h2>Method</h2><ol><li>Mix the oa=
            ts.</li></ol>
            --test-boundary
            Content-Type: image/png
            Content-Transfer-Encoding: base64

            unused
            --test-boundary--
        """.trimEnd().replace("\n            ","\n").replace("\n","\r\n")
        val uri = add("application/octet-stream",".mht") { it.write(archive.toByteArray()) }
        val draft = runBlocking {
            val files = listOf(uri)
            val kind = selectedRecipeKind(context,files)
            assertEquals(RecipeFile.MHT,kind)
            readRecipeFiles(context,kind,files,{ error("PDF") },{})
        }
        val recipe = importRecipe(draft.text,null,allowLink = false)
        assertEquals("Peach & oat crumble",recipe.name)
        assertEquals(listOf("½ cup oats"),recipe.ingredients)
        assertEquals(listOf("Mix the oats."),recipe.steps)
    }

    @Test fun importsSavedHtmlWithItsDeclaredEncoding() = withDocuments { add ->
        val html = """<html><head><meta charset="GB18030"></head><body>
            <main><h1>黄瓜片</h1><h2>用料</h2><ul><li>黄瓜 1根</li></ul>
            <h2>做法</h2><ol><li>黄瓜切片。</li></ol></main></body></html>"""
        val uri = add("text/html",".html") { it.write(html.toByteArray(charset("GB18030"))) }
        val draft = runBlocking {
            val files = listOf(uri)
            val kind = selectedRecipeKind(context,files)
            assertEquals(RecipeFile.HTML,kind)
            readRecipeFiles(context,kind,files,{ error("PDF") },{})
        }
        val recipe = importRecipe(draft.text,null,false)
        assertEquals("黄瓜片",recipe.name)
        assertEquals(listOf("黄瓜 1根"),recipe.ingredients)
        assertEquals(listOf("黄瓜切片。"),recipe.steps)
    }

    @Test fun photoPagesStayInOrderAndKeepChineseAndEnglishText() = withDocuments { add ->
        fun photo(vararg lines: String) = add("image/png",".png") { output ->
            val image = Bitmap.createBitmap(2600,1250, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 82f }
                lines.forEachIndexed { i,line -> canvas.drawText(line,100f,160f+i*150f,paint) }
                check(image.compress(Bitmap.CompressFormat.PNG,100,output))
            } finally { image.recycle() }
        }
        val photos = listOf(photo("番茄汤","用料","番茄 2个"), photo("做法","番茄切块。","Add water."))
        val draft = runBlocking {
            val kind = selectedRecipeKind(context,photos)
            assertEquals(RecipeFile.PHOTOS,kind)
            readRecipeFiles(context,kind,photos,{ error("PDF") },{})
        }
        assertTrue(draft.text,draft.text.contains("番茄汤"))
        assertTrue(draft.text,draft.text.contains("Add water"))
        assertTrue(draft.text,draft.text.indexOf("用料") in 0 until draft.text.indexOf("做法"))
        assertTrue(importRecipe(draft.text,null,false).ingredients.first().contains("番茄"))
    }

    @Test fun mixedDocumentsAndUnsupportedFilesAreRejected() = withDocuments { add ->
        val image = add("image/png",".png") { }
        val pdf = add("application/pdf",".pdf") { }
        val text = add("text/plain",".txt") { }
        assertThrows(ServiceError::class.java) { runBlocking { selectedRecipeKind(context,listOf(image,pdf)) } }
        assertThrows(ServiceError::class.java) { runBlocking { selectedRecipeKind(context,listOf(text)) } }
    }
}
