package dev.homecentre

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import java.io.IOException

private const val VIDEO_LINK = "videoLink"

// The embed can collapse to zero height when opened directly in Android WebView.
private val sizePlayerToViewport = """
    (() => {
        function resize() {
            if (!document.body || window.innerHeight <= 0) return;
            const height = window.innerHeight + 'px';
            document.documentElement.style.height = height;
            document.body.style.height = height;
        }
        resize();
        window.addEventListener('resize', resize);
    })()
""".trimIndent()

internal fun MainActivity.openBilibili(link: BilibiliLink? = null) {
    launch(Intent(this, BilibiliActivity::class.java).putExtra(VIDEO_LINK, link?.pageUrl))
}

class BilibiliActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Household(this)
        val member = store.active()
        val fonts = store.typeSettings(member)
        val followSystem = store.setting(member, "systemTheme")
        val initial = intent.getStringExtra(VIDEO_LINK).orEmpty()
        setContent {
            val dark = !followSystem || isSystemInDarkTheme()
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
            }
            TypeScope(fonts) {
                CentreTheme(if (dark) darkColorScheme() else lightColorScheme(), fonts.typography, dark) {
                    var watch by rememberSaveable { mutableStateOf(initial) }
                    val link = remember(watch) { bilibiliLink(watch) }
                    val screens = rememberSaveableStateHolder()
                    Surface(Modifier.fillMaxSize()) {
                        if (link == null) screens.SaveableStateProvider("search") {
                            BilibiliHome(::finish, ::openPage) { watch = it.pageUrl }
                        }
                        else BilibiliWatch(link, back = { if (initial.isEmpty()) watch = "" else finish() }, open = ::openPage)
                    }
                }
            }
        }
    }

    private fun openPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open Bilibili on this tablet.", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable private fun BilibiliHome(back: () -> Unit, open: (String) -> Unit, watch: (BilibiliLink) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val link = remember(input) { bilibiliLink(input) }
    val play = {
        if (link == null) invalid = true
        else {
            focus.clearFocus()
            watch(link)
        }
    }
    val search = {
        focus.clearFocus()
        open(bilibiliSearch(input))
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
        .padding(horizontal = 20.dp, vertical = 12.dp)) {
        BilibiliHeader(back)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(input, { input = it.take(4000); invalid = false }, Modifier.fillMaxWidth(),
                    label = { Text("Video link, BV code or search") }, singleLine = true, isError = invalid,
                    supportingText = if (invalid) ({ Text("Paste a Bilibili video link or enter a BV or AV code.") }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (link == null) search() else play() }))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(play, enabled = input.isNotBlank()) { Text("Watch video") }
                    FilledTonalButton(search) { Text(if (input.isBlank()) "Browse Bilibili" else "Search on Bilibili") }
                }
            }
        }
    }
}

@Composable private fun BilibiliHeader(back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text("Bilibili", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        actions()
    }
}

@Composable private fun BilibiliWatch(link: BilibiliLink, back: () -> Unit, open: (String) -> Unit) {
    var video by remember(link) { mutableStateOf(link as? BilibiliLink.Video) }
    var resolving by remember(link) { mutableStateOf(link is BilibiliLink.Short) }
    var embedded by rememberSaveable(link.pageUrl) { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf<FullScreenVideo?>(null) }
    fun closeFullScreen() {
        val active = fullscreen ?: return
        fullscreen = null
        active.callback.onCustomViewHidden()
    }
    BackHandler { if (fullscreen == null) back() else closeFullScreen() }
    LaunchedEffect(link) {
        if (link is BilibiliLink.Short) {
            video = try {
                link.resolveVideo()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            resolving = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BilibiliHeader(back) {
                if (video != null) {
                    TextButton({ embedded = !embedded }) { Text(if (embedded) "Video page" else "Embedded player") }
                } else if (!resolving) {
                    TextButton({ open(link.pageUrl) }) { Text("Open in Bilibili") }
                }
            }
            val target = video
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.Black),
                contentAlignment = Alignment.Center) {
                when {
                    target != null -> key(target, embedded) {
                        BilibiliPlayer(target, embedded, showFullScreen = { fullscreen = it }, hideFullScreen = ::closeFullScreen)
                    }
                    resolving -> CircularProgressIndicator(Modifier.size(32.dp))
                    else -> PlayerMessage("This share link couldn’t be resolved to a video.")
                }
            }
        }
        fullscreen?.let { active ->
            AndroidView(factory = { active.view }, Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

private data class FullScreenVideo(val view: View, val callback: WebChromeClient.CustomViewCallback)

@Composable private fun PlayerMessage(message: String) {
    Text(message, Modifier.padding(20.dp), color = Color.White)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable private fun BilibiliPlayer(video: BilibiliLink.Video, embedded: Boolean,
    showFullScreen: (FullScreenVideo) -> Unit, hideFullScreen: () -> Unit) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    LifecycleResumeEffect(browser) {
        val view = browser
        view?.onResume()
        onPauseOrDispose {
            if (view != null && view === browser) {
                view.onPause()
                view.evaluateJavascript("document.querySelectorAll('video').forEach(video => video.pause())", null)
            }
        }
    }
    if (failed || WebView.getCurrentWebViewPackage() == null) {
        PlayerMessage(if (embedded) "The embedded player is unavailable. Try Video page."
            else "The video page is unavailable. Try Embedded player.")
        return
    }
    AndroidView(factory = { context ->
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            keepScreenOn = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    if (embedded) return request.url.toString().substringBefore('?') != BILIBILI_PLAYER
                    return request.url.scheme != "https" || bilibiliLink(request.url.toString()) !is BilibiliLink.Video
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (embedded && url.substringBefore('?') == BILIBILI_PLAYER && !failed) {
                        view.evaluateJavascript(sizePlayerToViewport, null)
                    }
                    loading = false
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) failed = true
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (request.isForMainFrame) failed = true
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    browser = null
                    failed = true
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    showFullScreen(FullScreenVideo(view, callback))
                }

                override fun onHideCustomView() = hideFullScreen()
            }
            browser = this
            loadUrl(if (embedded) video.playerUrl else video.pageUrl)
        }
    }, modifier = Modifier.fillMaxSize(), onRelease = {
        hideFullScreen()
        browser = null
        it.stopLoading()
        it.destroy()
    })
    if (loading) CircularProgressIndicator(Modifier.size(32.dp))
}
