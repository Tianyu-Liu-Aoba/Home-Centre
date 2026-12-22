@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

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

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

val icons = Icons.Rounded
val colors @Composable get() = MaterialTheme.colorScheme
val gap = 16.dp
val round = RoundedCornerShape(32.dp)
@Composable fun Dashboard() {
    val h = hub
    val ctx = activity
    val dark = isSystemInDarkTheme()
    val palette = if (h.dynamic && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else if (dark) darkColorScheme(
        background = Color(0xff17151e), surface = Color(0xff17151e),
        primary = Color(0xffcdbaff), primaryContainer = Color(0xff503987),
        secondaryContainer = Color(0xff473754), tertiaryContainer = Color(0xff633e31)
    ) else lightColorScheme(
        primary = Color(0xff5c3eaa), onPrimary = Color.White,
        background = Color(0xfff6f3fb), surface = Color(0xfff6f3fb),
        onSurface = Color(0xff231e31), surfaceContainerLow = Color.White,
        primaryContainer = Color(0xffe6dbff), onPrimaryContainer = Color(0xff382368),
        secondaryContainer = Color(0xffcfede4), onSecondaryContainer = Color(0xff133c34),
        tertiaryContainer = Color(0xffffdfcb), onTertiaryContainer = Color(0xff542c1c)
    )
    val view = LocalView.current
    LifecycleResumeEffect(ctx) {
        WindowCompat.getInsetsController(ctx.window, view).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onPauseOrDispose { }
    }
    SideEffect {
        view.keepScreenOn = h.awake
        if (ctx.window.attributes.screenBrightness != h.brightness) {
            ctx.window.attributes = ctx.window.attributes.apply { screenBrightness = h.brightness }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { h.tick(); delay(1000) }
        }
    }
    LifecycleResumeEffect(h.member) {
        h.sync()
        onPauseOrDispose { }
    }
    BackHandler(h.tab != Tab.HOME && h.sheet == null) { h.tab = Tab.HOME }
    MaterialExpressiveTheme(colorScheme = palette, motionScheme = MotionScheme.expressive()) {
        key(h.member.id) { HomeSurface() }
        Sheets()
    }
}

@Composable fun Tile(modifier: Modifier = Modifier, color: Color = colors.surfaceContainerLow,
                     click: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth().clip(round).then(if (click == null) Modifier else Modifier.clickable(onClick = click)),
        color = color, contentColor = contentColorFor(color), shape = round) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable fun Title(label: String, icon: ImageVector, end: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null)
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        end()
    }
}

@Composable fun Shortcut(icon: ImageVector, name: String, click: () -> Unit, detail: String? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = click).heightIn(min = 48.dp)
        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Icon(icons.ChevronRight, null)
    }
}

@Composable fun Controls(modifier: Modifier = Modifier) {
    val h = hub
    val ctx = activity
    val system = remember { runCatching { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(.5f) }
    Tile(modifier) {
        Title("Quick controls", icons.Tune)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Triple(icons.Wifi, "Wi-Fi", Settings.ACTION_WIFI_SETTINGS),
                Triple(icons.Bluetooth, "Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS)).forEach { (icon, label, action) ->
                FilledTonalButton({ ctx.launch(Intent(action)) }, Modifier.weight(1f).height(52.dp),
                    contentPadding = PaddingValues(2.dp), shape = RoundedCornerShape(18.dp)) {
                    Icon(icon, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(label, maxLines = 1)
                }
            }
        }
        Level(icons.VolumeUp, "Media volume", h.volume) { h.music.volume(it); h.volume = it }
        Level(icons.LightMode, "App brightness", if (h.brightness < 0) system else h.brightness) {
            h.brightness = it.coerceAtLeast(.04f)
        }
        Toggle("Keep screen on", h.awake) {
            h.awake = it
            h.storage.setting(h.member, "awake", it)
        }
    }
}
@Composable fun Level(icon: ImageVector, name: String, level: Float, change: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, name)
        Slider(level, change, Modifier.weight(1f))
        Text("${(level * 100).toInt()}%", modifier = Modifier.width(42.dp), style = MaterialTheme.typography.labelLarge)
    }
}
