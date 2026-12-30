package dev.homecentre

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PluginTest {
    private val source = """{"api":1,"id":"test.water","name":"Water","author":"Test",
        "description":"Glass count","version":1,"blocks":[{"type":"counter","key":"cups","label":"Today","max":8}]}"""
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun readsFilesAndStarterCatalogue() {
        val files = app.assets.list("plugins")!!
        assertEquals(5,files.size)
        val ids = files.map { PluginFormat.parse(readPlugin(app.assets.open("plugins/$it"))).id }
        assertEquals(ids.size,ids.distinct().size)
        assertThrows(PluginProblem::class.java) { readPlugin(ByteArray(32769).inputStream()) }
        assertEquals("test.water",PluginFormat.parse(readPlugin(source.byteInputStream())).id)
    }

    @Test fun rejectsMalformedOrUnsupportedPlugins() {
        val prefix = source.substringBefore("[{")
        listOf(source + " trailing", source.replace("test.water","test|clock"), source.replace("\"api\":1","\"api\":2"),
            source.replace("\"api\":1","\"api\":1,\"api\":1"), source.replace("counter","script"),
            source.replace("max\":8","max\":0"), source.replace("max\":8","max\":8,\"script\":\"ignored\""),
            prefix + """[{"type":"link","label":"Go","url":"file:///private"}]}""",
            prefix + """[{"type":"link","label":"Go","url":"https://someone@example.org"}]}""",
            prefix + """[{"type":"clock","label":"Time","zone":"Not/APlace"}]}""",
            prefix + """[{"type":"check","key":"x","label":"X"},{"type":"check","key":"x","label":"Y"}]}"""
        ).forEach { bad -> assertThrows(PluginProblem::class.java) { PluginFormat.parse(bad) } }
    }

    @Test fun updatesKeepCompatibleStateAndProfileBoundaries() {
        val store = Household(app)
        val m = Member("test","Test")
        val p = PluginFormat.parse(source)
        val library = PluginLibrary(store,m)
        val initial = CardLayout().pin(TileId.CLOCK, LiveCard.SUGGESTIONS)
        val layout = library.install(p,initial,true)
        library.set(p,p.blocks.first(),7)
        assertNull(PluginLibrary(store,Member("other","Other")).find(p.id))
        assertEquals(7,PluginLibrary(store,m).value(p,p.blocks.first()))
        assertThrows(PluginProblem::class.java) { library.install(p,layout,false) }
        val update = PluginFormat.parse(source.replace("version\":1","version\":2").replace("max\":8","max\":5"))
        val next = library.install(update,layout,true)
        assertEquals(5,library.value(update,update.blocks.first()))
        assertNotNull(library.issue(p))
        assertEquals(initial,library.uninstall(update,next))
        val reopened = PluginLibrary(store,m)
        assertTrue(reopened.installed.isEmpty())
        assertEquals(initial,reopened.layout())
        assertEquals(0,reopened.value(p,p.blocks.first()))
    }

    @Test fun stableTileIdsSurviveRearrangingAndLegacyLayouts() {
        val a = TileId.plugin("a.tile")
        val b = TileId.plugin("b.tile")
        val edited = CardLayout().withTile(a,true).withTile(b,true).pin(a, LiveCard.AGENT)
            .copy(heights = mapOf(a to 333, b to 555)).swap(a,b)
        assertEquals(edited,CardLayout.read(edited.encode()))
        assertEquals(CardLayout(),CardLayout.read("CLOCK,AGENDA,MEDIA,LIVE|0,0|0|0,0,0,0||"))
        assertEquals(555,edited.withTile(a,false).heights[b])
    }
}
