package dev.homecentre

import org.junit.Test
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*

class FeatureTest {
    @Test fun layoutPinsArePersistentAndCorruptGridsRecover() {
        val saved = CardLayout(widths = listOf(35,55), top = 51)
            .swap(TileId.CLOCK,TileId.LIVE).pin(TileId.LIVE, LiveCard.AGENT)
        assertEquals(saved, CardLayout.read(saved.encode()))
        assertEquals(TileId.LIVE, saved.order.first())
        assertEquals(LiveCard.AGENT, saved.live)
        assertNull(saved.pin(TileId.LIVE, LiveCard.TIMER).live)
        assertEquals(CardLayout(), CardLayout.read(saved.encode().replace("CLOCK","MEDIA")))
        assertEquals(CardLayout(), CardLayout.read(saved.encode().replace("35","90")))
    }

    @Test fun newTilesPreserveExistingTileHeights() {
        val plugin = TileId.plugin("family.reading-goals")
        val legacy = "CLOCK,AGENDA,MEDIA,LIVE,$plugin|38,56,50|51|290,0,0,0,0,0,0,0,0,410|$plugin|"
        val layout = CardLayout.read(legacy)
        assertEquals(mapOf(TileId.CLOCK to 290, plugin to 410), layout.heights)
        assertEquals(setOf(plugin), layout.pins)
        val withWeather = layout.withTile(TileId.WEATHER,true).swap(plugin,TileId.WEATHER)
        val resized = withWeather.copy(heights = withWeather.heights + (TileId.WEATHER to 330))
        assertEquals(resized, CardLayout.read(resized.encode()))
        assertEquals(layout, CardLayout.read(resized.withTile(TileId.WEATHER,false).encode()))
        val withRecipes = resized.withTile(TileId.RECIPES,true).swap(TileId.WEATHER,TileId.RECIPES)
        val recipeSize = withRecipes.copy(heights = withRecipes.heights + (TileId.RECIPES to 380))
        assertEquals(recipeSize, CardLayout.read(recipeSize.encode()))
        assertEquals(resized.heights, CardLayout.read(recipeSize.withTile(TileId.RECIPES,false).encode()).heights)
    }

    @Test fun wallpaperSourcesAndTonalContrast() {
        val pixels = IntArray(100) { when(it) {
            in 0..69 -> 0xff222222.toInt()
            in 70..79 -> 0xffeeeeee.toInt()
            else -> 0xffe00000.toInt()
        } }
        val seeds = wallpaperChoices(pixels)
        assertEquals(10,seeds.size)
        assertEquals(seeds[3],seeds[5])
        assertTrue(seeds[6].green > .85f)
        assertTrue(seeds[7].red > .75f)
        for (style in PaletteStyle.entries) for (dark in listOf(true,false)) {
            val scheme = tonal(seeds[7],style,dark).material()
            fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
                val x = a.luminance()
                val y = b.luminance()
                return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f)
            }
            assertTrue(contrast(scheme.onSurface,scheme.surface) > 4.5f)
            assertTrue(contrast(scheme.onPrimary,scheme.primary) > 4.5f)
        }
    }

    @Test fun timestampsFollowPlaybackAndSeeking() {
        val cues = parseCues("[ar:Example]\n[00:02.35][01:10.000]Repeated\n[00:01.2]First\n[00:03.001]")
        assertEquals(listOf(1200L,2350L,3001L,70000L), cues.map { it.start })
        val lyrics = LyricSheet(cues)
        assertEquals(-1, lyrics.current(1199))
        assertEquals(3, lyrics.current(70000))
        assertEquals(1, lyrics.current(3000))
        assertEquals("", cues[lyrics.current(3001)].text)
    }

    @Test fun livePriorityAndExpiry() {
        val t = Countdown(90000).toggle(1000)
        assertEquals(LiveCard.AGENT, liveCards(t, 1200, true, true).first())
        assertEquals(LiveCard.TIMER, liveCards(t, 40000, true, true).first())
        assertEquals(LiveCard.TIMER, liveCards(t, 91500, false, true).first())
        assertEquals(listOf(LiveCard.NOTICES, LiveCard.SUGGESTIONS), liveCards(t, 182000, false, true))
        assertEquals(listOf(LiveCard.SUGGESTIONS), liveCards(Countdown(), 900000, false, false))
    }

    @Test fun timerShowsSecondsAndHours() {
        assertEquals("23:59:59", Countdown(86399000L).display(0))
        assertEquals("01:00:00", Countdown(3600000L).display(0))
        assertEquals("00:01", Countdown(1000L).display(0))
    }
}
