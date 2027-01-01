package dev.homecentre

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

// Only provided inside a live wall card. Ordinary buttons keep their immediate
// click behaviour. Large tappable surfaces share the wall's tap recogniser.
internal val LocalExpandWidget = compositionLocalOf<(() -> Unit)?> { null }

@Composable internal fun Modifier.wallSpreadToExpand(expand: () -> Unit): Modifier {
    val open by rememberUpdatedState(expand)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false,pass = PointerEventPass.Initial)
            var startSpan = 0f
            var multiTouch = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) multiTouch = true
                if (multiTouch) event.changes.forEach { it.consume() }
                if (pressed.size == 2) {
                    val span = (pressed[0].position - pressed[1].position).getDistance()
                    if (startSpan <= 0f) startSpan = span
                    if (span > startSpan * 1.24f && span - startSpan > viewConfiguration.touchSlop * 2f) {
                        open()
                        break
                    }
                } else if (multiTouch) break
                if (pressed.isEmpty()) break
            }
        }
    }
}

@Composable internal fun Modifier.widgetSurface(label: String? = null, action: () -> Unit): Modifier {
    val expand = LocalExpandWidget.current ?: return clickable(onClickLabel = label,onClick = action)
    return semantics(mergeDescendants = true) { onClick(label) { action(); true } }
        .wallTaps(action,action,expand)
}

// Wait for the next down on this card before committing a single or double
// tap. A pan, a held finger or a child consuming the gesture cancels the series.
@Composable internal fun Modifier.wallTaps(single: () -> Unit = {}, double: () -> Unit = {}, triple: () -> Unit): Modifier {
    val one by rememberUpdatedState(single)
    val two by rememberUpdatedState(double)
    val three by rememberUpdatedState(triple)
    return pointerInput(Unit) {
        awaitEachGesture {
            var down = awaitFirstDown()
            var count = 0
            while (true) {
                down.consume()
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                up.consume()
                if (up.uptimeMillis-down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
                if (++count == 3) {
                    three()
                    return@awaitEachGesture
                }
                val next = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
                if (next == null) {
                    if (count == 1) one() else two()
                    return@awaitEachGesture
                }
                down = next
            }
        }
    }
}
