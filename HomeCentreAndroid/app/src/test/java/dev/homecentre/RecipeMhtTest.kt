package dev.homecentre

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecipeMhtTest {
    private fun draft(archive: String) = runBlocking {
        archive.trimIndent().replace("\n","\r\n").byteInputStream().use {
            readRecipeMht(RuntimeEnvironment.getApplication(),it)
        }
    }

    @Test fun declaredRootWinsOverAnEarlierHtmlFrameAndUsesItsCharset() {
        val page = """<article><h1>南瓜汤</h1><h2>用料</h2><ul><li>南瓜 半个</li></ul>
            <h2>做法</h2><ol><li>南瓜去皮。</li></ol></article>"""
        val data = Base64.getEncoder().encodeToString(page.toByteArray(charset("GB18030")))
        val result = draft("""
            MIME-Version: 1.0
            Content-Type: multipart/related;
             type="text/html"; boundary="boundary-one";
             start="<root@example>"

            --boundary-one
            Content-Type: text/html; charset=UTF-8
            Content-ID: <frame@example>

            <html><h1>Skip this frame</h1></html>
            --boundary-one
            Content-Type: text/html; charset="GB18030"
            Content-ID: <root@example>
            Content-Transfer-Encoding: base64

            $data
            --boundary-one--
        """)
        val recipe = importRecipe(result.text,null,allowLink = false)
        assertEquals("南瓜汤",recipe.name)
        assertEquals(listOf("南瓜 半个"),recipe.ingredients)
        assertEquals(listOf("南瓜去皮。"),recipe.steps)
    }

    @Test fun nestedAlternativeUsesOnlyTheHtmlAndKeepsTheOriginalDetails() {
        val result = draft("""
            Content-Type: multipart/related; boundary=parts

            --parts
            Content-Type: multipart/alternative; boundary=versions

            --versions
            Content-Type: text/plain

            Unrelated fallback
            --versions
            Content-Type: text/html
            Content-Transfer-Encoding: 8bit

            <script type="application/ld+json">{"@type":"Recipe","name":"Stew",
            "recipeYield":"Serves 3","recipeIngredient":["1 carrot"],"recipeInstructions":["Slice it."]}</script>
            <img src="https://example.invalid/carrot">
            --versions--
            --parts--
        """)
        assertEquals("Serves 3",result.details)
        assertEquals("Stew\nIngredients\n1 carrot\nMethod\nSlice it.",result.text)
    }

    @Test fun rejectsArchivesWithoutAnHtmlDocumentAndUnrelatedFiles() {
        val archive = """
            MIME-Version: 1.0
            Content-Type: multipart/related; boundary=empty

            --empty
            Content-Type: image/png
            Content-Transfer-Encoding: base64

            YWJj
            --empty--
        """
        assertThrows(ServiceError::class.java) { draft(archive) }
        assertThrows(ServiceError::class.java) { draft("not an archive") }
    }

    @Test fun missingExplicitRootCannotSilentlyImportTheWrongPage() {
        assertThrows(ServiceError::class.java) {
            draft("""
                MIME-Version: 1.0
                Content-Type: multipart/related; boundary=parts; start="<missing>"

                --parts
                Content-Type: text/html
                Content-ID: <frame>

                <h1>Only a frame</h1>
                --parts--
            """)
        }
    }
}
