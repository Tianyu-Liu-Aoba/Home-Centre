package dev.homecentre

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

internal class TileFullScreenSource {
    var tile: LayoutCoordinates? = null
    var button: LayoutCoordinates? = null

    fun frameIn(wall: LayoutCoordinates?): TileFullScreenFrame? {
        val node = tile?.takeIf { it.isAttached } ?: return null
        if (wall?.isAttached != true) return null
        val bounds = wall.localBoundingBoxOf(node)
        if (bounds.isEmpty) return null
        val buttonCenter = button?.takeIf { it.isAttached }?.let {
            wall.localBoundingBoxOf(it).takeUnless { rect -> rect.isEmpty }?.center
        }
        return TileFullScreenFrame(bounds, buttonCenter)
    }
}

internal data class TileFullScreenFrame(val bounds: Rect, val button: Offset?)

private data class TileMotionShape(val corners: CornerRadius) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(Rect(Offset.Zero, size), corners))
}

@Stable
internal class TileFullScreenMotion(val id: TileId, val source: TileFullScreenSource? = null,
    start: TileFullScreenFrame? = null, restored: Boolean = false) {
    private val animation = Animatable(if (restored) 1f else 0f)
    val progress get() = animation.value
    var start by mutableStateOf(start)
    var panel: LayoutCoordinates? = null

    suspend fun animate(open: Boolean) {
        animation.animateTo(if (open) 1f else 0f, tween(if (open) 360 else 320, easing = FastOutSlowInEasing))
    }

    fun surface() = Modifier.graphicsLayer {
        val fraction = progress
        val source = start?.bounds
        if (source != null && size.width > 0 && size.height > 0 && fraction < 1f) {
            val bounds = lerp(source, Rect(Offset.Zero, size), fraction)
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = bounds.left
            translationY = bounds.top
            scaleX = bounds.width / size.width
            scaleY = bounds.height / size.height
            val radius = focusTileCornerRadius.toPx() * (1f - fraction)
            shape = TileMotionShape(CornerRadius(radius / scaleX, radius / scaleY))
            clip = true
        }
        // Reveal the full-screen layout as its frame begins to leave the tile.
        alpha = (fraction * 4f).coerceAtMost(1f)
    }.onGloballyPositioned { panel = it }

    fun exitButton(coordinates: () -> LayoutCoordinates?) = Modifier.graphicsLayer {
        val fraction = progress
        val from = start
        val point = from?.button
        val space = panel
        val button = coordinates()
        if (point != null && space?.isAttached == true && button?.isAttached == true && fraction < 1f) {
            val size = Size(space.size.width.toFloat(), space.size.height.toFloat())
            val center = space.localPositionOf(button, Offset(button.size.width / 2f, button.size.height / 2f))
            val original = point - from.bounds.topLeft
            val startX = original.x * size.width / from.bounds.width
            val startY = original.y * size.height / from.bounds.height
            translationX = (startX - center.x) * (1f - fraction)
            translationY = (startY - center.y) * (1f - fraction)
        }
    }
}

internal val LocalTileFullScreenMotion = staticCompositionLocalOf<TileFullScreenMotion?> { null }

@Composable internal fun FullScreenExitPlacement(content: @Composable (Modifier) -> Unit) {
    val motion = LocalTileFullScreenMotion.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(Modifier.onGloballyPositioned { coordinates = it }) {
        content(motion?.exitButton { coordinates } ?: Modifier)
    }
}
