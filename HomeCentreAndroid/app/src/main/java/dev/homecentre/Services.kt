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

// All presets use the provider's OpenAI-compatible Chat Completions route.
internal enum class AgentPreset(val label: String, val endpoint: String, val defaultModel: String) {
    OPENAI("OpenAI", "https://api.openai.com/v1/chat/completions", "gpt-5-mini"),
    CLAUDE("Claude (Anthropic)", "https://api.anthropic.com/v1/chat/completions", "claude-haiku-4-5-20251001"),
    GEMINI("Gemini (Google)", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-flash-latest"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/chat/completions", "deepseek-flash"),
    MISTRAL("Mistral", "https://api.mistral.ai/v1/chat/completions", "mistral-small-latest"),
    GROQ("Groq", "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-20b"),
    CUSTOM("Custom", "", "")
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
    is RecipeVerification -> "The site requires verification. Open Import recipe to verify or paste the text."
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

internal data class ChatTurn(val question: String, val answer: String)

internal fun chatMessages(prompt: String, history: List<ChatTurn>, instructions: String? = null): JSONArray {
    val messages = JSONArray()
    fun add(role: String, text: String) {
        messages.put(JSONObject().put("role", role).put("content", text))
    }
    if (instructions != null) add("system", instructions)
    var remaining = 24000
    val recent = history.takeLast(8).asReversed().takeWhile {
        remaining -= it.question.length + it.answer.length
        remaining >= 0
    }
    for (turn in recent.asReversed()) {
        add("user", turn.question)
        add("assistant", turn.answer)
    }
    add("user", prompt)
    return messages
}

class ChatAgent(private val account: Account) : AgentPort {
    override fun ask(prompt: String) = chat(prompt, emptyList())

    internal fun chat(prompt: String, history: List<ChatTurn>, instructions: String? = null): String {
        val messages = chatMessages(prompt, history, instructions)
        val response = account.request("", JSONObject().put("model", account.model).put("messages", messages))
        val content = JSONObject(response).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").opt("content") as? String
        return content?.trim()?.takeIf { it.isNotEmpty() } ?: throw ServiceError("The agent returned no text. Try again.")
    }
}
