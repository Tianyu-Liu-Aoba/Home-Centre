package dev.homecentre

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Member(val id: String, val name: String)
enum class Provider { HOME, AGENT, MUSIC }
data class Account(val endpoint: String, val token: String, val model: String = "")
data class Clip(val title: String, val body: String, val id: String = UUID.randomUUID().toString(), val recipe: Recipe? = null)

interface ProfilePort {
    fun members(): List<Member>
    fun active(): Member
    fun select(id: String)
    fun save(member: Member)
    fun remove(id: String)
}

interface AccountPort {
    fun account(member: Member, provider: Provider): Account?
    fun bind(member: Member, provider: Provider, value: Account?)
}

// Profiles personalise one shared Android login. Use Android users for access isolation.
class Household(internal val context: Context) : ProfilePort, AccountPort {
    private val prefs = context.getSharedPreferences("household", Context.MODE_PRIVATE)
    internal var stockSharingRevision by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    internal var autoFaceSwitch: Boolean
        get() = prefs.getBoolean("autoFaceSwitch", false)
        set(value) { prefs.edit().putBoolean("autoFaceSwitch", value).apply() }
    internal var faceCheckMode: FaceCheckMode
        get() = FaceCheckMode.entries.find { it.name == prefs.getString("faceCheckMode", null) }
            ?: FaceCheckMode.FAST
        set(value) { prefs.edit().putString("faceCheckMode", value.name).apply() }
    override fun members(): List<Member> {
        val data = JSONObject(prefs.getString("members", null) ?: """{"shared":"Household"}""")
        return data.keys().asSequence().map { Member(it, data.getString(it)) }.toList()
    }
    override fun active() = members().let { all ->
        all.find { it.id == prefs.getString("current", "") } ?: all.first()
    }
    override fun select(id: String) {
        require(members().any { it.id == id })
        prefs.edit().putString("current", id).apply()
    }
    override fun save(member: Member) {
        require(member.name.isNotBlank())
        val data = JSONObject(members().associate { it.id to it.name })
        data.put(member.id, member.name.trim())
        prefs.edit().putString("members", data.toString()).apply()
    }
    override fun remove(id: String) {
        val others = members().filterNot { it.id == id }
        require(others.isNotEmpty())
        val edit = prefs.edit().putString("members", JSONObject(others.associate { it.id to it.name }).toString())
        prefs.all.keys.filter { it.startsWith("$id/") }.forEach { edit.remove(it) }
        Provider.entries.forEach { unlinkFollowers(edit, id, it) }
        unlinkStock(edit,id)
        if (others.none(::hasFace)) edit.remove("autoFaceSwitch").remove("faceCheckMode")
        if (active().id == id) edit.putString("current", others.first().id)
        edit.apply()
        stockSharingRevision++
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag?.startsWith("stock/$id/") == true }
            .forEach { manager.cancel(it.tag,it.id) }
        calendarFiles(id).listFiles()?.filter { it.name.endsWith(".feed") }?.forEach { android.util.AtomicFile(it).delete() }
        calendarFiles(id).delete()
        lyricFiles(id).listFiles()?.filter { it.name.contains(".lyrics") }?.forEach { it.delete() }
        lyricFiles(id).delete()
    }
    internal fun lyricFiles(id: String): java.io.File {
        require(id.matches(Regex("[a-zA-Z0-9-]+")))
        return java.io.File(context.filesDir,"lyrics-$id")
    }
    fun calendarFiles(id: String): java.io.File {
        require(id.matches(Regex("[a-zA-Z0-9-]+")))
        return java.io.File(context.filesDir,"calendars-$id")
    }
    fun clips(m: Member): List<Clip> {
        val items = JSONArray(prefs.getString("${m.id}/clips", "[]"))
        return List(items.length()) {
            val o = items.getJSONObject(it)
            val body = o.getString("body")
            val title = o.getString("title")
            val recipe = o.optJSONObject("recipe")?.let { runCatching { Recipe.read(it) }.getOrNull() }
            val id = o.getString("id")
            if (recipe != null && (!recipeContentLine(recipe.name) || isRecipeAttribution(recipe.name))) {
                val customTitle = title.takeIf { it != recipe.name }?.let(::recipeTitle)
                val recovered = customTitle ?: copiedRecipeTitle(body.lines())
                if (recovered != null) return@List Clip(recovered, body, id, recipe.copy(name = recovered))
            }
            Clip(title, body, id, recipe)
        }
    }
    fun store(m: Member, items: List<Clip>) {
        val data = JSONArray()
        items.forEach { data.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)
            .put("recipe", it.recipe?.json())) }
        prefs.edit().putString("${m.id}/clips", data.toString()).apply()
    }
    fun setting(m: Member, key: String) = prefs.getBoolean("${m.id}/$key", false)
    fun setting(m: Member, key: String, value: Boolean) {
        prefs.edit().putBoolean("${m.id}/$key", value).apply()
    }
    fun value(m: Member, key: String) = prefs.getString("${m.id}/$key", "").orEmpty()
    fun value(m: Member, key: String, value: String) {
        prefs.edit().putString("${m.id}/$key", value).apply()
    }
    internal fun savePlugins(m: Member, plugins: String, values: String, cards: String) {
        prefs.edit().putString("${m.id}/plugins", plugins)
            .putString("${m.id}/pluginValues", values)
            .putString("${m.id}/cards", cards).apply()
    }

    private fun stockOffer(id: String, plugin: String) = "$id/stockOffer/$plugin"
    private fun stockSource(id: String, plugin: String) = "$id/stockSource/$plugin"

    internal fun offersStock(member: Member, plugin: String): Boolean =
        prefs.getBoolean(stockOffer(member.id,plugin),false)

    internal fun stockOwner(member: Member, plugin: String): Member? {
        val id = prefs.getString(stockSource(member.id,plugin),null) ?: return null
        return members().find { it.id == id && offersStock(it,plugin) }
    }

    private fun unlinkStock(edit: android.content.SharedPreferences.Editor, owner: String, plugin: String? = null) {
        prefs.all.forEach { (key,value) ->
            if (value == owner && "/stockSource/" in key && (plugin == null || key.endsWith("/$plugin"))) {
                edit.remove(key)
            }
        }
    }

    internal fun shareStock(member: Member, plugin: String, enabled: Boolean) {
        if (enabled) require(member in members() && stockOwner(member,plugin) == null)
        val edit = prefs.edit()
        if (enabled) edit.putBoolean(stockOffer(member.id,plugin),true)
        else {
            edit.remove(stockOffer(member.id,plugin))
            unlinkStock(edit,member.id,plugin)
        }
        edit.apply()
        stockSharingRevision++
    }

    internal fun useStock(member: Member, plugin: String, owner: Member?) {
        if (owner != null) {
            val household = members()
            require(member in household && owner != member && owner in household &&
                offersStock(owner,plugin) && !offersStock(member,plugin))
        }
        prefs.edit().putString(stockSource(member.id,plugin),owner?.id).apply()
        stockSharingRevision++
    }

    // Keep secrets in their original Keystore-backed slots. A borrower stores only
    // an owner ID, leaving any previous personal connection intact.
    private fun ownerKey(id: String, p: Provider) = "$id/owner/$p"
    private fun sharingKey(id: String, p: Provider) = "$id/sharing/$p"
    internal fun hasPersonal(m: Member, p: Provider) = prefs.contains("${m.id}/$p")
    internal fun sharing(m: Member, p: Provider) = p != Provider.MUSIC &&
        prefs.getBoolean(sharingKey(m.id, p), false) && hasPersonal(m, p) &&
        !prefs.contains(ownerKey(m.id, p))

    internal fun sharedOwner(m: Member, p: Provider): Member? {
        val id = prefs.getString(ownerKey(m.id, p), null) ?: return null
        return members().find { it.id == id && it.id != m.id && sharing(it, p) }
    }

    private fun unlinkFollowers(edit: android.content.SharedPreferences.Editor, id: String, p: Provider) {
        members().forEach {
            val key = ownerKey(it.id, p)
            if (prefs.getString(key, null) == id) edit.remove(key)
        }
    }

    internal fun setSharing(m: Member, p: Provider, enabled: Boolean) {
        require(p != Provider.MUSIC && m in members() && hasPersonal(m, p))
        require(!prefs.contains(ownerKey(m.id, p)))
        val edit = prefs.edit()
        if (enabled) edit.putBoolean(sharingKey(m.id, p), true)
        else {
            edit.remove(sharingKey(m.id, p))
            unlinkFollowers(edit, m.id, p)
        }
        edit.apply()
    }

    internal fun useShared(m: Member, p: Provider, owner: Member?) {
        require(p != Provider.MUSIC && m in members() && !sharing(m, p))
        if (owner != null) require(owner in members() && owner.id != m.id && sharing(owner, p))
        prefs.edit().putString(ownerKey(m.id, p), owner?.id).apply()
    }

    private fun accountSlot(m: Member, p: Provider): String? {
        if (!prefs.contains(ownerKey(m.id, p))) return "${m.id}/$p"
        val owner = sharedOwner(m, p) ?: return null
        return "${owner.id}/$p"
    }

    fun connected(m: Member, p: Provider) = accountSlot(m, p)?.let(prefs::contains) == true
    // Version the template with its embedding model. Profile deletion clears this slot too.
    private fun faceSlot(m: Member) = "${m.id}/sface-2021dec"
    internal fun hasFace(m: Member) = prefs.contains(faceSlot(m))
    internal fun forgetFace(m: Member) {
        val change = prefs.edit().remove(faceSlot(m))
        if (members().none { it != m && hasFace(it) }) change.remove("autoFaceSwitch").remove("faceCheckMode")
        change.apply()
    }
    internal fun saveFace(m: Member, face: FaceVector) {
        require(m in members())
        val slot = faceSlot(m)
        val bytes = encrypt(slot, face.encode())
        prefs.edit().putString(slot, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
    internal fun enrolledFaces() = members().filter(::hasFace).associateWith { m ->
        val slot = faceSlot(m)
        val bytes = Base64.decode(requireNotNull(prefs.getString(slot, null)), Base64.NO_WRAP)
        FaceVector.decode(decrypt(slot, bytes))
    }
    @Synchronized private fun key(): SecretKey {
        val alias = "homecentre.accounts"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    override fun bind(member: Member, provider: Provider, value: Account?) {
        val slot = "${member.id}/$provider"
        val source = ownerKey(member.id, provider)
        val edit = prefs.edit().remove(source)
        if (value == null) {
            if (prefs.contains(source)) {
                edit.apply()
                return
            }
            unlinkFollowers(edit, member.id, provider)
            edit.remove(slot).remove(sharingKey(member.id, provider)).apply()
            return
        }
        val data = JSONObject().put("url", value.endpoint).put("token", value.token).put("model", value.model)
        edit.putString(slot, Base64.encodeToString(encrypt(slot,data.toString()), Base64.NO_WRAP)).apply()
    }
    fun encrypt(slot: String, text: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(slot.toByteArray())
        return cipher.iv + cipher.doFinal(text.toByteArray())
    }
    fun decrypt(slot: String, bytes: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(slot.toByteArray())
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
    override fun account(member: Member, provider: Provider): Account? {
        val slot = accountSlot(member, provider) ?: return null
        val bytes = Base64.decode(prefs.getString(slot, null) ?: return null, Base64.NO_WRAP)
        val data = JSONObject(decrypt(slot, bytes))
        return Account(data.getString("url"), data.getString("token"), data.getString("model"))
    }
}
