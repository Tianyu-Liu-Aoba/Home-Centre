package dev.homecentre

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class FocusSize(val label: String, val scale: Float) {
    SMALL("Small",.8f), STANDARD("Standard",1f), LARGE("Large",1.2f), EXTRA("Extra large",1.4f)
}

// Wall positions and size preferences are independent of the grid's sizes and pins.
internal data class FocusLayout(val order: List<TileId>, val focused: List<TileId>,
    val sizes: Map<TileId,FocusSize> = emptyMap(), val customSizes: Map<TileId,Float> = emptyMap()) {
    val previews get() = order.filterNot { it in focused }
    fun sizeOf(tile: TileId) = sizes[tile] ?: FocusSize.STANDARD
    fun scaleOf(tile: TileId) = customSizes[tile] ?: sizeOf(tile).scale
    fun resize(tile: TileId, size: FocusSize) = if (tile !in focused) this else
        copy(sizes = if (size == FocusSize.STANDARD) sizes - tile else sizes + (tile to size),
            customSizes = customSizes - tile)

    fun resize(tile: TileId, scale: Float): FocusLayout {
        if (tile !in focused || !scale.isFinite()) return this
        val fit = scale.coerceIn(FocusSize.SMALL.scale,FocusSize.EXTRA.scale)
        val rounded = (fit * 100).roundToInt() / 100f
        val preset = FocusSize.entries.find { it.scale == rounded }
        return if (preset != null) resize(tile,preset)
        else copy(sizes = sizes - tile,customSizes = customSizes + (tile to rounded))
    }

    fun select(tile: TileId, only: Boolean = false): FocusLayout {
        if (tile !in order) return this
        val next = when {
            only -> listOf(tile)
            tile in focused && focused.size > 1 -> focused - tile
            tile !in focused && focused.size < 4 -> focused + tile
            else -> focused
        }
        return copy(focused = next)
    }

    fun swap(a: TileId, b: TileId): FocusLayout {
        if (a == b || a !in order || b !in order) return this
        fun exchange(tile: TileId) = when (tile) { a -> b; b -> a; else -> tile }
        return copy(order = order.map(::exchange), focused = focused.map(::exchange))
    }

    fun encode(): String {
        val savedSizes = sizes.mapValues { it.value.name } + customSizes.mapValues { it.value.toString() }
        val selection = order.joinToString(",") + "|" + focused.joinToString(",")
        return if (savedSizes.isEmpty()) selection
        else selection + "|" + savedSizes.entries.joinToString(",") { "${it.key}=${it.value}" }
    }

    companion object {
        fun restore(saved: String, grid: CardLayout): FocusLayout {
            val available = grid.order
            val valid = available.associateBy { it.name }
            fun ids(value: String) = value.split(',').mapNotNull { valid[it] }.distinct()
            val order = (ids(saved.substringBefore('|')) + available).distinct()
            val tail = saved.substringAfter('|',"")
            val focused = ids(tail.substringBefore('|')).take(4)
                .ifEmpty { listOf(TileId.MEDIA.takeIf { it in available } ?: order.first()) }
            val savedSizes = tail.substringAfter('|',"").split(',').mapNotNull { entry ->
                val tile = valid[entry.substringBefore('=')] ?: return@mapNotNull null
                tile to entry.substringAfter('=',"")
            }.toMap()
            val presets = savedSizes.mapNotNull { (tile,value) ->
                FocusSize.entries.find { it.name == value }?.let { tile to it }
            }.toMap()
            val custom = savedSizes.mapNotNull { (tile,value) ->
                value.toFloatOrNull()?.takeIf { it in FocusSize.SMALL.scale..FocusSize.EXTRA.scale }
                    ?.let { tile to it }
            }.toMap()
            return FocusLayout(order,focused,presets,custom)
        }
    }
}

internal data class FocusArea(val size: Size, val frames: List<Rect>)

// The camera is measured in cells. At rest the first focused widget is the
// origin. Moving the origin by a whole number of cells changes only its index.
internal class WidgetWall(val order: List<TileId>, origin: TileId) {
    private val start = order.indexOf(origin)
    private val stride = kotlin.math.sqrt(order.size.toFloat()).roundToInt().coerceAtLeast(2)

    fun at(x: Int,y: Int): TileId {
        val index = start.toLong() + x + y.toLong()*stride
        return order[Math.floorMod(index,order.size.toLong()).toInt()]
    }

    // A flick can finish a short swipe, but shouldn't skip a preview already
    // under the centre. The four-tile wall repeats every two rows.
    fun landing(geometry: WallGeometry, position: Offset, velocity: Offset): IntOffset {
        val distance = position.getDistance()
        if (distance < .12f) return IntOffset.Zero
        val direction = position / distance
        val speed = velocity.x*direction.x + velocity.y*direction.y
        val coast = ((speed - 2.5f)*.06f).coerceIn(0f,.32f)
        if (distance + coast < .30f) return IntOffset.Zero

        val underCentre = geometry.cellAt(position)
        if (at(underCentre.x,underCentre.y) != at(0,0)) return underCentre

        // At the origin or a repeated copy, prefer a distinct neighbour
        // along the drag axis. A diagonal may also cross a repeat seam.
        val step = if (abs(direction.x) >= abs(direction.y)) IntOffset(direction.x.roundToInt(),0)
            else IntOffset(0,direction.y.roundToInt())
        if (underCentre == IntOffset.Zero) return step
        val before = underCentre - step
        val after = underCentre + step
        // The preview shown during the drag must also win on a fast release.
        return if ((geometry.bounds(before).center-position).getDistanceSquared() <
            (geometry.bounds(after).center-position).getDistanceSquared()) before else after
    }
}

// Coordinates are in average cell pitches. Keep the cuts in world space so
// the same mosaic is visible before and after a change of focus.
internal class WallGeometry(private val width: Float,private val height: Float,count: Int,private val anchor: IntOffset = IntOffset.Zero) {
    val columns = if (count == 1 || count == 2 && height > width) 1 else 2
    val rows = (count+columns-1)/columns
    private val shorter = minOf(width,height)
    val side = minOf(
        if (count == 1) 376f else 288f,
        shorter * if (count < 3) .49f else .345f,
        width*.84f/columns, height*.84f/rows
    )
    val pitch = (shorter*.215f).coerceIn(120f,188f)
    val radiusX = kotlin.math.ceil(width/(2*pitch)+1.5f).toInt()
    val radiusY = kotlin.math.ceil(height/(2*pitch)+1.5f).toInt()

    // A row shares a height. Its widgets divide the width according to their
    // preferences. Apply one fit factor to keep every control on screen.
    fun focusArea(layout: FocusLayout): FocusArea {
        val rows = layout.focused.chunked(columns).map { row -> row.map(layout::scaleOf) }
        val across = rows.maxOf { it.sum() }
        val down = rows.sumOf { it.average() }.toFloat()
        val unit = minOf(side,width*.84f/across,height*.84f/down)
        val size = Size(unit*across,unit*down)
        val frames = buildList {
            var top = 0f
            for (row in rows) {
                val height = unit*row.sum()/row.size
                var left = 0f
                for (weight in row) {
                    val right = left + size.width*weight/row.sum()
                    add(Rect(left,top,right,top+height))
                    left = right
                }
                top += height
            }
        }
        return FocusArea(size,frames)
    }

    // Fixed block perimeters let wide shelves, tall stacks and staggered
    // tiles meet without propagating a resize along the wall.
    private fun edge(i: Int, j: Int, vertical: Boolean): Float {
        val axis = if (vertical) anchor.x else anchor.y
        val cross = if (vertical) anchor.y else anchor.x
        val base = i-.5f
        val span = if (vertical) 4 else 3
        val index = Math.floorMod(axis+i+1,span)
        if (index == 0) return base
        val bx = Math.floorDiv(anchor.x+1+if (vertical) i else j,4)
        val by = Math.floorDiv(anchor.y+1+if (vertical) j else i,3)
        val style = Math.floorMod(bx-by,3)
        if (style != 0) {
            // One generous slot per strip. Alternate the strip direction
            // and move the wider slot independently in each adjacent strip.
            val strip = if (vertical == (style == 1)) cross+j+1 else 0
            val variant = bx*17+by*31+strip*7
            val large = if (vertical) 1+Math.floorMod(variant,2) else Math.floorMod(variant,3)
            // Bound the shift at strip ends so straight swipes across the
            // middle of the block don't drift into the next row.
            val small = (if (vertical || large == 1) .69f else .83f) + .025f*Math.floorMod(variant,4)
            return base + (if (index > large) span-index else -index)*(1f-small)
        }
        val start = j - ((axis + cross + i + j + if (vertical) 0 else 1) and 1)
        val seed = (axis+i+7)*73856093 xor ((cross+start+if (vertical) 45 else 54)*19349663)
        val mixed = (seed xor (seed ushr 16))*0x45d9f3b
        val shift = ((mixed ushr 24) - 127.5f) * (.22f/127.5f)
        return base + shift
    }

    private fun raw(cell: IntOffset): Rect {
        val (x,y) = cell
        return Rect(edge(x,y,true),edge(y,x,false),edge(x+1,y,true),edge(y+1,x,false))
    }

    private val origin = raw(IntOffset.Zero).center
    fun bounds(cell: IntOffset) = raw(cell).translate(-origin)
    val centre = bounds(IntOffset.Zero)

    private val col = Math.floorMod(anchor.x+1,4)
    private val row = Math.floorMod(anchor.y+1,3)
    private val flipX = col >= 2
    private val flipY = row == 2 || row == 1 && anchor.x % 2 != 0
    fun inBlock(cell: IntOffset) = cell.x+col in 0..3 && cell.y+row in 0..2

    // Keep the focused card near its original corner. Only its block is
    // repacked. Larger multi-widget selections zoom the whole view uniformly.
    fun magnification(width: Float,height: Float) = maxOf(1f,width/(2.4f*pitch),height/(2.3f*pitch))
    fun focusCentre(width: Float,height: Float): Offset {
        val unit = pitch*magnification(width,height)
        val x = if (flipX) 4f-width/(2*unit) else width/(2*unit)
        val y = if (flipY) 3f-height/(2*unit) else height/(2*unit)
        return Offset(x-col-.5f,y-row-.5f)-origin
    }

    fun expanded(cell: IntOffset,width: Float,height: Float): Rect {
        if (!inBlock(cell)) return bounds(cell)
        val unit = pitch*magnification(width,height)
        val w = width/unit
        val h = height/unit
        val x = if (flipX) 3-col-cell.x else col+cell.x
        val y = if (flipY) 2-row-cell.y else row+cell.y
        val rect = when {
            cell == IntOffset.Zero -> Rect(0f,0f,w,h)
            x >= 2 -> {
                // Two independent stacks beside the widget, with offset seams.
                val mid = w+(4f-w)*.54f
                val left = x == 2
                val first = h * if (left) .40f else .27f
                val second = h * if (left) .70f else .64f
                Rect(if (left) w else mid, when (y) { 0 -> 0f; 1 -> first; else -> second },
                    if (left) mid else 4f,when (y) { 0 -> first; 1 -> second; else -> h })
            }
            else -> {
                // The five displaced cards fill the remaining strip.
                val active = (if (flipX) 3-col else col)*3 + if (flipY) 2-row else row
                val index = x*3+y
                val slot = if (index < active) index else index-1
                fun cut(i: Int) = when (i) { 0 -> 0f; 1 -> .72f; 2 -> 1.64f; 3 -> 2.32f; 4 -> 3.25f; else -> 4f }
                Rect(cut(slot),h,cut(slot+1),3f)
            }
        }
        val left = if (flipX) 4f-rect.right else rect.left
        val top = if (flipY) 3f-rect.bottom else rect.top
        return Rect(Offset(left-col-.5f,top-row-.5f)-origin,rect.size)
    }

    fun cellAt(position: Offset): IntOffset {
        val guess = (position + origin).round()
        if (bounds(guess).contains(position)) return guess
        for (y in guess.y-1..guess.y+1) for (x in guess.x-1..guess.x+1) {
            val cell = IntOffset(x,y)
            if (bounds(cell).contains(position)) return cell
        }
        return guess
    }
}
