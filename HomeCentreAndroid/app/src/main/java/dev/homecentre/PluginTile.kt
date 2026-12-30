package dev.homecentre

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.Instant
import java.time.format.DateTimeFormatter

internal val Plugin.icon get() = when {
    stock -> icons.Inventory2
    blocks.any { it is Block.Clock } -> icons.Public
    blocks.any { it is Block.Check } -> icons.Checklist
    blocks.any { it is Block.Counter } && blocks.size == 1 -> icons.AddCircle
    else -> icons.Widgets
}

private val hourMinute = DateTimeFormatter.ofPattern("HH:mm")

@Composable internal fun PluginTile(plugin: Plugin, preview: Boolean = false) {
    val nav = cardActions
    if (plugin.stock) return StockTile(plugin, preview)
    val h = hub
    val ctx = activity
    val library = h.plugins
    val full = LocalFullWidget.current && !preview
    val sample = remember(plugin) { mutableStateMapOf<Block, Int>() }
    fun read(block: Block) = if (preview) sample[block] ?: 0 else library.value(plugin, block)
    fun write(block: Block, n: Int) {
        if (preview) sample[block] = n else library.set(plugin,block,n)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Emblem(plugin.icon, 36.dp, mint, ink)
            Text(plugin.name, Modifier.weight(1f), fontFamily = headingFamily, fontSize = 22.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!preview) IconButton({ nav.open(Tab.MARKET) }) {
                Icon(icons.Extension, "Manage plugins", tint = sky)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (full) 20.dp else 6.dp, Alignment.CenterVertically)) {
            plugin.blocks.forEach { block ->
                when (block) {
                    Block.Stock -> Unit
                    is Block.Label -> Text(block.text, color = frost)
                    is Block.Clock -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(block.label, Modifier.weight(1f))
                        Text(Instant.ofEpochMilli(h.now).atZone(block.zone).format(hourMinute),
                            fontFamily = numberFont, fontSize = if (full) 48.sp else 27.sp, color = mint)
                    }
                    is Block.Check -> {
                        val checked = read(block) == 1
                        Row(Modifier.fillMaxWidth().widgetSurface { write(block, if (checked) 0 else 1) },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, { write(block,if (it) 1 else 0) },
                                colors = CheckboxDefaults.colors(checkedColor = mint, checkmarkColor = ink, uncheckedColor = sky))
                            Text(block.label, color = if (checked) sky else frost)
                        }
                    }
                    is Block.Counter -> {
                        val value = read(block)
                        Text(block.label, color = sky, fontSize = if (full) 24.sp else 16.sp)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ write(block,value-1) }, enabled = value > 0) {
                                Icon(icons.Remove, "Decrease ${block.label}", tint = frost.copy(if (value == 0) .35f else 1f))
                            }
                            Text("$value / ${block.max}", Modifier.weight(1f), fontFamily = numberFont, fontSize = if (full) 56.sp else 28.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                            FilledIconButton({ write(block,value+1) }, enabled = value < block.max,
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = mint, contentColor = ink)) {
                                Icon(icons.Add,"Increase ${block.label}")
                            }
                            IconButton({ write(block,0) }) { Icon(icons.RestartAlt,"Reset ${block.label}", tint = sky) }
                        }
                        LinearProgressIndicator({ value.toFloat()/block.max }, Modifier.fillMaxWidth(),
                            color = mint, trackColor = mint.copy(.16f))
                    }
                    is Block.Action -> {
                        Row(Modifier.fillMaxWidth().background(mint.copy(.12f), CircleShape)
                            .then(if (preview) Modifier else Modifier.widgetSurface {
                                when (block.target) {
                                    "timer" -> nav.open(Sheet.TIMER)
                                    "music" -> nav.open(Sheet.MUSIC)
                                    "calendar" -> nav.open(Sheet.CALENDARS)
                                    "agent" -> nav.open(Tab.AGENT)
                                    "saved" -> nav.open(Tab.SAVED)
                                    "devices" -> nav.open(Tab.DEVICES)
                                    else -> if (block.host != null) ctx.open(block.target)
                                }
                            }).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(block.label, color = mint)
                                if (block.host != null) Text(block.host, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(if (block.host == null) icons.ArrowForward else icons.OpenInNew, null, tint = mint)
                        }
                    }
                }
            }
        }
    }
}
