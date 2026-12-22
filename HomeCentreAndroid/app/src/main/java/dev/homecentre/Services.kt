package dev.homecentre

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

data class Device(val id: String, val label: String, val state: String) {
    val kind get() = id.substringBefore('.')
    val available get() = state !in setOf("unknown", "unavailable") || kind == "scene" && state == "unknown"
    val action get() = if (kind != "scene" && state == "on") "turn_off" else "turn_on"
}

interface HomePort {
    fun devices(): List<Device>
    fun activate(device: Device)
}

interface AgentPort {
    fun ask(prompt: String): String
}

fun validEndpoint(url: String) = runCatching {
    val uri = URI(url)
    uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null
}.getOrDefault(false)

private fun Account.request(path: String, data: JSONObject? = null): String {
    require(validEndpoint(endpoint))
    val connection = URI(endpoint.trimEnd('/') + path).toURL().openConnection() as HttpsURLConnection
    try {
        connection.apply {
            instanceFollowRedirects = false
            connectTimeout = 7000
            readTimeout = if (model.isBlank()) 12000 else 60000
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (data != null) {
                setRequestProperty("Content-Type", "application/json")
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write(data.toString().toByteArray()) }
            }
        }
        if (connection.responseCode !in 200..299) throw ServiceError("HTTP ${connection.responseCode} · Check the address and credentials.")
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
class ServiceError(message: String) : Exception(message)
fun Throwable.summary() = when (this) {
    is ServiceError -> message.orEmpty()
    is javax.net.ssl.SSLException -> "Secure connection failed. Check the certificate."
    is java.io.IOException -> "Couldn't reach the service. Check Wi-Fi and the address."
    else -> "Check the service settings and reconnect."
}

class HomeAssistant(private val account: Account) : HomePort {
    override fun devices(): List<Device> {
        val list = JSONArray(account.request("/api/states"))
        return buildList {
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val id = item.getString("entity_id")
                if (!id.matches(Regex("(light|switch|fan|scene)\\.[a-z0-9_]+"))) continue
                val name = item.optJSONObject("attributes")?.optString("friendly_name", id) ?: id
                add(Device(id, name, item.getString("state")))
            }
        }.sortedBy { it.label.lowercase() }
    }
    override fun activate(device: Device) {
        require(device.available && device.kind in setOf("light", "fan", "switch", "scene"))
        account.request("/api/services/${device.kind}/${device.action}", JSONObject().put("entity_id", device.id))
    }
}

class ChatAgent(private val account: Account) : AgentPort {
    override fun ask(prompt: String): String {
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
        val response = account.request("", JSONObject().put("model", account.model).put("messages", messages))
        return JSONObject(response).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
    }
}
