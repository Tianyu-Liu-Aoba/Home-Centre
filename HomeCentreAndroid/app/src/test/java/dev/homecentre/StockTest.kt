package dev.homecentre

import android.app.NotificationManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StockTest {
    private val app = RuntimeEnvironment.getApplication()
    private val store = Household(app)
    private val m = Member("pantry","Kitchen")
    private val plugin = PluginFormat.parse(readPlugin(app.assets.open("plugins/homecentre.stock.json")))
    private val library = PluginLibrary(store,m)
    private val layout = library.install(plugin,CardLayout(),true)
    private val book = library.stock(plugin)
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Test fun crossingDismissalRearmAndMute() {
        val item = Supply("Kitchen rolls",3,2)
        book.save(item)
        assertEquals(0, manager.activeNotifications.size)
        book.adjust(item.id,-1)
        val alert = manager.activeNotifications.single()
        assertEquals(STOCK_CHANNEL,alert.notification.channelId)
        manager.cancel(alert.tag,alert.id)
        book.adjust(item.id,-1)
        assertEquals(0, manager.activeNotifications.size)
        book.adjust(item.id,3)
        book.adjust(item.id,-5)
        assertEquals(0,book.items.single().count)
        assertEquals(1, manager.activeNotifications.size)
        book.save(book.items.single().copy(alerts = false))
        assertEquals(0,manager.activeNotifications.size)
        book.save(item.copy(threshold = 3))
        assertEquals(1,manager.activeNotifications.size)
        book.adjust(item.id,1)
        assertEquals(0,manager.activeNotifications.size)
    }

    @Test fun savesPerProfileAndClearsOnUninstall() {
        val item = Supply("Soap",0,0)
        book.save(item)
        book.save(Supply("Cleaning cloths",2,4))
        assertEquals(2,manager.activeNotifications.size)
        book.remove(item)
        assertEquals(1,manager.activeNotifications.size)
        assertEquals(book.items,PluginLibrary(store,m).stock(plugin).items)
        val second = PluginLibrary(store,Member("other","Other"))
        second.install(plugin,CardLayout(),false)
        assertTrue(second.stock(plugin).items.isEmpty())
        val upgraded = plugin.copy(version = 2,source = plugin.source.replace("\"version\": 1","\"version\": 2"))
        val hidden = library.install(upgraded,layout,false)
        assertEquals(book.items,library.stock(upgraded).items)
        library.uninstall(upgraded,hidden)
        assertEquals(0,manager.activeNotifications.size)
        library.install(plugin,CardLayout(),false)
        assertTrue(library.stock(plugin).items.isEmpty())
    }

    @Test fun rejectsInvalidItemsAndMixedTiles() {
        assertThrows(IllegalArgumentException::class.java) { Supply(" ",0,0) }
        assertThrows(IllegalArgumentException::class.java) { Supply("Soap",-1,1) }
        assertThrows(IllegalArgumentException::class.java) { Supply("Soap",0,99999) }
        book.save(Supply("Soap",4,0))
        assertThrows(IllegalArgumentException::class.java) { book.save(Supply("soap",2,0)) }
        val mixed = plugin.source.substringBeforeLast("]") + """,{"type":"text","text":"more"}]}"""
        assertThrows(PluginProblem::class.java) { PluginFormat.parse(mixed) }
    }
}
