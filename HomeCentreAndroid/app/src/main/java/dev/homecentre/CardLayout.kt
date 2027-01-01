package dev.homecentre

@ConsistentCopyVisibility
internal data class TileId private constructor(val name: String, val title: String) {
    val optional get() = this !in core
    val activity get() = LiveCard.entries.find { it.name == name }
    val pluginId get() = name.removePrefix("plugin:").takeIf { it != name }
    override fun toString() = name

    companion object {
        val CLOCK = TileId("CLOCK", "Clock")
        val AGENDA = TileId("AGENDA", "Calendar & weather")
        val MEDIA = TileId("MEDIA", "Media")
        val LIVE = TileId("LIVE", "Activity")
        val TIMER = TileId("TIMER", "Timer")
        val AGENT = TileId("AGENT", "Agent")
        val NOTICES = TileId("NOTICES", "Notifications")
        val DEVICES = TileId("DEVICES", "Smart devices")
        val SAVED = TileId("SAVED", "Recipes & notes")
        val WEATHER = TileId("WEATHER", "Weather")
        val RECIPES = TileId("RECIPES", "Recipes")
        val core = listOf(CLOCK, AGENDA, MEDIA, LIVE)
        val entries = core + listOf(TIMER, AGENT, NOTICES, DEVICES, SAVED, WEATHER, RECIPES)

        fun plugin(id: String): TileId {
            require(pluginIdPattern.matches(id))
            return TileId("plugin:$id", "Plugin")
        }

        fun valueOf(name: String) = if (name.startsWith("plugin:")) plugin(name.substringAfter(':'))
            else entries.first { it.name == name }
    }
}

// Keep the original height slots so existing built-ins and plugins retain their sizes.
private val extraHeightTiles = listOf(TileId.WEATHER,TileId.RECIPES)
private fun heightKeys(order: List<TileId>) = TileId.entries - extraHeightTiles.toSet() +
    order.filter { it.pluginId != null } + extraHeightTiles.filter { it in order }

// Zero means follow the adaptive layout. Wide sizes describe shared grid lines.
// Single-column heights are independent so rotating never destroys a layout.
internal data class CardLayout(
    val order: List<TileId> = TileId.core,
    val widths: List<Int> = listOf(0, 0),
    val top: Int = 0,
    val heights: Map<TileId, Int> = emptyMap(),
    val pins: Set<TileId> = emptySet(),
    val live: LiveCard? = null
) {
    fun withTile(tile: TileId, add: Boolean): CardLayout {
        if ((tile in order) == add) return this
        val next = if (add) order + tile else (order - tile).ifEmpty { listOf(TileId.core.first { it != tile }) }
        val count = (next.size + 1) / 2
        return copy(order = next, heights = heights - tile, pins = pins - tile,
            live = live.takeUnless { tile == TileId.LIVE }, widths = List(count) { widths.getOrElse(it) { 50 } })
    }

    fun swap(from: TileId, to: TileId) = copy(order = order.map {
        when (it) { from -> to; to -> from; else -> it }
    })

    fun pin(tile: TileId, current: LiveCard): CardLayout {
        val add = tile !in pins
        return copy(
            pins = if (add) pins + tile else pins - tile,
            live = if (tile == TileId.LIVE) current.takeIf { add } else live
        )
    }

    fun encode() = listOf(order.joinToString(","), widths.joinToString(","), top,
        heightKeys(order).joinToString(",") { (heights[it] ?: 0).toString() }, pins.joinToString(","), live?.name.orEmpty()).joinToString("|")

    companion object {
        fun read(text: String): CardLayout {
            if (text.isBlank()) return CardLayout()
            return runCatching {
                val parts = text.split('|')
                val order = parts[0].split(',').map(TileId::valueOf)
                require(order.size == order.distinct().size)
                fun sizes(index: Int, count: Int, range: IntRange) =
                    parts[index].split(',').map(String::toInt).also { list ->
                        require(list.size == count && list.all { it == 0 || it in range })
                    }
                val pins = parts[4].split(',').filter(String::isNotEmpty).map(TileId::valueOf).toSet()
                val live = parts[5].takeIf(String::isNotEmpty)?.let(LiveCard::valueOf)
                require((live != null) == (TileId.LIVE in pins))
                require(order.containsAll(pins))
                val heights = parts[3].split(',').size
                val keys = heightKeys(order)
                require(heights == 4 || heights == keys.size)
                CardLayout(order, sizes(1, (order.size+1)/2, 30..70), sizes(2, 1, 30..70).single(),
                    keys.zip(sizes(3, heights, 260..660)).toMap().filterValues { it > 0 }, pins, live)
            }.getOrDefault(CardLayout())
        }
    }
}
