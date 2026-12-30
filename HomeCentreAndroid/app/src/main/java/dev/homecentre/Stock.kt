package dev.homecentre

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class Supply(
    val name: String, val count: Int, val threshold: Int, val alerts: Boolean = true,
    val id: String = UUID.randomUUID().toString()
) {
    init {
        require(name.isNotBlank() && name.length <= 48)
        require(count in 0..99999 && threshold in 0..99998)
    }
    val low get() = count <= threshold
    val needsAlert get() = alerts && low
    fun json() = JSONObject().put("id",id).put("name",name).put("count",count)
        .put("threshold",threshold).put("alerts",alerts)
}

internal class StockBook(
    private val storage: Household, private val member: Member, val plugin: Plugin
) {
    private val key = "stock/${plugin.id}"
    private val notifier = StockAlerts(storage.context, member, plugin)
    var items by mutableStateOf(load())
        private set

    private fun load(): List<Supply> {
        val data = runCatching { JSONArray(storage.value(member,key)) }.getOrNull() ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            runCatching {
                val o = data.getJSONObject(i)
                Supply(o.getString("name"),o.getInt("count"),o.getInt("threshold"),
                    o.getBoolean("alerts"),o.getString("id"))
            }.getOrNull()
        }
    }

    private fun persist(next: List<Supply>) {
        storage.value(member,key,JSONArray(next.map { it.json() }).toString())
        items = next
    }

    fun save(item: Supply) {
        val old = items.find { it.id == item.id }
        require(items.none { it.id != item.id && it.name.equals(item.name, true) })
        persist(if (old == null) items + item else items.map { if (it.id == item.id) item else it })
        notifier.changed(old,item)
    }

    fun adjust(id: String, amount: Int) {
        val item = items.find { it.id == id } ?: return
        save(item.copy(count = (item.count + amount).coerceIn(0,99999)))
    }

    fun remove(item: Supply) {
        persist(items.filterNot { it.id == item.id })
        notifier.cancel(item)
    }

    fun clear() {
        items.forEach(notifier::cancel)
        persist(emptyList())
    }

    fun notificationsEnabled() = notifier.enabled()
    fun notifyCurrent() = items.filter { it.needsAlert }.forEach { notifier.changed(null,it) }
}

internal const val STOCK_CHANNEL = "household_stock"
internal const val STOCK_ACTION = "dev.homecentre.SHOW_STOCK"

private class StockAlerts(private val ctx: Context, private val member: Member, private val plugin: Plugin) {
    private val manager = ctx.getSystemService(NotificationManager::class.java)
    private fun tag(item: Supply) = "stock/${member.id}/${plugin.id}/${item.id}"

    fun enabled(): Boolean {
        manager.createNotificationChannel(NotificationChannel(STOCK_CHANNEL,"Low stock",NotificationManager.IMPORTANCE_DEFAULT))
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(STOCK_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun cancel(item: Supply) = manager.cancel(tag(item), 1)

    fun changed(old: Supply?, item: Supply) {
        if (!item.needsAlert) {
            if (old?.needsAlert == true) cancel(item)
            return
        }
        if (!enabled()) return
        // Keep an existing notification accurate without reviving a dismissed alert.
        if (old?.needsAlert == true && manager.activeNotifications.none { it.tag == tag(item) }) return
        val intent = Intent(ctx,MainActivity::class.java).setAction(STOCK_ACTION)
            .setData(Uri.Builder().scheme("homecentre").authority("stock")
                .appendPath(member.id).appendPath(plugin.id).build())
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(ctx,0,intent,PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(ctx,STOCK_CHANNEL).setSmallIcon(R.drawable.ic_stock)
            .setContentTitle(if (item.count == 0) "Out of stock · ${item.name}" else "Low stock · ${item.name}")
            .setContentText("${item.count} remaining · Alert at ${item.threshold} · ${member.name}")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
            .setOnlyAlertOnce(true).setAutoCancel(true).build()
        try { manager.notify(tag(item),1,notice) } catch (_: SecurityException) {
            // Permission can change between the check and posting. The tile still shows low stock.
        }
    }
}
