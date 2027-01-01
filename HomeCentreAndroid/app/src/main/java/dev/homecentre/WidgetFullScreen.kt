package dev.homecentre

import androidx.activity.compose.BackHandler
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
    content: @Composable (TileId) -> Unit, body: WallCardBody?, close: () -> Unit) {
    val h = hub
    val nav = LocalCardActions.current
    BackHandler(h.sheet == null && !h.pluginDialog,onBack = close)
    val background = Brush.linearGradient(listOf(lerp(ink,mint,.17f),ink,lerp(ink,mint,.09f)))
    CompositionLocalProvider(LocalFullWidget provides true, LocalContentColor provides frost) {
        Box(Modifier.fillMaxSize().testTag("fullscreen-${id.name}").background(background)) {
            if (nav?.current?.sheet == Sheet.COOK) {
                body?.Content(close)
                return@Box
            }
            if (id == TileId.MEDIA && nav == null) {
                Box(Modifier.fillMaxSize()) { content(id) }
                Box(Modifier.padding(16.dp)) {
                    FullScreenExitPlacement { move ->
                        IconButton(close,move.background(Color.Black.copy(.24f),CircleShape)) {
                            Icon(icons.FullscreenExit,"Exit full screen",tint = Color.White)
                        }
                    }
                }
                return@Box
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp,vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    FullScreenExitPlacement { move ->
                        IconButton(close,move.background(frost.copy(.1f),CircleShape)) {
                            Icon(icons.FullscreenExit,"Exit full screen",tint = frost)
                        }
                    }
                    if (id != TileId.CLOCK || !h.analogue) {
                        Text(nav?.current?.title ?: h.tileTitle(id),fontFamily = headingFamily,fontSize = 20.sp,color = sky,
                            maxLines = 1,overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment = Alignment.Center) {
                    if (body != null) body.Content(close)
                    else when (id) {
                        TileId.AGENDA -> FullAlmanac(weather)
                        TileId.DEVICES -> SmartPage(showHeading = false)
                        TileId.SAVED -> FullPanel { Saved() }
                        TileId.AGENT -> Agent()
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
    val nav = cardActions
    if (h.timers.entries.isNotEmpty()) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            TimerList(Modifier.widthIn(max = 760.dp).fillMaxSize(), full = true)
        }
        return
    }
    val timer = Countdown(h.timers.duration)
    Column(Modifier.fillMaxSize().padding(16.dp),horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment = Alignment.Center) {
            val diameter = minOf(maxHeight,maxWidth)
            CircularProgressIndicator({ 1f },
                Modifier.size(diameter),color = mint,strokeWidth = diameter*.025f,trackColor = frost.copy(.1f))
            Column(Modifier.size(diameter*.8f),horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text("Ready", color = mint, style = MaterialTheme.typography.titleLarge)
                BasicText(timer.display(0),Modifier.fillMaxWidth().testTag("fullscreen-countdown"),
                    style = TextStyle(color = frost,fontFamily = numberFont,textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium.adjusted()),maxLines = 1,
                    autoSize = TextAutoSize.StepBased(16.sp,220.sp,2.sp))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ h.startTimer(timer.duration) },Modifier.heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = mint,contentColor = ink)) {
                Icon(icons.PlayArrow,null)
                Spacer(Modifier.width(8.dp))
                Text("Start",fontSize = 18.sp)
            }
            TextButton({ nav.open(Sheet.TIMER) },Modifier.heightIn(min = 56.dp)) { Text("Set time",color = frost) }
        }
    }
}
