package dev.homecentre

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private enum class TileCorner(val x: Float, val y: Float, val alignment: Alignment, val label: String) {
    TOP_LEFT(-1f,-1f,AbsoluteAlignment.TopLeft,"top left"),
    TOP_RIGHT(1f,-1f,AbsoluteAlignment.TopRight,"top right"),
    BOTTOM_LEFT(-1f,1f,AbsoluteAlignment.BottomLeft,"bottom left"),
    BOTTOM_RIGHT(1f,1f,AbsoluteAlignment.BottomRight,"bottom right");

    fun point(rect: Rect) = Offset(if (x > 0) rect.right else rect.left,if (y > 0) rect.bottom else rect.top)
    val direction get() = Offset(x,y)
}

internal class WallResizeTargets {
    val tiles = mutableMapOf<TileId,LayoutCoordinates>()
    var grabbed: TileId? = null
        private set

    @Composable fun Modifier.resizeTarget(tile: TileId): Modifier {
        DisposableEffect(tile) { onDispose { tiles.remove(tile) } }
        return onGloballyPositioned { tiles[tile] = it }
    }

    private data class Handle(val tile: TileId, val direction: Offset, val side: Float,
        val inside: Boolean, val distance: Float)

    private fun handleAt(point: Offset, reach: Float, edge: Float, margin: Float): Handle? {
        var closest: Handle? = null
        for ((tile,node) in tiles) {
            if (!node.isAttached) continue
            val rect = node.boundsInRoot()
            if (rect.width <= 0f || rect.height <= 0f) continue
            for (corner in TileCorner.entries) {
                val offset = point - corner.point(rect)
                val x = -offset.x * corner.x
                val y = -offset.y * corner.y
                if (x !in -margin..reach || y !in -margin..reach || (x > edge && y > edge)) continue
                val handle = Handle(tile,corner.direction,minOf(rect.width,rect.height),
                    rect.contains(point),offset.getDistanceSquared())
                val previous = closest
                if (previous == null || (handle.inside && !previous.inside) ||
                    (handle.inside == previous.inside && handle.distance < previous.distance)) {
                    closest = handle
                }
            }
        }
        return closest
    }

    @Composable fun Modifier.resizeGestures(enabled: Boolean, origin: Offset, layout: FocusLayout,
        resize: (TileId,Float?,Boolean) -> Unit): Modifier {
        val wallOrigin by rememberUpdatedState(origin)
        val currentLayout by rememberUpdatedState(layout)
        val update by rememberUpdatedState(resize)
        return pointerInput(enabled) {
            if (!enabled) return@pointerInput
            val reach = 46.dp.toPx()
            val edge = 18.dp.toPx()
            val margin = 12.dp.toPx()
            awaitEachGesture {
                // Reserve the touch at the wall level, including the gutter
                // just outside the rounded tile. The viewport stays fixed.
                val down = awaitFirstDown(requireUnconsumed = false,pass = PointerEventPass.Initial)
                val handle = handleAt(down.position + wallOrigin,reach,edge,margin) ?: return@awaitEachGesture
                val initial = currentLayout.scaleOf(handle.tile)
                down.consume()
                grabbed = handle.tile
                var resizing = false
                var finished = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val travel = change.position - down.position
                        val scale = initial * (1f + (travel.x * handle.direction.x + travel.y * handle.direction.y) / handle.side)
                        if (!change.pressed) {
                            if (resizing) update(handle.tile,scale,true)
                            finished = true
                            break
                        }
                        if (resizing || travel.getDistance() >= viewConfiguration.touchSlop) {
                            resizing = true
                            update(handle.tile,scale,false)
                        }
                    }
                } finally {
                    grabbed = null
                    if (resizing && !finished) update(handle.tile,null,false)
                }
            }
        }
    }
}

@Composable internal fun BoxScope.ResizeCorners(name: String) {
    val tint = sky.copy(.72f)
    for (corner in TileCorner.entries) {
        Box(Modifier.align(corner.alignment).size(30.dp).testTag("Resize $name from " + corner.label)
            .drawWithCache {
                val inset = 5.dp.toPx()
                val center = focusTileCornerRadius.toPx()
                val farEdge = 2 * center - inset
                val armEnd = center + 5.dp.toPx()
                val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                val path = Path().apply {
                    moveTo(inset, armEnd)
                    lineTo(inset, center)
                    arcTo(Rect(inset, inset, farEdge, farEdge), 180f, 90f, forceMoveTo = false)
                    lineTo(armEnd, inset)
                }
                onDrawBehind {
                    scale(scaleX = -corner.x, scaleY = -corner.y) { drawPath(path, tint, style = stroke) }
                }
            })
    }
}
