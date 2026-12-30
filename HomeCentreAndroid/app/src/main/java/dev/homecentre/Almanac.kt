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

import android.net.Uri
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

data class Place(val label: String, val latitude: Double, val longitude: Double) {
    fun encode() = JSONObject().put("label",label).put("lat",latitude).put("lon",longitude).toString()
    companion object {
        fun decode(value: String) = runCatching {
            val data = JSONObject(value)
            Place(data.getString("label"),data.getDouble("lat"),data.getDouble("lon"))
        }.getOrNull()
    }
}

internal data class Forecast(val degrees: Int, val code: Int, val high: Int, val low: Int, val wind: Int, val time: String)
private fun fetch(address: String): JSONObject {
    val conn = URL(address).openConnection() as javax.net.ssl.HttpsURLConnection
    try {
        conn.connectTimeout = 6000
        conn.readTimeout = 9000
        conn.instanceFollowRedirects = false
        return conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } finally { conn.disconnect() }
}
private fun forecast(city: Place): Forecast {
    val data = fetch("https://api.open-meteo.com/v1/forecast?latitude=${city.latitude}&longitude=${city.longitude}" +
        "&current=temperature_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1")
    val current = data.getJSONObject("current")
    val daily = data.getJSONObject("daily")
    return Forecast(current.getDouble("temperature_2m").roundToInt(), current.getInt("weather_code"),
        daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
        daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
        current.getDouble("wind_speed_10m").roundToInt(), current.getString("time").substringAfter("T"))
}
fun conditions(code: Int) = when(code) {
    0 -> "Clear"
    1,2 -> "Partly cloudy"
    3 -> "Overcast"
    45,48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67, in 80..82 -> "Rain"
    in 71..77,85,86 -> "Snow"
    95,96,99 -> "Thunderstorms"
    else -> "Current conditions"
}

@Composable fun CityPicker() {
    val nav = cardActions
    val h = hub
    var text by remember { mutableStateOf("") }
    var places by remember { mutableStateOf(emptyList<Place>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun search() {
        if (busy || text.trim().length < 2) return
        val term = Uri.encode(text.trim())
        busy = true
        places = emptyList()
        message = ""
        scope.launch {
            try {
                places = withContext(Dispatchers.IO) {
                    val list = fetch("https://geocoding-api.open-meteo.com/v1/search?name=$term&count=5&language=en").optJSONArray("results")
                    List(list?.length() ?: 0) { i ->
                        val row = list!!.getJSONObject(i)
                        Place(listOf("name","admin1","country").map { row.optString(it) }.filter { it.isNotBlank() }
                            .distinct().joinToString(", "),row.getDouble("latitude"),row.getDouble("longitude"))
                    }
                }
                if (places.isEmpty()) message = "No matching cities. Try a longer name."
            } catch (e: Exception) {
                ensureActive()
                message = "City search unavailable. Check your connection."
            } finally { busy = false }
        }
    }
    fun save(value: String) {
        h.city = value
        h.storage.value(h.member,"city",value)
        nav.back()
    }
    Text("Open-Meteo receives your search and the selected city's coordinates. No GPS access is used.")
    OutlinedTextField(text,{ text = it.take(80) },Modifier.fillMaxWidth(),singleLine = true, enabled = !busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
        label = { Text("City or postcode") })
    Button({ search() },enabled = !busy && text.trim().length >= 2) { Text(if(busy) "Searching…" else "Search") }
    if(message.isNotBlank()) Text(message)
    places.forEach { place -> TextButton({ save(place.encode()) }) { Text(place.label) } }
    if (h.city.isNotEmpty()) TextButton({ save("") }) { Text("Remove weather location") }
}

internal data class WeatherState(val city: Place?, val data: Forecast?, val failed: Boolean, val retry: () -> Unit)

@Composable internal fun rememberWeather(): WeatherState {
    val h = hub
    val city = remember(h.city) { Place.decode(h.city) }
    var weather by remember(city) { mutableStateOf<Forecast?>(null) }
    var failed by remember(city) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(city,retry,lifecycle) {
        if (city == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                failed = false
                try { weather = withContext(Dispatchers.IO) { forecast(city) } }
                catch (_: Exception) { ensureActive(); failed = true }
                delay(if (failed) 120000L else 1800000L)
            }
        }
    }
    return WeatherState(city, weather, failed) { retry++ }
}

@Composable internal fun WeatherDetails(weather: WeatherState, back: (() -> Unit)? = null) {
    val nav = cardActions
    val h = hub
    val ctx = activity
    val (city,data,failed,retry) = weather
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(city?.label ?: "Local weather",Modifier.weight(1f),fontFamily = headingFamily,fontSize = 21.sp, fontWeight = FontWeight.Bold.adjusted(),
                maxLines = 2,overflow = TextOverflow.Ellipsis)
            if(city != null) IconButton({ nav.open(Sheet.WEATHER) }) { Icon(icons.EditLocation,"Change city") }
            if (back != null) IconButton(back) { Icon(icons.ExpandLess,"Show calendar") }
        }
        if (city == null) {
            Text("Choose a city for local temperature, wind and today’s high and low.", color = sky)
            FilledTonalButton({ nav.open(Sheet.WEATHER) }) { Text("Choose city") }
        } else {
            if (data != null) {
                Text("${data.degrees}°C", fontSize = 44.sp, fontWeight = FontWeight.Medium.adjusted())
                Text("${conditions(data.code)}  ·  Wind ${data.wind} km/h")
                Text("High ${data.high}°  ·  Low ${data.low}°  ·  ${data.time} local",color = sky)
            } else if (!failed) CircularProgressIndicator(color = mint)
            if (failed) TextButton(retry) { Text("Update failed · Retry",color = peach) }
        }
        Text("Weather by Open-Meteo",Modifier.clickable { ctx.open("https://open-meteo.com/") },color = sky, fontSize = 13.sp)
    }
}

@Composable internal fun Almanac(weather: WeatherState) {
    val h = hub
    val page = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val (city,data,failed) = weather
    Row(Modifier.fillMaxSize().padding(start = 24.dp,end = 8.dp,top = 20.dp,bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // The focus wall owns swipes. Weather and calendar still have tap targets.
        VerticalPager(page,Modifier.weight(1f).fillMaxHeight(), pageSpacing = 28.dp,
            userScrollEnabled = !h.focusMode || LocalFullWidget.current) { i ->
            if (i == 0) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AgendaWidget(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(frost.copy(.1f))
                        .clickable { scope.launch { page.animateScrollToPage(1) } }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(icons.CloudQueue,null,tint = mint)
                        Text(when { city == null -> "Local weather"
                            data == null -> if (failed) "Weather unavailable" else "Updating…"
                            else -> "${data.degrees}°C  ·  ${conditions(data.code)}" + if (failed) "  ·  Cached" else ""
                        }, Modifier.weight(1f),maxLines = 1,overflow = TextOverflow.Ellipsis)
                        Icon(icons.ExpandMore, "Show weather")
                    }
                }
            } else WeatherDetails(weather) { scope.launch { page.animateScrollToPage(0) } }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            repeat(2) { i ->
                Box(Modifier.width(30.dp).height(40.dp).clickable { scope.launch { page.animateScrollToPage(i) } },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(6.dp,if(page.currentPage==i) 19.dp else 6.dp).background(sky.copy(if(page.currentPage==i) 1f else .42f), CircleShape))
                }
            }
        }
    }
}
