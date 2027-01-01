package dev.homecentre

import android.util.JsonReader
import android.util.JsonToken
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.URI
import java.time.ZoneId

internal val pluginIdPattern = Regex("[a-z][a-z0-9_-]*(?:[.][a-z][a-z0-9_-]*)+")
private const val MAX_BYTES = 32768
private const val MAX_PLUGINS = 24

internal data class Plugin(
    val id: String, val name: String, val author: String, val version: Int,
    val description: String, val blocks: List<Block>, val source: String
) {
    val stock get() = blocks.singleOrNull() == Block.Stock
    val tile get() = TileId.plugin(id)
}

internal sealed class Block {
    data object Stock : Block()
    data class Label(val text: String) : Block()
    data class Clock(val label: String, val zone: ZoneId) : Block()
    data class Check(val label: String, val key: String) : Block()
    data class Counter(val label: String, val key: String, val max: Int) : Block()
    data class Action(val label: String, val target: String, val host: String? = null) : Block()
}

internal class PluginProblem(message: String) : IllegalArgumentException(message)
private fun expect(ok: Boolean, message: String) {
    if (!ok) throw PluginProblem(message)
}

internal fun readPlugin(input: InputStream): String = input.use {
    val buffer = ByteArray(MAX_BYTES + 1)
    var size = 0
    while (size < buffer.size) {
        val count = it.read(buffer, size, buffer.size - size)
        if (count < 0) break
        if (count == 0) throw PluginProblem("Could not read the whole file.")
        size += count
    }
    expect(size <= MAX_BYTES, "Plugin files must be 32 KiB or smaller.")
    buffer.decodeToString(0, size, throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

// Read just the v1 grammar. Unknown fields, nested objects and duplicate keys
// are rejected before any data reaches the profile or the renderer.
internal object PluginFormat {
    private class Fields(val map: MutableMap<String, Any> = mutableMapOf()) {
        fun text(key: String, max: Int): String {
            val s = (map.remove(key) as? String)?.trim().orEmpty()
            expect(s.length in 1..max && s.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' },
                "Use 1–$max printable characters for $key.")
            return s
        }
        fun number(key: String, max: Int): Int {
            val n = map.remove(key) as? Int ?: 0
            expect(n in 1..max, "$key must be an integer from 1 to $max.")
            return n
        }
        fun finish() = expect(map.isEmpty(), "Unsupported field ${map.keys.firstOrNull()?.take(40)}.")
    }

    private fun fields(reader: JsonReader, blocks: MutableList<Block>? = null): Fields {
        val f = Fields()
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            expect(name.length <= 32 && name !in f.map, "Duplicate or oversized field name.")
            if (name == "blocks" && blocks != null) {
                expect(blocks.isEmpty(), "Only one blocks array is allowed.")
                reader.beginArray()
                while (reader.hasNext()) {
                    expect(blocks.size < 12, "Use at most 12 blocks per tile.")
                    blocks += block(fields(reader))
                }
                reader.endArray()
                expect(blocks.isNotEmpty(), "Add at least one block.")
            } else f.map[name] = when (reader.peek()) {
                JsonToken.STRING -> reader.nextString()
                JsonToken.NUMBER -> reader.nextString().toIntOrNull() ?: throw PluginProblem("Use whole numbers.")
                else -> throw PluginProblem("Expected text or an integer for $name.")
            }
        }
        reader.endObject()
        return f
    }

    private fun block(f: Fields): Block = with(f) {
        fun label() = text("label", 56)
        fun key() = text("key", 32).also {
            expect(it.matches(Regex("[a-z][a-z0-9_]*")), "Use lowercase keys such as cups_today.")
        }
        val result = when (text("type", 16)) {
            "stock" -> Block.Stock
            "text" -> Block.Label(text("text", 240))
            "clock" -> Block.Clock(label(), try { ZoneId.of(text("zone", 64)) }
                catch (_: java.time.DateTimeException) { throw PluginProblem("Use a time zone such as Europe/London.") })
            "check" -> Block.Check(label(), key())
            "counter" -> Block.Counter(label(), key(), number("max", 9999))
            "open" -> Block.Action(label(), text("target", 20).also {
                expect(it in setOf("timer","agent","saved","devices","calendar","music"), "Unknown Home Centre destination.")
            })
            "link" -> {
                val uri = try { URI(text("url", 1024)) } catch (_: java.net.URISyntaxException) { null }
                expect(uri != null && uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
                    uri.port in -1..65535, "Links must use HTTPS and have a valid host without credentials.")
                Block.Action(label(), uri!!.toASCIIString(), uri.host)
            }
            else -> throw PluginProblem("Unknown block type. Check the v1 plugin guide.")
        }
        finish()
        result
    }

    fun parse(source: String): Plugin {
        expect(source.toByteArray().size <= MAX_BYTES, "Plugin files must be 32 KiB or smaller.")
        try {
            val blocks = mutableListOf<Block>()
            val f = JsonReader(source.reader()).use {
                val fields = fields(it, blocks)
                expect(it.peek() == JsonToken.END_DOCUMENT, "Use one plugin per file.")
                fields
            }
            expect(blocks.isNotEmpty(), "A tile needs at least one block.")
            expect(Block.Stock !in blocks || blocks.size == 1, "Stock requires its own tile.")
            val keys = blocks.mapNotNull { when (it) {
                is Block.Counter -> it.key
                is Block.Check -> it.key
                else -> null
            } }
            expect(keys.distinct().size == keys.size, "Every state key must be unique.")
            f.number("api", 1)
            val id = f.text("id", 72)
            expect(pluginIdPattern.matches(id), "Use a lowercase ID such as family.my_tile.")
            val plugin = Plugin(id, f.text("name", 36), f.text("author", 60), f.number("version", 999999),
                f.text("description", 200), blocks, source)
            f.finish()
            return plugin
        } catch (e: PluginProblem) {
            throw e
        } catch (_: Exception) {
            throw PluginProblem("Invalid JSON. Check quotes, commas and the blocks array.")
        }
    }
}

internal class PluginLibrary(private val storage: Household, private val member: Member) {
    var installed by mutableStateOf(load())
        private set
    private val books = mutableMapOf<Pair<String,String>,StockBook>()
    fun stock(plugin: Plugin): StockBook {
        require(plugin.stock && find(plugin.id) == plugin)
        // Read the revision so an open stock tile updates when its list changes.
        storage.stockSharingRevision
        val owner = storage.stockOwner(member,plugin.id) ?: member
        return books.getOrPut(owner.id to plugin.id) { StockBook(storage,owner,plugin) }
    }
    private val values = mutableStateMapOf<String, Int>()

    private fun load(): List<Plugin> {
        val a = runCatching { JSONArray(storage.value(member, "plugins")) }.getOrNull() ?: return emptyList()
        return (0 until minOf(a.length(), MAX_PLUGINS)).mapNotNull {
            runCatching { PluginFormat.parse(a.getString(it)) }.getOrNull()
        }.distinctBy { it.id }
    }

    init {
        val data = runCatching { JSONObject(storage.value(member, "pluginValues")) }.getOrNull()
        data?.keys()?.forEach { values[it] = data.optInt(it) }
    }

    fun layout(): CardLayout {
        val saved = CardLayout.read(storage.value(member, "cards"))
        return saved.order.filter { it.pluginId != null && find(it.pluginId) == null }
            .fold(saved) { current, tile -> current.withTile(tile, false) }
    }

    fun find(id: String?) = installed.find { it.id == id }
    fun issue(plugin: Plugin): String? {
        val old = find(plugin.id)
        return when {
            old == null && installed.size >= MAX_PLUGINS -> "Remove a plugin before adding another. This profile has 24."
            old != null && old.version >= plugin.version -> "Version ${old.version} is installed. Increase version to update."
            else -> null
        }
    }

    private fun path(plugin: Plugin, block: Block) = plugin.id + "/" + when (block) {
        is Block.Check -> "check/${block.key}"
        is Block.Counter -> "count/${block.key}"
        else -> error("This block has no saved state")
    }

    fun value(plugin: Plugin, block: Block) = values[path(plugin,block)] ?: 0
    fun set(plugin: Plugin, block: Block, value: Int) {
        if (find(plugin.id) != plugin) return
        values[path(plugin,block)] = value.coerceIn(0, (block as? Block.Counter)?.max ?: 1)
        storage.value(member, "pluginValues", JSONObject(values.toMap()).toString())
    }

    fun install(plugin: Plugin, layout: CardLayout, show: Boolean): CardLayout {
        issue(plugin)?.let { throw PluginProblem(it) }
        return save(installed.filterNot { it.id == plugin.id } + plugin, layout.withTile(plugin.tile,show))
    }

    fun uninstall(plugin: Plugin, layout: CardLayout) =
        save(installed - plugin, layout.withTile(plugin.tile,false))

    private fun save(next: List<Plugin>, layout: CardLayout): CardLayout {
        installed.filter { it.stock && it !in next }.forEach { old ->
            if (next.none { it.stock && it.id == old.id }) {
                storage.useStock(member,old.id,null)
                storage.shareStock(member,old.id,false)
                StockBook(storage,member,old).clear()
            }
            books.keys.removeAll { it.second == old.id }
        }
        val keep = mutableMapOf<String,Int>()
        next.forEach { plugin ->
            plugin.blocks.forEach { block ->
                if (block is Block.Check || block is Block.Counter) {
                    val key = path(plugin,block)
                    values[key]?.let { keep[key] = it.coerceIn(0, (block as? Block.Counter)?.max ?: 1) }
                }
            }
        }
        storage.savePlugins(member, JSONArray(next.map { it.source }).toString(), JSONObject(keep).toString(), layout.encode())
        values.clear()
        values.putAll(keep)
        installed = next
        return layout
    }
}
