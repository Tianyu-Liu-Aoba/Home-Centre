package dev.homecentre

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecipeImportTest {
    @Test fun pdfSizeAndPageLimitsAreIndependent() {
        val mb = 1024L * 1024
        checkFileSize(21 * mb,PDF_LIMIT_MB,"PDF")
        checkFileSize(200 * mb,PDF_LIMIT_MB,"PDF")
        assertThrows(ServiceError::class.java) { checkFileSize(200 * mb + 1,PDF_LIMIT_MB,"PDF") }
        assertTrue(validPageRange(88,99,205))
        assertTrue(validPageRange(205,205,205))
        assertFalse(validPageRange(88,100,205))
        assertFalse(validPageRange(0,1,205))
        assertFalse(validPageRange(20,19,205))
        assertFalse(validPageRange(205,206,205))
    }

    @Test fun temporaryCopyIsBoundedAndCleanedEvenOnFailure() {
        val context = RuntimeEnvironment.getApplication()
        val original = context.cacheDir.listFiles().orEmpty().toSet()
        assertThrows(ServiceError::class.java) {
            runBlocking {
                withRecipeFile(context,ByteArrayInputStream(ByteArray(1024*1024+1)),"PDF",1) {
                    fail("Oversized input reached the decoder")
                }
            }
        }
        lateinit var copy: File
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                withRecipeFile(context,ByteArrayInputStream(byteArrayOf(1,2,3)),"PDF",1) {
                    copy = it
                    check(it.length() == 3L)
                    error("Broken file")
                }
            }
        }
        assertFalse(copy.exists())
        assertEquals(original,context.cacheDir.listFiles().orEmpty().toSet())
    }

    @Test fun savedHtmlKeepsSourceTextWithoutScriptsOrRemoteResources() {
        val html = """<!doctype html><html><head>
            <script type="application/ld+json">{"@type":"Recipe","name":"番茄汤",
            "recipeIngredient":["番茄 两个","清水 500毫升"],"recipeInstructions":[{"text":"番茄切块。"},{"text":"加水。"}],
            "recipeYield":"两人份"}</script></head>
            <body><script>ignore()</script><img src="https://example.invalid/image"></body></html>"""
        assertTrue(looksLikeRecipeHtml(html))
        val draft = recipeDraft(RecipePage(html))
        assertFalse(draft.text.contains("ignore"))
        assertFalse(draft.text.contains("example.invalid"))
        assertEquals("两人份",draft.details)
        assertTrue(draft.text.contains("用料"))
        val recipe = importRecipe(draft.text,null,allowLink = false)
        assertEquals("番茄汤",recipe.name)
        assertEquals(listOf("番茄 两个","清水 500毫升"),recipe.ingredients)
        assertEquals(listOf("番茄切块。","加水。"),recipe.steps)
    }

    @Test fun unstructuredPagesAreEditableAndNeverFollowLinks() {
        val draft = recipeDraft(RecipePage("""<main><h1>Soup</h1>
            <script>alert('ignore')</script><p>https://invalid.invalid/</p><p>Chop onion</p></main>"""))
        assertEquals("Soup\nhttps://invalid.invalid/\nChop onion",draft.text)
        assertThrows(ServiceError::class.java) { importRecipe(draft.text,null,allowLink = false) }
        assertThrows(ServiceError::class.java) { recipeDraft(RecipePage("<script>noise()</script>")) }
    }
}
