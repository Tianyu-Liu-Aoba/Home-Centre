package dev.homecentre

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONTokener
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class RecipeBrowserTest {
    @Test fun readsArchiveSavedByAndroidWebView() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = java.io.File.createTempFile("recipe-browser-", ".mhtml",context.cacheDir)
        val saved = CompletableFuture<String?>()
        lateinit var browser: WebView
        val fixture = """<!doctype html><html><head><meta charset="utf-8"></head><body>
            <article><h1>番茄汤</h1><h2>用料</h2><ul><li>番茄 两个</li></ul>
            <h2>做法</h2><ol><li>番茄切块。</li></ol></article>
            <script>throw new Error("ignore scripts")</script></body></html>"""
        instrumentation.runOnMainSync {
            browser = WebView(context).apply {
                settings.blockNetworkLoads = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.saveWebArchive(file.absolutePath,false) { saved.complete(it) }
                    }
                }
                loadDataWithBaseURL("https://example.invalid/recipe",fixture,"text/html","UTF-8",null)
            }
        }
        try {
            assertNotNull(saved.get(25,TimeUnit.SECONDS))
            val draft = runBlocking { file.inputStream().use { readRecipeMht(context,it) } }
            val recipe = importRecipe(draft.text,null,allowLink = false)
            assertEquals("番茄汤",recipe.name)
            assertEquals(listOf("番茄 两个"),recipe.ingredients)
            assertEquals(listOf("番茄切块。"),recipe.steps)
        } finally {
            instrumentation.runOnMainSync { browser.destroy() }
            file.delete()
        }
    }

    @Test fun readOnlyRecipeSectionsFromRenderedChinesePage() {
        val fixture = """<html><body>
            <div class="recipe-show"><h1>南瓜汤</h1>
            <div class="ings"><table><tr itemprop="ingredients"><td>南瓜</td><td>半个</td></tr></table></div>
            <div class="steps"><ol><li itemprop="recipeInstructions"><p class="text">南瓜去皮。</p></li></ol></div>
            <div class="comment">ignore comments</div></div></body></html>"""
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val result = CompletableFuture<String>()
        lateinit var browser: WebView
        instrumentation.runOnMainSync {
            browser = WebView(instrumentation.targetContext).apply {
                settings.blockNetworkLoads = true
                settings.javaScriptEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(visibleRecipeScript) { result.complete(it) }
                    }
                }
                loadDataWithBaseURL(null,fixture,"text/html","UTF-8",null)
            }
        }
        try {
            val source = JSONTokener(result.get(25,TimeUnit.SECONDS)).nextValue() as String
            assertFalse(source.contains("ignore comments"))
            val recipe = checkedRecipe("",source,null)
            assertEquals("南瓜汤",recipe.name)
            assertEquals(listOf("南瓜 半个"),recipe.ingredients)
            assertEquals(listOf("南瓜去皮。"),recipe.steps)
        } finally { instrumentation.runOnMainSync { browser.destroy() } }
    }
}
