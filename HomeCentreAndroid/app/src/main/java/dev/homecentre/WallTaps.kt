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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

// Only provided inside a live wall card. Ordinary buttons keep their immediate
// click behaviour. Large tappable surfaces share the wall's tap recogniser.
internal val LocalExpandWidget = compositionLocalOf<(() -> Unit)?> { null }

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
