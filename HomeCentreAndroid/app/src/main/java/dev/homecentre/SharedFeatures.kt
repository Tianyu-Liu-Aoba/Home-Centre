package dev.homecentre

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp

@Composable internal fun SharedFeatures() {
    val h = hub
    val nav = cardActions
    val store = h.storage
    val member = h.member
    val revision = store.stockSharingRevision
    Shortcut(icons.AutoAwesome,"Agent connections",{ nav.open(Sheet.AGENT) })
    Shortcut(icons.Home,"Home Assistant connections",{ nav.open(Sheet.HOME) })
    Text("Stock lists",style = MaterialTheme.typography.titleMedium)
    val installed = h.plugins.installed.filter { it.stock }
    val offers = remember(member,revision) {
        store.members().filter { it.id != member.id }.flatMap { owner ->
            PluginLibrary(store,owner).installed.filter { it.stock && store.offersStock(owner,it.id) }
                .map { owner to it }
        }
    }
    if (installed.isEmpty() && offers.isEmpty()) {
        Text("Add a stock tile to share your list, or ask another profile to share theirs.")
    }
    if (installed.isNotEmpty()) {
        Text("Other profiles can view and edit a list you share.",style = MaterialTheme.typography.bodySmall)
        installed.forEach { plugin ->
            val owner = store.stockOwner(member,plugin.id)
            if (owner != null) {
                Text(plugin.name + " · Shared by " + owner.name)
                TextButton({ store.useStock(member,plugin.id,null) }) { Text("Use my own list") }
            } else Toggle("Share " + plugin.name,store.offersStock(member,plugin.id)) {
                store.shareStock(member,plugin.id,it)
            }
        }
    }
    val available = offers.filter { (owner,plugin) -> store.stockOwner(member,plugin.id) != owner }
    if (available.isNotEmpty()) {
        HorizontalDivider()
        Text("Available to join",style = MaterialTheme.typography.titleMedium)
        available.forEach { (owner,plugin) ->
            val local = h.plugins.find(plugin.id)
            val problem = when {
                store.offersStock(member,plugin.id) -> "Stop sharing your list before joining."
                local != null && !local.stock -> "A different plugin uses this tile."
                local == null -> h.plugins.issue(plugin)
                else -> null
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(plugin.name + " · " + owner.name)
                if (problem != null) Text(problem,style = MaterialTheme.typography.bodySmall)
                else OutlinedButton({
                    if (local == null) h.layout = h.plugins.install(plugin,h.layout,true)
                    else h.saveLayout(h.layout.withTile(local.tile,true))
                    store.useStock(member,plugin.id,owner)
                }) {
                    Text(if (local == null) "Join and add tile" else "Use shared list")
                }
            }
        }
    }
}
