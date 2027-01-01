package dev.homecentre

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

import android.content.ComponentName
import android.content.pm.ResolveInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*

// Share one wallpaper recording. Each tile blurs its own crop below the foreground.
private val Backdrop = staticCompositionLocalOf<GraphicsLayer?> { null }
val ink @Composable get() = LocalAccents.current.ink
val frost @Composable get() = LocalAccents.current.frost

@Composable fun Glass(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(38.dp)
    val wallpaper = if (LocalCardActions.current == null && !LocalFullWidget.current) Backdrop.current else null
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clip(shape).onGloballyPositioned { origin = it.positionInRoot() }
        .border(1.dp, frost.copy(.12f), shape)) {
        if (wallpaper != null && Build.VERSION.SDK_INT >= 31) {
            Canvas(Modifier.matchParentSize().blur(26.dp)) {
                translate(-origin.x, -origin.y) { drawLayer(wallpaper) }
            }
        }
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
            lerp(LocalAccents.current.glass,ink,.35f).copy(.82f),
            lerp(LocalAccents.current.shadow,ink,.35f).copy(.89f)))))
        CompositionLocalProvider(LocalContentColor provides frost) { content() }
    }
}

@Composable fun HomeSurface() {
    val h = hub
    val pages = rememberPagerState(initialPage = 1) { 3 }
    LaunchedEffect(h.showDevices) {
        if (h.showDevices) {
            pages.scrollToPage(0)
            h.showDevices = false
        }
    }
    val editor = remember { CardEditor() }
    BackHandler(editor.editing) { editor.cancel() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(pages.targetPage, h.tab) {
        if (pages.targetPage != 2 || h.tab != Tab.HOME) focus.clearFocus()
    }
    val scope = rememberCoroutineScope()
    val onHome = h.tab == Tab.HOME
    val wall = h.focusMode && onHome && pages.currentPage == 1
    BackHandler(onHome && pages.currentPage != 1 && h.sheet == null) {
        scope.launch { pages.animateScrollToPage(1) }
    }
    val blur by animateDpAsState(when {
        !onHome || pages.isScrollInProgress -> 20.dp
        pages.currentPage != 1 -> 12.dp
        else -> 0.dp
    }, label = "Wallpaper focus")
    val defocus by animateDpAsState(if (h.sheet != null || h.pluginDialog) 18.dp else 0.dp, label = "Panel backdrop")
    Box(Modifier.fillMaxSize().blur(defocus).background(ink)) {
        val layer = rememberGraphicsLayer()
        // Opaque wall tiles cover the wallpaper. Leave the narrow gutters
        // in the theme colour and avoid a full-screen blur while panning.
        if (!wall || pages.isScrollInProgress) {
            Wallpaper(Modifier.matchParentSize().drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }.blur(blur))
            if (!onHome || pages.currentPage != 1) Box(Modifier.matchParentSize().background(ink.copy(.34f)))
        }
        // The wall handles the keyboard on the active card. Resizing the whole
        // pager here would recalculate every tile and shrink its text as well.
        val safe = if (wall) WindowInsets.systemBars.union(WindowInsets.displayCutout) else WindowInsets.safeDrawing
        Box(Modifier.fillMaxSize().windowInsetsPadding(safe)) {
            // Keep the pager's stride fixed throughout a swipe. Only the page content
            // reserves space for the margins and bottom navigation.
            val insetPage = Modifier.fillMaxSize().padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 76.dp)
            Box(Modifier.fillMaxSize()) {
                if (onHome) {
                    CompositionLocalProvider(Backdrop provides layer) {
                    HorizontalPager(pages, Modifier.fillMaxSize(),
                        userScrollEnabled = !editor.editing && !(h.focusMode && pages.settledPage == 1)) { page ->
                        when (page) {
                            0 -> Box(insetPage) { SmartPage() }
                            1 -> Box(if (h.focusMode) Modifier.fillMaxSize() else insetPage) {
                                val seed = LocalSeeds.current.getOrNull(h.accent)
                                val palette = remember(seed,h.scheme) { seed?.let { tonal(it,h.scheme,true).material() } }
                                MaterialTheme(colorScheme = palette ?: colors) {
                                    val idle = pages.currentPage == 1 && !pages.isScrollInProgress && !editor.editing
                                    if (idle && !h.focusMode) FaceDashboardSlot()
                                    Widgets(editor) { wallIdle,motion ->
                                        if (idle && wallIdle) FaceDashboardSlot()
                                        if (wall) WallControls(motion) { target -> scope.launch { pages.animateScrollToPage(target) } }
                                    }
                                }
                            }
                            else -> Box(insetPage) { Launcher() }
                        }
                    }
                    }
                } else key(h.tab,h.stockId) { Box(insetPage) { ControlPage(h.tab) } }
            }
            CompositionLocalProvider(LocalContentColor provides frost) {
                if (!wall) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(76.dp).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center) {
                    if (editor.editing && onHome) EditBar(editor)
                    else {
                    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                        if (onHome) {
                            IconButton({ h.sheet = Sheet.STYLE }) { Icon(icons.Palette, "Appearance") }
                            if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 650)
                                IconButton({ h.useFocusMode(true); scope.launch { pages.scrollToPage(1) } }) { Icon(icons.DashboardCustomize, "Focus wall") }
                            IconButton({ h.sheet = Sheet.PAIR }) {
                                Icon(icons.QrCode2, "Phone remote", tint = if (h.pairing != null) mint else frost)
                            }
                        } else TextButton({ h.tab = Tab.HOME }, colors = ButtonDefaults.textButtonColors(contentColor = frost)) {
                            Icon(icons.Home, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Home")
                        }
                    }
                    if (onHome) BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment = Alignment.Center) {
                        val wide = maxWidth >= 700.dp
                        val narrow = maxWidth < 360.dp
                        Row(Modifier.background(ink.copy(.83f),CircleShape).padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            listOf("Smart devices", "Widgets", "Apps").forEachIndexed { i, label ->
                                val active = pages.currentPage == i
                                val fill by animateColorAsState(if (active) sky else Color.Transparent,label = label)
                                val tint = if (active) ink else frost
                                Row(Modifier.clip(CircleShape).background(fill).semantics {
                                    contentDescription = label
                                    selected = active
                                }.clickable { scope.launch { pages.animateScrollToPage(i) } }
                                    .height(48.dp).widthIn(min = if (narrow) 32.dp else 48.dp)
                                    .padding(horizontal = if (wide) 20.dp else 4.dp),
                                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    Icon(listOf(icons.Home,icons.Widgets,icons.Apps)[i],null,tint = tint)
                                    if (wide) Text(listOf("Devices","Widgets","Apps")[i],Modifier.padding(start = 8.dp),
                                        color = tint,style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        if (onHome) FaceCameraStatus()
                        if (h.timer.end > 0 && !onHome) TextButton({ h.sheet = Sheet.TIMER }) {
                            Text(h.timer.display(h.now), color = frost)
                        }
                        IconButton({ h.sheet = Sheet.PEOPLE }) {
                            Box(Modifier.size(36.dp).background(mint, CircleShape)
                                .semantics { contentDescription = "Profiles" }, contentAlignment = Alignment.Center) {
                                Text(h.member.name.take(1).uppercase(), fontSize = 17.sp, color = ink, fontWeight = FontWeight.Bold.adjusted())
                            }
                        }
                        FilledIconButton({ h.tab = if (h.tab == Tab.DEVICES) Tab.HOME else Tab.DEVICES },
                            Modifier.padding(start = 6.dp).size(52.dp,44.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = frost,contentColor = ink)) {
                            if (h.tab == Tab.DEVICES) Icon(icons.Close, "Close controls") else Icon(icons.Tune, "Control centre")
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable internal fun Widgets(editor: CardEditor,
    wallControls: @Composable BoxScope.(Boolean,TileFullScreenMotion?) -> Unit) {
    val h = hub
    val notices = remember(h.member.id, h.adaptive, h.layout, h.focusMode, h.showNotices, h.now / 5000) {
        if ((h.focusMode || h.adaptive || h.layout.live == LiveCard.NOTICES || TileId.NOTICES in h.layout.order) && h.showNotices && h.music.allowed) PlaybackAccess.counts() else emptyMap()
    }
    val layout = editor.draft ?: h.layout
    val options = layout.live?.let { listOf(it) } ?: if (h.adaptive)
        liveCards(h.timer, h.now, h.asking || h.reply.isNotEmpty(), notices.isNotEmpty())
            .filterNot { card -> layout.order.any { it.activity == card } }
        else listOf(LiveCard.SUGGESTIONS)
    var selected by remember(options.first()) { mutableStateOf(options.first()) }
    // Adding a dedicated tile immediately vacates its previous automatic slot.
    val frozen = editor.frozen?.takeUnless { card -> layout.order.any { it.activity == card } }
    val current = layout.live ?: frozen ?: selected.takeIf { it in options } ?: options.first()
    val active = current != LiveCard.SUGGESTIONS
    val apple = Casting.session(true)?.air
    val receiving = apple?.mirroring?.collectAsState()?.value == true ||
        apple?.audioActive?.collectAsState()?.value == true ||
        Casting.session(false)?.player?.nowPlaying?.collectAsState()?.value?.state in listOf("BUFFERING","PLAYING")
    val activePlayer = if (receiving) null else remember(h.now) { h.music.current() }
    val player = remember(activePlayer?.sessionToken) { activePlayer }
    val playing = h.adaptive && (receiving || player?.playing == true)
    val mediaWeight by androidx.compose.animation.core.animateFloatAsState(
        when {
            playing && active -> 1.06f
            playing -> 1.47f
            active -> .88f
            else -> 1.23f
        }, label = "Media width")
    val weather = rememberWeather()
    val content: @Composable (TileId) -> Unit = { tile ->
        when (tile) {
            TileId.CLOCK -> ClockFace()
            TileId.AGENDA -> Almanac(weather)
            TileId.WEATHER -> WeatherTile(weather)
            TileId.MEDIA -> MusicWidget(player,focused = h.focusMode)
            TileId.TIMER -> TimerCard(standalone = true)
            TileId.AGENT -> AgentCard()
            TileId.NOTICES -> NoticesCard(notices)
            TileId.DEVICES -> DeviceTile()
            TileId.SAVED -> SavedTile()
            TileId.RECIPES -> SavedItemsTile(recipesOnly = true)
            TileId.LIVE -> ActivityCards(notices, options, current) { selected = it }
            else -> h.plugins.find(tile.pluginId)?.let { plugin -> key(plugin.id) { PluginTile(plugin) } }
        }
    }
    CompositionLocalProvider(LocalMediaMetadata provides sessionMetadata(player)) {
        if (h.focusMode) FocusWall(layout, notices, current, weather, content,wallControls)
        else CardGrid(editor, layout, current, playing, active, mediaWeight, content)
    }
}

@Composable private fun ControlPage(tab: Tab) {
    val h = hub
    if (tab == Tab.AGENT) {
        Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) { Agent() }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
        PageHeading(if (tab == Tab.STOCK) h.plugins.find(h.stockId)?.name ?: tab.title else tab.title,
            when (tab) {
                Tab.HOME -> icons.Home
                Tab.STOCK -> icons.Inventory2
                Tab.DEVICES -> icons.Tune
                Tab.AGENT -> icons.AutoAwesome
                Tab.MARKET -> icons.Extension
                Tab.SETTINGS -> icons.Settings
                Tab.SAVED -> icons.Bookmarks
            })
        when (tab) {
            Tab.DEVICES -> {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val links = @Composable {
                        Tile {
                            Shortcut(icons.Bookmarks, "Saved", { h.tab = Tab.SAVED })
                            Shortcut(icons.AutoAwesome, "Agent", { h.tab = Tab.AGENT })
                            Shortcut(icons.Timer, "Timer", { h.sheet = Sheet.TIMER })
                            Shortcut(icons.QrCode2, "Phone remote", { h.sheet = Sheet.PAIR })
                            Shortcut(icons.Extension, "Plugin marketplace", { h.tab = Tab.MARKET })
                            h.plugins.installed.filter { it.stock }.forEach { plugin ->
                                Shortcut(icons.Inventory2, plugin.name, { h.openStock(plugin) })
                            }
                            Shortcut(icons.Settings, "Settings", { h.tab = Tab.SETTINGS })
                        }
                    }
                    if (maxWidth >= 720.dp) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Box(Modifier.weight(1f)) { Controls() }
                        Box(Modifier.weight(1f)) { links() }
                    } else Column(verticalArrangement = Arrangement.spacedBy(gap)) { Controls(); links() }
                }
                Tile(click = {
                    h.tab = Tab.HOME
                    h.showDevices = true
                }) { Title("Smart devices", icons.Home) { Icon(icons.ArrowForward, null) } }
            }
            Tab.SAVED -> Saved()
            Tab.AGENT -> Unit
            Tab.SETTINGS -> Preferences()
            Tab.MARKET -> Marketplace()
            Tab.STOCK -> h.plugins.find(h.stockId)?.takeIf { it.stock }?.let { StockPage(h.plugins.stock(it)) }
            Tab.HOME -> Unit
        }
    }
}

private data class Entry(val info: ResolveInfo, val name: String, val id: ComponentName)

@Composable fun Launcher() {
    val ctx = activity
    val pm = ctx.packageManager
    val shades = LocalAccents.current
    val filter = remember(shades) { tonalIconFilter(shades.ink, shades.main) }
    var query by remember { mutableStateOf("") }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var apps by remember { mutableStateOf<List<Entry>?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val job = scope.launch {
            apps = withContext(Dispatchers.IO) {
                val request = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(request, 0).filter { it.activityInfo.exported && it.activityInfo.packageName != ctx.packageName }
                    .map { Entry(it,it.loadLabel(pm).toString(),ComponentName(it.activityInfo.packageName,it.activityInfo.name)) }
                    .distinctBy { it.id }.sortedBy { it.name.lowercase() }
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    Glass(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp),horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().background(sky, CircleShape)
                .height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icons.Search,null,tint = ink)
                BasicTextField(query,{ query = it }, Modifier.weight(1f).padding(horizontal = 12.dp)
                    .semantics { contentDescription = "Search apps" }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink)) { field ->
                    if(query.isEmpty()) Text("Search apps", color = ink.copy(.7f))
                    field()
                }
                if(query.isNotEmpty()) IconButton({ query = ""; focus.clearFocus() }) { Icon(icons.Close, "Clear search", tint = ink) }
            }
            Spacer(Modifier.height(24.dp))
            val term = query.trim()
            val matches = apps.orEmpty().filter { it.name.contains(term, true) }
            val showBilibili = "Bilibili 哔哩哔哩".contains(term, true)
            if (apps == null && !showBilibili) CircularProgressIndicator(color = frost)
            else if (matches.isEmpty() && !showBilibili) Text("No apps found")
            LazyVerticalGrid(GridCells.Adaptive(112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showBilibili) item(key = "home-centre-bilibili") {
                    Column(Modifier.padding(4.dp).clip(round).background(frost.copy(.07f))
                        .clickable { ctx.openBilibili() }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Emblem(icons.LiveTv, 58.dp, mint, ink)
                        Spacer(Modifier.height(8.dp))
                        Text("Bilibili", maxLines = 1)
                    }
                }
                items(matches, key = { it.id.flattenToString() }) { entry ->
                    Column(Modifier.padding(4.dp).clip(round).background(frost.copy(.07f)).clickable { ctx.launch(Intent.makeMainActivity(entry.id)) }.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        val toned = hub.accent >= 0
                        val art = remember(entry, toned) {
                            runCatching {
                                val icon = entry.info.loadIcon(pm)
                                val mask = if (toned && Build.VERSION.SDK_INT >= 33)
                                    (icon as? android.graphics.drawable.AdaptiveIconDrawable)?.monochrome else null
                                (mask ?: icon).toBitmap(128,128).asImageBitmap() to (mask != null)
                            }.getOrNull()
                        }
                        if (art == null) Icon(icons.Apps,null,Modifier.size(58.dp), tint = mint)
                        else if (art.second) Image(art.first,null,Modifier.size(58.dp).background(mint,CircleShape).padding(6.dp),
                            colorFilter = ColorFilter.tint(ink))
                        else Image(art.first,null,Modifier.size(58.dp), colorFilter = if (toned) filter else null)
                        Spacer(Modifier.height(8.dp))
                        Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// Keep luminance detail and transparency in legacy icons without monochrome layers.
private fun tonalIconFilter(low: Color, high: Color): ColorFilter {
    val values = FloatArray(20)
    listOf(low.red to high.red, low.green to high.green, low.blue to high.blue).forEachIndexed { row, (a,b) ->
        values[5*row] = .213f * (b-a)
        values[5*row+1] = .715f * (b-a)
        values[5*row+2] = .072f * (b-a)
        values[5*row+4] = 255f * a
    }
    values[18] = 1f
    return ColorFilter.colorMatrix(ColorMatrix(values))
}
