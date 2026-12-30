package dev.homecentre

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

// One history per focused widget. A saved item belongs to its own screen so
// opening another item in a neighbouring widget cannot redirect an edit.
internal class CardPage(val sheet: Sheet? = null, val tab: Tab? = null,
    val clip: Clip? = null, val stock: Plugin? = null) {
    val cooking = if (sheet == Sheet.COOK) CookingProgress() else null
    // A recipe can outlive its settings panel. Never forward the previous
    // connection's conversation when a different agent takes over.
    private var recipeSession: Pair<Int, RecipeChatState>? = null
    fun recipeChat(revision: Int): RecipeChatState {
        recipeSession?.let { if (it.first == revision) return it.second }
        return RecipeChatState().also { recipeSession = revision to it }
    }
    val title get() = when {
        sheet == Sheet.COOK -> clip?.title.orEmpty()
        sheet != null -> sheet.heading().first
        tab == Tab.DEVICES -> "Smart devices"
        tab == Tab.SETTINGS -> "Notifications"
        else -> tab?.title.orEmpty()
    }
}

internal class CardActions(private val h: Hub, val holder: SaveableStateHolder? = null) {
    val inline get() = holder != null
    private val history = mutableStateListOf<CardPage>()
    val current get() = history.lastOrNull()
    val depth get() = history.size
    val selection get() = if (inline) current?.clip else h.selection

    fun open(sheet: Sheet, clip: Clip? = null) {
        if (inline) history.add(CardPage(sheet = sheet,clip = clip))
        else {
            if (sheet in listOf(Sheet.CLIP,Sheet.READ,Sheet.COOK,Sheet.RECIPE)) h.selection = clip
            h.sheet = sheet
        }
    }

    fun open(tab: Tab) {
        if (inline) history.add(CardPage(tab = tab))
        else if (tab == Tab.DEVICES) h.showDevices = true
        else h.tab = tab
    }

    fun stock(plugin: Plugin) {
        if (inline) history.add(CardPage(tab = Tab.STOCK,stock = plugin)) else h.openStock(plugin)
    }

    fun back() {
        if (!inline) h.sheet = null
        else if (history.isNotEmpty()) {
            holder?.removeState(depth)
            history.removeAt(history.lastIndex)
        }
    }

    fun save(items: List<Clip>) {
        if (!inline) return h.save(items)
        h.storeClips(items)
        while (current?.sheet in listOf(Sheet.CLIP,Sheet.READ)) back()
    }

    fun saveAndCook(clip: Clip) {
        h.storeClips(listOf(clip) + h.clips.filterNot { it.id == clip.id })
        if (inline) {
            while (current?.sheet in listOf(Sheet.READ,Sheet.RECIPE,Sheet.FIND)) back()
        }
        open(Sheet.COOK,clip)
    }
}

internal val LocalCardActions = compositionLocalOf<CardActions?> { null }
internal val cardActions: CardActions @Composable get() {
    val h = hub
    return LocalCardActions.current ?: remember(h) { CardActions(h) }
}

@Composable internal fun CardScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp,vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),content = content)
}

@Composable internal fun CardBody(actions: CardActions, collapse: (() -> Unit)? = null, home: @Composable () -> Unit) {
    val h = hub
    val page = actions.current
    val depth = actions.depth
    BackHandler(page != null && !LocalFullWidget.current && h.sheet == null && !h.pluginDialog) { actions.back() }
    // Retain the preceding page's scroll position and any unsent form entries.
    requireNotNull(actions.holder).SaveableStateProvider(depth) {
        if (page == null) home()
        else Box(Modifier.fillMaxSize().testTag("card-${page.sheet ?: page.tab}")) {
            when {
                page.sheet == Sheet.COOK -> page.clip?.recipe?.let { CookingView(it,actions::back,collapse,page.cooking) }
                page.sheet != null -> CardScroll { SheetContent(page.sheet) }
                page.tab == Tab.SAVED -> SavedTile()
                page.tab == Tab.DEVICES -> SmartPage(showHeading = false)
                page.tab == Tab.SETTINGS -> CardScroll { NoticeOptions() }
                page.tab == Tab.AGENT -> CardScroll { Agent() }
                page.tab == Tab.MARKET -> CardScroll { Marketplace() }
                page.stock != null -> CardScroll { StockPage(h.plugins.stock(page.stock)) }
            }
        }
    }
}
