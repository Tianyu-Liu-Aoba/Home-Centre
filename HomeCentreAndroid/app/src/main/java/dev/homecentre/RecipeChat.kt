package dev.homecentre

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

internal const val RECIPE_PROMPT = """You are a recipe assistant. Help the user choose a dish and refine it in conversation.
Use their language, respect restrictions and quantities, and ask a brief question if clarification is needed.
Keep an existing recipe in its original language, including its name, quantities, ingredients and steps.
Return only JSON: {"message":"brief reply","keywords":["dish","ingredient"],"recipe":{"name":"dish","details":"servings and time","ingredients":["quantity and ingredient"],"steps":["one complete instruction"],"uses":[[0]]}}.
Give up to three short search keywords for matching saved recipes locally. Only include desired foods, never excluded ones.
When proposing or changing a dish include the full revised recipe. For a question or advice alone omit recipe.
Each uses array lists zero-based ingredient indices for one step. Do not include links or claim to have searched the web."""

internal data class RecipeAnswer(val message: String, val recipe: Recipe?, val keywords: List<String> = emptyList())

internal fun RecipeAnswer.savedMatches(clips: List<Clip>): List<Clip> {
    val terms = keywords.ifEmpty { listOfNotNull(recipe?.name) }
    return clips.mapNotNull { clip ->
        val saved = clip.recipe ?: return@mapNotNull null
        val score = terms.sumOf { term ->
            when {
                saved.name.contains(term, true) -> 2
                saved.ingredients.any { it.contains(term, true) } -> 1
                else -> 0
            }.toInt()
        }
        if (score == 0) null else clip to score
    }.sortedByDescending { it.second }.take(3).map { it.first }
}

internal fun recipeAnswer(raw: String): RecipeAnswer {
    if (raw.length > 24000) throw ServiceError("That reply is too long. Ask for a shorter recipe.")
    val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    if (!text.startsWith("{")) {
        val recipe = runCatching { prepareRecipe(text, null, null) }.getOrNull()
        return RecipeAnswer(if (recipe == null) text else recipe.name, recipe)
    }
    try {
        val data = JSONObject(text)
        val message = (data.opt("message") as? String).orEmpty().trim()
        val keywords = data.optJSONArray("keywords")?.let { words ->
            (0 until minOf(3, words.length())).mapNotNull {
                (words.opt(it) as? String)?.trim()?.takeIf { term -> term.length in 2..60 }
            }.distinct()
        }.orEmpty()
        val item = data.optJSONObject("recipe") ?: data.takeIf { it.has("ingredients") }
        if (item == null && message.isNotBlank()) return RecipeAnswer(message, null, keywords)
        requireNotNull(item)
        require((item.opt("name") as? String)?.isNotBlank() == true)
        for (key in listOf("ingredients","steps")) {
            val lines = item.getJSONArray(key)
            require(lines.length() in 1..150)
            require((0 until lines.length()).all { (lines.opt(it) as? String)?.isNotBlank() == true })
        }
        val recipe = Recipe.read(item)
        return RecipeAnswer(message.ifBlank { recipe.name }, recipe, keywords)
    } catch (_: Exception) {
        throw ServiceError("The agent returned an incomplete recipe. Ask for a full ingredient list and method.")
    }
}

internal fun Recipe.suggestionClip(): Clip {
    val info = listOf("AI suggestion", details).filter { it.isNotBlank() }.joinToString(" · ")
    val body = listOf(name, "Ingredients", ingredients.joinToString("\n"), "Method", steps.joinToString("\n")).joinToString("\n")
    return Clip(name, body, recipe = copy(details = info))
}

@Composable internal fun RecipeConversation(chat: RecipeChatState) {
    val h = hub
    val nav = cardActions
    val user = h.member
    val connected = remember(user, h.agentRevision) { h.storage.connected(user, Provider.AGENT) }
    if (!connected) {
        Text("Connect your agent to find a recipe by ingredients, time or dietary preferences.")
        Button({ nav.open(Sheet.AGENT) }) { Text("Connect agent") }
        return
    }
    key(user, h.agentRevision) {
        RecipeConversationContent(chat = chat, ask = { question, history ->
            withContext(Dispatchers.IO) {
                val account = requireNotNull(h.accounts.account(user, Provider.AGENT))
                ChatAgent(account).chat(question, history, RECIPE_PROMPT)
            }
        }, save = { recipe ->
            if (h.member == user) nav.saveAndCook(recipe.suggestionClip())
        }, matches = { answer ->
            val suggestion = answer.keywords.joinToString(" ").ifBlank { answer.recipe?.name.orEmpty() }
            if (suggestion.isNotBlank()) key(answer) {
                var search by remember { mutableStateOf(false) }
                TextButton({ search = !search }) {
                    Text(if (search) "Hide recipe search" else "Find published recipes")
                }
                if (search) FoodSearch(suggestion)
            }
            val results = remember(answer, h.clips) { answer.savedMatches(h.clips) }
            if (results.isNotEmpty()) {
                Text("Related saved recipes", fontWeight = FontWeight.SemiBold)
                results.forEach { clip ->
                    OutlinedButton({ nav.open(Sheet.READ, clip) }) {
                        Icon(icons.Bookmark, null)
                        Spacer(Modifier.width(8.dp))
                        Text(clip.title)
                    }
                }
            }
        })
    }
}

internal data class RecipeExchange(val turn: ChatTurn, val answer: RecipeAnswer)

internal class RecipeChatState {
    val question = mutableStateOf("")
    val exchanges = mutableStateOf(emptyList<RecipeExchange>())
}

@Composable internal fun RecipeConversationContent(
    ask: suspend (String, List<ChatTurn>) -> String,
    save: (Recipe) -> Unit,
    matches: @Composable (RecipeAnswer) -> Unit = {},
    chat: RecipeChatState = remember { RecipeChatState() }
) {
    val scope = rememberCoroutineScope()
    var question by chat.question
    var exchanges by chat.exchanges
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    if (exchanges.isEmpty()) {
        Text("Tell your agent what you have, how much time you have or who’s eating. You can ask for changes before saving.")
    }
    OutlinedTextField(question, { question = it.take(2000) }, Modifier.fillMaxWidth(),
        label = { Text(if (exchanges.isEmpty()) "What would you like to cook?" else "Ask a follow-up") },
        placeholder = { Text("A 20-minute dinner with mushrooms") },
        trailingIcon = { VoiceInput("What would you like to cook?", !busy) {
            question = (question.trimEnd() + " " + it).trim().take(2000)
        } }, enabled = !busy, minLines = 2, maxLines = 4)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button({
            val input = question.trim()
            busy = true
            error = ""
            scope.launch {
                try {
                    val raw = ask(input, exchanges.map { it.turn })
                    val result = RecipeExchange(ChatTurn(input, raw), recipeAnswer(raw))
                    exchanges = (exchanges + result).takeLast(8)
                    question = ""
                } catch (e: Exception) {
                    ensureActive()
                    error = e.summary()
                } finally { busy = false }
            }
        }, enabled = !busy && question.isNotBlank()) { Text("Send") }
        if (!busy && exchanges.isNotEmpty()) TextButton({
            question = ""
            error = ""
            exchanges = emptyList()
        }) { Text("New chat") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error.isNotBlank()) Text(error, color = colors.error)
    exchanges.asReversed().forEachIndexed { index, exchange ->
        HorizontalDivider()
        Text(exchange.turn.question, fontWeight = FontWeight.SemiBold)
        SelectionContainer { Text(exchange.answer.message) }
        if (index == 0) matches(exchange.answer)
        val recipe = exchange.answer.recipe ?: return@forEachIndexed
        var expanded by remember(exchange) { mutableStateOf(index == 0) }
        OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(recipe.name, Modifier.weight(1f))
            Icon(if (expanded) icons.ExpandLess else icons.ExpandMore, if (expanded) "Collapse recipe" else "Review recipe")
        }
        if (expanded) {
            if (recipe.details.isNotBlank()) Text(recipe.details)
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ingredients", fontWeight = FontWeight.Bold)
                    Text(recipe.ingredients.joinToString("\n") { "•  " + it })
                    Text("Method", fontWeight = FontWeight.Bold)
                    recipe.steps.forEachIndexed { i, line -> Text("${i+1}.  $line") }
                }
            }
            Text("AI suggestion · Check ingredients, quantities and cooking instructions before saving.",
                style = MaterialTheme.typography.bodySmall)
            Button({ save(recipe) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Save and cook") }
        }
    }
}
