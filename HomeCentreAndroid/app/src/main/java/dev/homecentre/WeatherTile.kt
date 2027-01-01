package dev.homecentre

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal fun weatherIcon(code: Int): ImageVector = when (code) {
    0 -> icons.WbSunny
    1, 2 -> icons.WbCloudy
    45, 48 -> icons.Air
    in 51..67, in 80..82 -> icons.WaterDrop
    in 71..77, 85, 86 -> icons.AcUnit
    95, 96, 99 -> icons.Thunderstorm
    else -> icons.CloudQueue
}

@Composable internal fun WeatherTile(weather: WeatherState) {
    val nav = cardActions
    val ctx = activity
    val full = LocalFullWidget.current
    val (city, data, failed, retry) = weather
    val changeCity = { nav.open(Sheet.WEATHER) }
    val palette = LocalAccents.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val compact = maxWidth < 320.dp || maxHeight < 216.dp
        val padding = if (compact) 10.dp else 24.dp
        val heroSize = minOf(maxWidth * .28f, maxHeight * .39f, 150.dp)
        Column(Modifier.widthIn(max = 880.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 14.dp, Alignment.CenterVertically),
            horizontalAlignment = if (city == null) Alignment.CenterHorizontally else Alignment.Start) {
            if (city == null) {
                Emblem(icons.CloudQueue, heroSize, palette.main, palette.ink)
                FilledTonalButton(changeCity,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.main, contentColor = palette.ink)) {
                    Text("Choose city")
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(city.label, Modifier.weight(1f), color = palette.secondary, fontFamily = headingFamily,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(changeCity) { Icon(icons.EditLocation, "Change city", tint = palette.secondary) }
                }
                if (data == null) {
                    if (failed) Text("Weather unavailable", color = palette.frost)
                    else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = palette.main, strokeWidth = 2.dp)
                            Text("Updating…", color = palette.frost)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            val largest = with(LocalDensity.current) { (heroSize * .86f).toSp().value.coerceAtLeast(16f).sp }
                            BasicText("${data.degrees}°C", Modifier.fillMaxWidth(), style = TextStyle(
                                color = palette.main, fontFamily = numberFont, fontWeight = FontWeight.Medium.adjusted(),
                                letterSpacing = (-.045f).em), maxLines = 1,
                                autoSize = TextAutoSize.StepBased(12.sp, largest, 1.sp))
                            Text(conditions(data.code), color = palette.frost, style = MaterialTheme.typography.titleSmall)
                        }
                        Emblem(weatherIcon(data.code), heroSize, palette.main, palette.ink)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeatherMetric("High ${data.high}°", palette.highlight)
                        WeatherMetric("Low ${data.low}°", palette.secondary)
                        if (full || !compact) WeatherMetric("Wind ${data.wind} km/h", palette.main)
                    }
                    if (full) Text("Updated ${data.time} local time", color = palette.secondary,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (failed) TextButton(retry) {
                    Text(if (data == null) "Retry" else "Update failed · Retry", color = palette.highlight)
                }
            }
            if (full) Text("Weather by Open-Meteo", Modifier.clickable { ctx.open("https://open-meteo.com/") },
                color = palette.secondary, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable private fun WeatherMetric(label: String, tone: Color) {
    Text(label, Modifier.background(tone.copy(alpha = .15f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        color = tone, style = MaterialTheme.typography.labelMedium)
}
