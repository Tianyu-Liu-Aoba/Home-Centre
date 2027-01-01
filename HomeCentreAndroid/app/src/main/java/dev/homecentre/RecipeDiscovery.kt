package dev.homecentre

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder

@Composable internal fun SavedItemsTile(recipesOnly: Boolean = false) {
    val nav = cardActions
    val h = hub
    val recipes = remember(h.clips,recipesOnly) { if (recipesOnly) h.clips.filter { it.recipe != null } else h.clips }
    val inset = if (nav.inline) 14.dp else 22.dp
    val showHeading = recipesOnly && !nav.inline && !LocalFullWidget.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = inset),contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeading) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Emblem(icons.RestaurantMenu,36.dp,mint,ink)
                Text("Recipes",fontFamily = headingFamily,style = MaterialTheme.typography.titleLarge,color = frost)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ nav.open(Sheet.FIND) },contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = mint,contentColor = ink)) { Text("Find recipes") }
                FilledTonalButton({ nav.open(Sheet.RECIPE) },contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = mint.copy(.18f),contentColor = frost)) {
                    Text("Import recipe")
                }
                if (!recipesOnly) IconButton({ nav.open(Sheet.CLIP) }) { Icon(icons.Add,"Add item") }
            }
        }
        items(recipes,key = { it.id }) { clip ->
            Row(Modifier.fillMaxWidth().background(mint.copy(.105f),round)
                .widgetSurface { nav.open(Sheet.READ,clip) }.padding(start = 16.dp,end = 6.dp)
                .heightIn(min = 52.dp),verticalAlignment = Alignment.CenterVertically) {
                Text(clip.title,Modifier.weight(1f),maxLines = 2,overflow = TextOverflow.Ellipsis)
                if (clip.recipe != null) IconButton({ nav.open(Sheet.COOK,clip) }) {
                    Icon(icons.RestaurantMenu,"Cook " + clip.title,tint = mint)
                }
            }
        }
        if (recipes.isEmpty()) item {
            Text(if (recipesOnly) "No recipes saved yet." else "Find a recipe or import a link, photo, PDF, HTML or MHT file.",
                color = frost.copy(.78f))
        }
        if (!recipesOnly) item { TextButton({ nav.open(Sheet.PAIR) }) { Text("Send from phone") } }
    }
}

internal enum class RecipeSite(val label: String, val origin: String, val search: String, val path: Regex) {
    TIN("RecipeTin Eats", "https://www.recipetineats.com", "/?s=", Regex("/[a-zA-Z0-9_-]+/")),
    GOOD("Good Food", "https://www.bbcgoodfood.com", "/search?q=", Regex("/recipes/[a-zA-Z0-9_-]+/?")),
    BBC("BBC Food", "https://www.bbc.co.uk", "/food/search?q=", Regex("/food/recipes/[a-zA-Z0-9_-]+/?"))
}

internal data class FoodResult(val name: String, val link: String, val site: RecipeSite = RecipeSite.BBC)

internal fun foodResults(html: String, site: RecipeSite = RecipeSite.BBC): List<FoodResult> {
    val selector = if (site == RecipeSite.TIN) "main article .entry-title a[href]" else "a[href]"
    return Jsoup.parse(html).select(selector).asSequence().mapNotNull { anchor ->
        val url = runCatching { URI(site.origin).resolve(anchor.attr("href")) }.getOrNull() ?: return@mapNotNull null
        if (url.scheme != "https" || url.rawAuthority != site.origin.removePrefix("https://")) return@mapNotNull null
        if (!site.path.matches(url.rawPath)) return@mapNotNull null
        val title = if (site == RecipeSite.TIN) anchor.text() else anchor.selectFirst(".promo__title, h3, h2")?.text()
        if (title.isNullOrBlank()) return@mapNotNull null
        FoodResult(title, site.origin + url.rawPath, site)
    }.distinctBy { it.link }.take(8).toList()
}

// Interleave sites so that one long list doesn't bury the other results.
internal suspend fun searchRecipes(query: String, sites: List<RecipeSite>, load: (String) -> String = ::recipePage) =
    coroutineScope {
        val words = URLEncoder.encode(query.trim(), "UTF-8")
        val groups = sites.map { site ->
            async(Dispatchers.IO) {
                try { foodResults(load(site.origin + site.search + words), site) }
                catch (e: Exception) { ensureActive(); null }
            }
        }.awaitAll().filterNotNull()
        if (groups.isEmpty()) throw ServiceError("Couldn’t reach the recipe sites. Check your connection or try the browser.")
        (0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i -> groups.mapNotNull { it.getOrNull(i) } }
    }

@Composable internal fun RecipeFinder() {
    val h = hub
    val chat = cardActions.current?.recipeChat(h.agentRevision) ?: remember(h.member, h.agentRevision) { RecipeChatState() }
    var web by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilterChip(!web,{ web = false },{ Text("Ask agent") })
        FilterChip(web,{ web = true },{ Text("Search sites") })
    }
    if (web) FoodSearch() else RecipeConversation(chat)
}

@Composable internal fun FoodSearch(suggestion: String = "") {
    val h = hub
    val user = h.member
    val nav = cardActions
    val scope = rememberCoroutineScope()
    val ctx = activity
    var site by rememberSaveable { mutableStateOf<RecipeSite?>(null) }
    var query by rememberSaveable(suggestion) { mutableStateOf(suggestion) }
    var results by remember { mutableStateOf(emptyList<FoodResult>()) }
    var preview by remember { mutableStateOf<Clip?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun request(work: suspend () -> Unit) {
        loading = true
        error = ""
        scope.launch {
            try { work() }
            catch (e: Exception) { ensureActive(); error = e.summary() }
            finally { loading = false }
        }
    }
    val candidate = preview
    if (candidate != null) {
        val recipe = requireNotNull(candidate.recipe)
        TextButton({ preview = null }) { Text("Back to results") }
        Text(recipe.name,fontWeight = FontWeight.Bold)
        Text(listOf(URI(candidate.body).host, recipe.details,recipe.steps.size.toString() + " steps").filter { it.isNotBlank() }.joinToString(" · "))
        TextButton({ ctx.open(candidate.body) }) { Text("Open original") }
        Text(recipe.ingredients.joinToString("\n") { "•  " + it })
        recipe.steps.forEachIndexed { i, line -> Text((i+1).toString() + ".  " + line) }
        Button({ if (h.member == user) nav.saveAndCook(candidate) },Modifier.fillMaxWidth()) { Text("Save and cook") }
        return
    }
    fun editQuery(text: String) {
        query = text.take(150)
        results = emptyList()
        error = ""
    }
    OutlinedTextField(query, ::editQuery, Modifier.fillMaxWidth(), enabled = !loading, singleLine = true,
        label = { Text("Dish or ingredients") },
        trailingIcon = { VoiceInput("Dish or ingredients", !loading, ::editQuery) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(null) + RecipeSite.entries).forEach { option ->
            FilterChip(site == option, {
                site = option
                results = emptyList()
                error = ""
            }, { Text(option?.label ?: "All sites") }, enabled = !loading)
        }
    }
    Button({
        val selected = site?.let { listOf(it) } ?: RecipeSite.entries
        request {
            results = searchRecipes(query, selected)
            if (results.isEmpty()) error = "No recipe links found. Try a different dish or import a recipe link."
        }
    }, enabled = !loading && query.isNotBlank()) { Text("Search recipes") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val words = URLEncoder.encode(query.trim(), "UTF-8")
        TextButton({ ctx.open("https://www.google.com/search?q=$words+recipe") }, enabled = words.isNotBlank()) {
            Text("Search the web")
        }
        TextButton({ ctx.open("https://www.xiachufang.com/search/?keyword=$words") }, enabled = words.isNotBlank()) {
            Text("Xiachufang · 下厨房")
        }
        TextButton({ nav.open(Sheet.RECIPE) }) { Text("Import a recipe") }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error.isNotEmpty()) Text(error,color = colors.error)
    results.forEach { item ->
        OutlinedButton({
            request {
                val recipe = withContext(Dispatchers.IO) { importRecipe(item.link,null) }
                val existing = h.clips.firstOrNull { it.body == item.link && it.recipe != null }
                preview = (existing ?: Clip(item.name,item.link)).copy(title = recipe.name,recipe = recipe)
            }
        },Modifier.fillMaxWidth(),enabled = !loading) {
            Column(Modifier.weight(1f)) {
                Text(item.name)
                Text(item.site.label, style = MaterialTheme.typography.bodySmall)
            }
            Icon(icons.ChevronRight, null)
        }
    }
}
