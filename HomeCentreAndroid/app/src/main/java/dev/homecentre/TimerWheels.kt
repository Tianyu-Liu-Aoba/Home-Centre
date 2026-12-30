package dev.homecentre

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

private fun LazyListState.selection(count: Int): Int {
    val height = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: Int.MAX_VALUE
    return (firstVisibleItemIndex + if (firstVisibleItemScrollOffset > height / 2) 1 else 0) % count
}

@Composable private fun RowScope.Wheel(label: String, count: Int, state: LazyListState) {
    val value by remember(state) { derivedStateOf { state.selection(count) } }
    val scope = rememberCoroutineScope()
    val compact = cardActions.inline && !LocalFullWidget.current
    val height = (if (compact) 40.dp else 64.dp) * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        LazyColumn(Modifier.height(height * 3).fillMaxWidth()
            .semantics { contentDescription = label; stateDescription = value.toString() },
            state = state, flingBehavior = rememberSnapFlingBehavior(state)) {
            items(count * 10000) { i ->
                val item = (i + count - 1) % count
                Box(Modifier.fillMaxWidth().height(height).clickable {
                    scope.launch { state.animateScrollToItem((i - 1).coerceAtLeast(0)) }
                }, contentAlignment = Alignment.Center) {
                    Text(item.toString().padStart(2, '0'), fontFamily = numberFont, maxLines = 1,
                        fontSize = if (compact) { if (item == value) 30.sp else 22.sp } else if (item == value) 40.sp else 32.sp,
                        modifier = Modifier.alpha(if (item == value) 1f else .26f))
                }
            }
        }
    }
}

@Composable fun TimerWheels(timer: Countdown, now: Long) {
    val h = hub
    val running = timer.running(now)
    val paused = timer.end == 0L && timer.left != timer.duration
    if (running || paused) {
        Text(timer.display(now), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            fontSize = 52.sp, fontFamily = numberFont)
        LinearProgressIndicator({ timer.remaining(now).toFloat() / timer.duration.coerceAtLeast(1L) }, Modifier.fillMaxWidth())
        Row {
            Button({ h.schedule(timer.toggle(System.currentTimeMillis())) }) { Text(if (running) "Pause" else "Resume") }
            TextButton({ h.schedule(Countdown(timer.duration)) }) { Text("Reset") }
        }
        return
    }
    if (timer.end != 0L) Text("Time’s up", color = colors.primary)
    val initial = timer.duration / 1000
    val hours = rememberLazyListState(24*5000 + (initial/3600).toInt()%24)
    val minutes = rememberLazyListState(60*5000 + (initial/60).toInt()%60)
    val seconds = rememberLazyListState(60*5000 + initial.toInt()%60)
    val scope = rememberCoroutineScope()
    val total by remember(hours,minutes,seconds) { derivedStateOf {
        3600L * hours.selection(24) + 60 * minutes.selection(60) + seconds.selection(60)
    } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Wheel("Hours", 24, hours)
        Text(":", Modifier.padding(top = 18.dp), fontSize = 32.sp)
        Wheel("Minutes", 60, minutes)
        Text(":", Modifier.padding(top = 18.dp), fontSize = 32.sp)
        Wheel("Seconds", 60, seconds)
    }
    fun set(value: Long) {
        scope.launch {
            hours.scrollToItem(24*5000 + (value/3600).toInt()%24)
            minutes.scrollToItem(60*5000 + (value/60).toInt()%60)
            seconds.scrollToItem(60*5000 + value.toInt()%60)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 5, 10, 15, 30, 60).forEach { m ->
            FilterChip(total == 60L*m, { set(60L*m) }, { Text("${m}m") })
        }
    }
    Row {
        Button({ h.schedule(Countdown(total*1000).toggle(System.currentTimeMillis())) },
            enabled = total > 0 && !hours.isScrollInProgress && !minutes.isScrollInProgress && !seconds.isScrollInProgress) {
            Text("Start")
        }
        TextButton({ set(initial); h.schedule(Countdown(timer.duration)) }) { Text("Reset") }
    }
}
