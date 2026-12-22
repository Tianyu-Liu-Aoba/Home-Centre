package dev.homecentre

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*

val sky = Color(0xffc5d4ff)
val mint = Color(0xffa5f1d1)
val peach = Color(0xffffb495)
val ink = Color(0xff192136)
val frost = Color(0xffeff3ff)

@Composable fun Glass(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(38.dp)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(
        Color(0xff273859).copy(.83f), Color(0xff141a31).copy(.87f))))
        .border(1.dp, Color.White.copy(.19f), shape)) {
        CompositionLocalProvider(LocalContentColor provides frost) { content() }
    }
}

@Composable fun HomeSurface() {
    val h = hub
    val pages = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val onHome = h.tab == Tab.HOME
    BackHandler(onHome && pages.currentPage == 1 && h.sheet == null) {
        scope.launch { pages.animateScrollToPage(0) }
    }
    val blur by animateDpAsState(when {
        h.sheet != null -> 28.dp
        !onHome || pages.isScrollInProgress -> 20.dp
        pages.currentPage == 1 -> 12.dp
        else -> 0.dp
    }, label = "Wallpaper focus")
    Box(Modifier.fillMaxSize().background(ink)) {
        Wallpaper(Modifier.matchParentSize().blur(blur))
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).padding(top = 24.dp)) {
            Box(Modifier.weight(1f)) {
                if (onHome) {
                    HorizontalPager(pages, Modifier.fillMaxSize(), pageSpacing = 24.dp) { page ->
                        if (page == 0) Widgets() else Launcher()
                    }
                } else ControlPage(h.tab)
            }
            CompositionLocalProvider(LocalContentColor provides frost) {
                Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                        if (onHome) {
                            IconButton({ h.sheet = Sheet.STYLE }) { Icon(icons.Palette, "Appearance") }
                            IconButton({ h.sheet = Sheet.PAIR }) {
                                Icon(icons.QrCode2, "Phone remote", tint = if (h.pairing != null) mint else frost)
                            }
                        } else TextButton({ h.tab = Tab.HOME }, colors = ButtonDefaults.textButtonColors(contentColor = frost)) {
                            Icon(icons.Home, null)
                            Text(" Home")
                        }
                    }
                    if (onHome) Row(verticalAlignment = Alignment.CenterVertically) {
                        listOf("Widgets", "Apps").forEachIndexed { i, label ->
                            val active = pages.currentPage == i
                            val width by animateDpAsState(if (active) 26.dp else 9.dp, label = label)
                            Box(Modifier.size(48.dp).clip(CircleShape).semantics {
                                contentDescription = label
                                selected = active
                            }.clickable { scope.launch { pages.animateScrollToPage(i) } }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(width, 9.dp).background(frost.copy(if (active) 1f else .5f), CircleShape))
                            }
                        }
                    }
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        if (h.timer.end > 0 && !onHome) TextButton({ h.sheet = Sheet.TIMER }) {
                            Text(h.timer.display(h.now), color = frost)
                        }
                        IconButton({ h.sheet = Sheet.PEOPLE }) {
                            Box(Modifier.size(36.dp).background(mint, CircleShape)
                                .semantics { contentDescription = "Profiles" }, contentAlignment = Alignment.Center) {
                                Text(h.member.name.take(1).uppercase(), fontSize = 17.sp, color = ink, fontWeight = FontWeight.Bold)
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

@Composable fun Widgets() {
    val font = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 825.dp * font.coerceAtLeast(1f)
        val height = if (wide) ((maxHeight - 18.dp)/2).coerceAtLeast(294.dp * font) else 312.dp * font.coerceAtLeast(1f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (wide) {
                Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Glass(Modifier.weight(1.07f).fillMaxHeight()) { ClockFace() }
                    Glass(Modifier.weight(1f).fillMaxHeight()) { Almanac() }
                }
                Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Glass(Modifier.weight(1.07f).fillMaxHeight()) { MusicWidget() }
                    Glass(Modifier.weight(1f).fillMaxHeight()) { Suggestions() }
                }
            } else {
                val card = Modifier.fillMaxWidth().height(height)
                Glass(card) { ClockFace() }
                Glass(card) { Almanac() }
                Glass(card) { MusicWidget() }
                Glass(card) { Suggestions() }
            }
        }
    }
}

@Composable private fun ControlPage(tab: Tab) {
    val h = hub
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
        Text(tab.title, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, color = frost)
        when (tab) {
            Tab.DEVICES -> {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val links = @Composable {
                        Tile {
                            Shortcut(icons.Bookmarks, "Saved", { h.tab = Tab.SAVED })
                            Shortcut(icons.AutoAwesome, "Agent", { h.tab = Tab.AGENT })
                            Shortcut(icons.Timer, "Timer", { h.sheet = Sheet.TIMER })
                            Shortcut(icons.QrCode2, "Phone remote", { h.sheet = Sheet.PAIR })
                            Shortcut(icons.Settings, "Settings", { h.tab = Tab.SETTINGS })
                        }
                    }
                    if (maxWidth >= 720.dp) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Box(Modifier.weight(1f)) { Controls() }
                        Box(Modifier.weight(1f)) { links() }
                    } else Column(verticalArrangement = Arrangement.spacedBy(gap)) { Controls(); links() }
                }
                Devices()
            }
            Tab.SAVED -> Saved()
            Tab.AGENT -> Agent()
            Tab.SETTINGS -> Preferences()
            Tab.HOME -> Unit
        }
    }
}

private data class Entry(val info: ResolveInfo, val name: String, val id: ComponentName)

@Composable fun Launcher() {
    val ctx = activity
    val pm = ctx.packageManager
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<Entry>?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(ctx) {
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
            Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().background(frost, CircleShape)
                .height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icons.Search,null,tint = ink)
                BasicTextField(query,{ query = it }, Modifier.weight(1f).padding(horizontal = 12.dp)
                    .semantics { contentDescription = "Search apps" }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink)) { field ->
                    if(query.isEmpty()) Text("Search apps", color = ink.copy(.7f))
                    field()
                }
                if(query.isNotEmpty()) IconButton({ query = "" }) { Icon(icons.Close, "Clear search", tint = ink) }
            }
            Spacer(Modifier.height(24.dp))
            val matches = apps.orEmpty().filter { it.name.contains(query.trim(), true) }
            if (apps == null) CircularProgressIndicator(color = frost)
            else if (matches.isEmpty()) Text("No apps found")
            LazyVerticalGrid(GridCells.Adaptive(112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(matches, key = { it.id.flattenToString() }) { entry ->
                    Column(Modifier.clip(round).clickable { ctx.launch(Intent.makeMainActivity(entry.id)) }.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        val art = remember(entry) { runCatching { entry.info.loadIcon(pm).toBitmap(128,128).asImageBitmap() }.getOrNull() }
                        if (art != null) Image(art,null,Modifier.size(58.dp)) else Icon(icons.Apps,null,Modifier.size(58.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
