package dev.homecentre

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.*
import org.junit.Test

class FocusLayoutTest {
    private val base = FocusLayout.restore("",CardLayout().withTile(TileId.TIMER,true))

    @Test fun removedCoreTilesStayRemovedAndFocusFallsBackToAnAvailableTile() {
        val grid = CardLayout().pin(TileId.LIVE,LiveCard.TIMER)
            .withTile(TileId.MEDIA,false).withTile(TileId.LIVE,false).withTile(TileId.AGENDA,false)
        assertEquals(listOf(TileId.CLOCK),CardLayout.read(grid.encode()).order)
        assertEquals(grid,CardLayout.read(grid.encode()))
        assertEquals(listOf(TileId.CLOCK),FocusLayout.restore("MEDIA,CLOCK|MEDIA",grid).focused)
        assertTrue(TileId.MEDIA in grid.withTile(TileId.MEDIA,true).order)
    }

    @Test fun sizesFollowTheWidgetAndRestoreFromOldAndNewLayouts() {
        val grid = CardLayout().withTile(TileId.TIMER,true)
        val resized = base.resize(TileId.MEDIA,FocusSize.EXTRA)
            .select(TileId.TIMER).resize(TileId.TIMER,FocusSize.SMALL)
            .swap(TileId.MEDIA,TileId.CLOCK)
        assertEquals(resized,FocusLayout.restore(resized.encode(),grid))
        assertEquals(FocusSize.EXTRA,resized.select(TileId.MEDIA,true).sizeOf(TileId.MEDIA))
        assertEquals(FocusSize.STANDARD,resized.sizeOf(TileId.CLOCK))
        assertEquals(FocusSize.STANDARD,FocusLayout.restore("CLOCK,MEDIA|CLOCK",grid).sizeOf(TileId.CLOCK))
        assertEquals(base,FocusLayout.restore("|MEDIA|MEDIA=XXL,unknown=SMALL",grid))
        assertEquals(base,base.resize(TileId.MEDIA,FocusSize.EXTRA).resize(TileId.MEDIA,FocusSize.STANDARD))
        val dragged = base.resize(TileId.MEDIA,1.137f)
        assertEquals(1.14f,dragged.scaleOf(TileId.MEDIA))
        assertEquals(dragged,FocusLayout.restore(dragged.encode(),grid))
        assertEquals(base,dragged.resize(TileId.MEDIA,FocusSize.STANDARD))
    }

    @Test fun independentSizesFitAndFillTheStage() {
        for ((width,height) in listOf(1180f to 788f,788f to 1180f,390f to 800f)) for (n in 1..4) {
            val wall = WallGeometry(width,height,n)
            val layout = base.copy(focused = base.order.take(n))
            for (k in 0 until (1 shl (n*2))) {
                val mixed = layout.focused.foldIndexed(layout) { i,acc,id ->
                    acc.resize(id,FocusSize.entries[(k shr (i*2)) and 3])
                }
                val area = wall.focusArea(mixed)
                assertEquals(n,area.frames.size)
                assertTrue(area.size.width <= width*.84f+.01f && area.size.height <= height*.84f+.01f)
                assertEquals(area.size.width*area.size.height,area.frames.sumOf { (it.width*it.height).toDouble() }.toFloat(),.1f)
                area.frames.forEach { rect ->
                    assertTrue(rect.minDimension > 0f)
                    assertTrue(area.frames.none { other -> rect !== other && rect.overlaps(other) })
                }
            }
        }
    }

    @Test fun focusHasLimitsAndSolo() {
        assertEquals(listOf(TileId.MEDIA),base.focused)
        assertEquals(base,base.select(TileId.MEDIA))
        val full = base.select(TileId.LIVE).select(TileId.CLOCK).select(TileId.TIMER)
        assertEquals(4,full.focused.size)
        assertEquals(full,full.select(TileId.AGENDA))
        assertEquals(listOf(TileId.AGENDA),full.select(TileId.AGENDA,true).focused)
        assertEquals(3,full.select(TileId.CLOCK).focused.size)
    }

    @Test fun exchangeAcrossAndWithinAreas() {
        val first = base.previews.first()
        val moved = base.swap(first,TileId.MEDIA)
        assertEquals(listOf(first),moved.focused)
        assertEquals(TileId.MEDIA,moved.previews.first())
        val next = moved.select(TileId.TIMER).swap(first, TileId.TIMER)
        assertEquals(listOf(TileId.TIMER,first),next.focused)
        assertEquals(next,FocusLayout.restore(next.encode(),CardLayout().withTile(TileId.TIMER,true)))
        assertEquals(base,base.swap(TileId.CLOCK,TileId.AGENDA).swap(TileId.CLOCK,TileId.AGENDA))
    }

    @Test fun droppingPluginDoesNotBreakWallOrGrid() {
        val plugin = TileId.plugin("homecentre.stock")
        val grid = CardLayout().withTile(TileId.TIMER,true).withTile(plugin,true)
        val wall = FocusLayout.restore(base.encode(),grid).select(plugin,true)
        assertEquals(listOf(plugin),wall.focused)
        assertEquals(base,FocusLayout.restore(wall.encode(),grid.withTile(plugin,false)))
        assertEquals(base,FocusLayout.restore("unknown,plugin:missing.id|unknown",grid.withTile(plugin,false)))
    }

    @Test fun oldWallDropsEveryWidgetOutsideTheDashboard() {
        val restored = FocusLayout.restore("SAVED,TIMER,MEDIA,AGENT|TIMER",CardLayout())
        assertEquals(TileId.core.toSet(),restored.order.toSet())
        assertEquals(listOf(TileId.MEDIA),restored.focused)
        assertEquals(3,restored.previews.size)
    }

    @Test fun infiniteGridPreservesNeighboursAcrossSeamsAndReversals() {
        val widgets = TileId.entries + (1..24).map { TileId.plugin("test.tile$it") }
        for (size in 4..widgets.size) {
            val order = widgets.take(size)
            val wall = WidgetWall(order,TileId.MEDIA)
            assertEquals(order.toSet(),(0 until size).map { wall.at(it,0) }.toSet())
            for (dx in listOf(-20003,-1,0,1,10100)) for (dy in -5..5) {
                val moved = WidgetWall(order,wall.at(dx,dy))
                assertEquals(TileId.MEDIA,moved.at(-dx,-dy))
                for (x in -3..3) for (y in -2..2) {
                    assertEquals(wall.at(dx+x,dy+y),moved.at(x,y))
                }
            }
        }
    }

    @Test fun shortSwipesCommitWithoutSkippingAndTinyDragsStayPut() {
        val wall = WidgetWall(base.order,TileId.MEDIA)
        val geometry = WallGeometry(1180f,788f,1)
        assertEquals(IntOffset.Zero,wall.landing(geometry,Offset(.13f,-.24f),Offset.Zero))
        assertEquals(IntOffset.Zero,wall.landing(geometry,Offset(.09f,0f),Offset(99f,0f)))
        assertEquals(IntOffset(-1,0),wall.landing(geometry,Offset(-.36f,0f),Offset.Zero))
        assertEquals(IntOffset(1,0),wall.landing(geometry,Offset(.21f,0f),Offset(8f,0f)))
        val target = IntOffset(6,-2)
        for (velocity in listOf(Offset.Zero,Offset(100f,-100f),Offset(-11f,10f))) {
            assertEquals(target,wall.landing(geometry,geometry.bounds(target).center,velocity))
        }
    }

    @Test fun swipingOntoARepeatOnTheDefaultWallChangesFocus() {
        val wall = WidgetWall(TileId.core,TileId.MEDIA)
        val geometry = WallGeometry(1180f,788f,1)
        for (x in -5..5) for (y in -4..4) {
            val cell = IntOffset(x,y)
            if (cell == IntOffset.Zero) continue
            val position = geometry.bounds(cell).center
            val target = wall.landing(geometry,position,Offset.Zero)
            assertEquals(target,wall.landing(geometry,position,position*20f))
            assertNotEquals(TileId.MEDIA,wall.at(target.x,target.y))
            if (wall.at(x,y) != TileId.MEDIA) assertEquals(cell,target)
        }
    }

    @Test fun variedCardsMeetAtSharedEdgesAndStayStillWhenRebased() {
        for ((w,h) in listOf(1180f to 788f,788f to 1180f,390f to 800f)) for (n in 1..4) {
            val wall = WallGeometry(w,h,n)
            assertTrue(wall.side > wall.pitch)
            val target = IntOffset(3,-4)
            val moved = WallGeometry(w,h,n,target)
            val ratios = mutableListOf<Float>()
            for (x in -8..8) for (y in -8..8) {
                val cell = IntOffset(x,y)
                val rect = wall.bounds(cell)
                assertEquals(rect.right,wall.bounds(IntOffset(x+1,y)).left,.0001f)
                assertEquals(rect.bottom,wall.bounds(IntOffset(x,y+1)).top,.0001f)
                assertTrue(rect.minDimension > .53f)
                assertEquals(cell,wall.cellAt(rect.center))
                assertEquals(cell,wall.cellAt(rect.topLeft+Offset(.001f,.001f)))
                val rebased = moved.bounds(cell-target).translate(wall.bounds(target).center)
                assertEquals(rect.left,rebased.left,.0001f)
                assertEquals(rect.bottom,rebased.bottom,.0001f)
                ratios += rect.width/rect.height
            }
            assertTrue(ratios.min() < .6f && ratios.max() > 1.7f)
            assertTrue((0..4).map { wall.bounds(IntOffset(it,1)).top }.distinct().size > 1)
            assertTrue((0..4).map { wall.bounds(IntOffset(1,it)).left }.distinct().size > 1)
        }
    }

    @Test fun onlyTheActiveBlockReflowsAndItStaysExactlyCovered() {
        for (n in 1..4) for (ax in -4..3) for (ay in -3..2) {
            val wall = WallGeometry(1180f,788f,n,IntOffset(ax,ay))
            val width = wall.columns*wall.side
            val height = wall.rows*wall.side
            val region = mutableListOf<androidx.compose.ui.geometry.Rect>()
            for (y in -4..4) for (x in -5..5) {
                val cell = IntOffset(x,y)
                val rect = wall.expanded(cell,width,height)
                if (!wall.inBlock(cell)) {
                    assertEquals(wall.bounds(cell),rect)
                    continue
                }
                assertTrue(rect.minDimension > 0f)
                if (cell == IntOffset.Zero) {
                    assertEquals(0f,(rect.center-wall.focusCentre(width,height)).getDistance(),.0001f)
                    assertEquals(width,rect.width*wall.pitch*wall.magnification(width,height),.001f)
                } else if (n == 1) {
                    assertTrue(rect.height < 1f && rect.width < 1f)
                }
                assertTrue(region.none { it.deflate(.0001f).overlaps(rect) })
                region += rect
            }
            assertEquals(12,region.size)
            assertEquals(12f,region.sumOf { (it.width*it.height).toDouble() }.toFloat(),.0001f)
        }
    }
}
