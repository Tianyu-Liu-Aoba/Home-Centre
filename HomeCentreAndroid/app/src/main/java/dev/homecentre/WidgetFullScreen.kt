package dev.homecentre

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val LocalFullWidget = staticCompositionLocalOf { false }

@Composable internal fun WidgetFullScreen(id: TileId, weather: WeatherState,
    content: @Composable (TileId) -> Unit, close: () -> Unit) {
    val h = hub
    val nav = LocalCardActions.current
    val enter = remember(id) { Animatable(0f) }
    LaunchedEffect(id) { enter.animateTo(1f,spring(.84f,440f)) }
    BackHandler(h.sheet == null && !h.pluginDialog,onBack = close)
    val background = Brush.linearGradient(listOf(lerp(ink,mint,.17f),ink,lerp(ink,mint,.09f)))
    CompositionLocalProvider(LocalFullWidget provides true, LocalContentColor provides frost) {
        Box(Modifier.fillMaxSize().testTag("fullscreen-${id.name}").background(background)) {
            if (nav?.current?.sheet == Sheet.COOK) {
                CardBody(nav,close) {}
                return@Box
            }
            if (id == TileId.MEDIA && nav == null) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = enter.value.coerceIn(0f,1f)
                    scaleX = .95f + .05f*enter.value
                    scaleY = scaleX
                }) { content(id) }
                IconButton(close, Modifier.padding(16.dp).background(Color.Black.copy(.24f),CircleShape)) {
                    Icon(icons.FullscreenExit,"Exit full screen",tint = Color.White)
                }
                return@Box
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp,vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconButton(close,Modifier.background(frost.copy(.1f),CircleShape)) {
                        Icon(icons.FullscreenExit,"Exit full screen",tint = frost)
                    }
                    Text(nav?.current?.title ?: h.tileTitle(id),fontFamily = headingFamily,fontSize = 20.sp,color = sky,
                        maxLines = 1,overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    alpha = enter.value.coerceIn(0f,1f)
                    scaleX = .94f+.06f*enter.value
                    scaleY = scaleX
                },contentAlignment = Alignment.Center) {
                    if (nav != null) CardBody(nav,close) {}
                    else when (id) {
                        TileId.AGENDA -> FullAlmanac(weather)
                        TileId.DEVICES -> SmartPage(showHeading = false)
                        TileId.SAVED -> FullPanel { Saved() }
                        TileId.AGENT -> FullPanel { Agent() }
                        else -> {
                            val plugin = h.plugins.find(id.pluginId)
                            if (plugin?.stock == true) FullPanel { StockPage(h.plugins.stock(plugin)) }
                            else if (plugin != null || id == TileId.NOTICES) {
                                Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) { content(id) }
                            } else content(id)
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun FullPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 1000.dp).fillMaxSize().verticalScroll(rememberScrollState())
        .padding(vertical = gap),verticalArrangement = Arrangement.spacedBy(gap),content = content)
}

@Composable private fun FullAlmanac(weather: WeatherState) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = gap)) {
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize(),horizontalArrangement = Arrangement.spacedBy(gap)) {
                AgendaWidget(Modifier.weight(1.25f).fillMaxHeight().background(frost.copy(.06f),round).padding(24.dp))
                Box(Modifier.weight(1f).fillMaxHeight().background(frost.copy(.06f),round).padding(24.dp)) {
                    WeatherDetails(weather)
                }
            }
        } else Almanac(weather)
    }
}

@Composable internal fun FullTimer() {
    val h = hub
    val timer = h.timer
    val now = h.now
    val running = timer.running(now)
    val idle = timer.end == 0L && timer.left == timer.duration
    val done = !running && timer.end > 0
    val accent = if (timer.remaining(now) <= 60000L) peach else mint
    Column(Modifier.fillMaxSize().padding(16.dp),horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment = Alignment.Center) {
            val diameter = minOf(maxHeight,maxWidth)
            CircularProgressIndicator({ timer.remaining(now).toFloat()/timer.duration.coerceAtLeast(1) },
                Modifier.size(diameter),color = accent,strokeWidth = diameter*.025f,trackColor = frost.copy(.1f))
            Column(Modifier.size(diameter*.8f),horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text(when { done -> "Time’s up"; running -> "Remaining"; idle -> "Ready"; else -> "Paused" },
                    color = accent,style = MaterialTheme.typography.titleLarge)
                BasicText(timer.display(now),Modifier.fillMaxWidth().testTag("fullscreen-countdown"),
                    style = TextStyle(color = frost,fontFamily = numberFont,textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium.adjusted()),maxLines = 1,
                    autoSize = TextAutoSize.StepBased(16.sp,220.sp,2.sp))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ h.schedule(timer.toggle(System.currentTimeMillis())) },Modifier.heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent,contentColor = ink)) {
                Icon(if (running) icons.Pause else icons.PlayArrow,null)
                Spacer(Modifier.width(8.dp))
                Text(when { running -> "Pause"; idle -> "Start"; done -> "Repeat"; else -> "Resume" },fontSize = 18.sp)
            }
            if (!idle) FilledTonalButton({ h.schedule(Countdown(timer.duration)) },Modifier.heightIn(min = 56.dp)) {
                Text(if (done) "Dismiss" else "Reset")
            }
            TextButton({ h.sheet = Sheet.TIMER },Modifier.heightIn(min = 56.dp)) { Text("Set time",color = frost) }
        }
    }
}
