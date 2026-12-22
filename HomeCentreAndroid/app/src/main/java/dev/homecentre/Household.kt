package dev.homecentre

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
data class Clip(val title: String, val body: String, val id: String = UUID.randomUUID().toString())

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
class Household(context: Context) : ProfilePort, AccountPort {
    private val prefs = context.getSharedPreferences("household", Context.MODE_PRIVATE)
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
        if (active().id == id) edit.putString("current", others.first().id)
        edit.apply()
    }
    fun clips(m: Member): List<Clip> {
        val items = JSONArray(prefs.getString("${m.id}/clips", "[]"))
        return List(items.length()) {
            val o = items.getJSONObject(it)
            Clip(o.getString("title"), o.getString("body"), o.getString("id"))
        }
    }
    fun store(m: Member, items: List<Clip>) {
        val data = JSONArray()
        items.forEach { data.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)) }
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
    fun connected(m: Member, p: Provider) = prefs.contains("${m.id}/$p")
    private fun key(): SecretKey {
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
        if (value == null) {
            prefs.edit().remove(slot).apply()
            return
        }
        val data = JSONObject().put("url", value.endpoint).put("token", value.token).put("model", value.model)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(slot.toByteArray())
        val bytes = cipher.iv + cipher.doFinal(data.toString().toByteArray())
        prefs.edit().putString(slot, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
    override fun account(member: Member, provider: Provider): Account? {
        val slot = "${member.id}/$provider"
        val bytes = Base64.decode(prefs.getString(slot, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(slot.toByteArray())
        val data = JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        return Account(data.getString("url"), data.getString("token"), data.getString("model"))
    }
}
