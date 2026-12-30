package dev.homecentre

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import org.json.JSONTokener
import java.net.URI

internal val visibleRecipeScript = """
    (() => {
        const root = document.querySelector('[itemtype$="/Recipe"], .recipe-show, .recipe-detail') || document;
        const data = document.querySelectorAll('script[type="application/ld+json"]');
        const selector = 'h1, .ings, .steps, [itemprop=recipeIngredient], [itemprop=ingredients], [itemprop=recipeInstructions]';
        const parts = Array.from(root.querySelectorAll(selector)).filter(el =>
            !el.parentElement.closest('.ings, .steps, [itemprop=recipeInstructions]'));
        const html = [...data, ...parts].map(el => el.outerHTML).join('\n');
        return html.length <= 500000 ? html : '';
    })()
""".trimIndent()

// This view is opened explicitly for a single Xiachufang recipe. The reader
// never receives cookies, credentials or access to a JavaScript bridge.
@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun RecipeVerificationView(link: String, loading: Boolean, cancel: () -> Unit, read: (String) -> Unit) {
    val path = URI(link).path.trimEnd('/')
    var browser by remember { mutableStateOf<WebView?>(null) }
    var error by remember { mutableStateOf("") }
    fun allowed(address: String) = xiachufangRecipe(address) && URI(address).path.trimEnd('/') == path
    Text("Complete Xiachufang’s check here. Once the recipe is visible, tap Read recipe. You can also paste the text under 用料 and 做法.")
    if (WebView.getCurrentWebViewPackage() != null) {
        AndroidView(factory = { ctx ->
            WebView(ctx).apply {
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame && !allowed(request.url.toString())
                }
                browser = this
                loadUrl(link)
            }
        }, modifier = Modifier.fillMaxWidth().height(330.dp), onRelease = {
            browser = null
            it.stopLoading()
            it.destroy()
        })
    } else Text("Android System WebView is unavailable. Paste the recipe text instead.")
    if (error.isNotEmpty()) Text(error,color = colors.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(cancel,enabled = !loading) { Text("Cancel") }
        Button({
            val view = browser ?: return@Button
            val missing = "The recipe isn’t visible yet. Finish the check or paste the text."
            if (allowed(view.url.orEmpty())) {
                // Read only recipe elements after the user has completed the site's check.
                view.evaluateJavascript(visibleRecipeScript) { raw ->
                    val html = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
                    if (browser === view && allowed(view.url.orEmpty()) && !html.isNullOrBlank()) {
                        error = ""
                        read(html)
                    } else error = missing
                }
            } else error = missing
        },enabled = browser != null && !loading) { Text("Read recipe") }
    }
}
