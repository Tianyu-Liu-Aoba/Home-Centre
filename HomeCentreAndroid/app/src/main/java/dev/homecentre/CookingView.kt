package dev.homecentre

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable internal fun RecipeImport() {
    val h = hub
    val nav = cardActions
    val user = h.member
    val original = nav.selection
    val context = activity.applicationContext
    val connected = remember(user,h.agentRevision) { h.storage.connected(user,Provider.AGENT) }
    var source by rememberSaveable { mutableStateOf(original?.body.orEmpty()) }
    var useAgent by rememberSaveable(user.id, h.agentRevision) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var fromFile by rememberSaveable { mutableStateOf<RecipeFile?>(null) }
    var details by rememberSaveable { mutableStateOf(original?.recipe?.details.orEmpty()) }
    var reading by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf<PageChoice?>(null) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var verify by remember { mutableStateOf(false) }
    val link = remember(source,fromFile) { if (fromFile != null) "" else sharedRecipeLink(source).orEmpty() }
    val canVerify = remember(link) { link.isNotEmpty() && xiachufangRecipe(link) }
    fun startImport(html: String? = null) {
        val input = source.trim()
        loading = true
        error = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val agent = if (useAgent) ChatAgent(requireNotNull(h.accounts.account(user,Provider.AGENT))) else null
                    val parsed = if (html == null) importRecipe(input,agent,allowLink = fromFile == null)
                        else checkedRecipe(input,html,agent)
                    if (details.isNotBlank() && parsed.details.isBlank()) parsed.copy(details = details) else parsed
                }
                if (h.member != user) return@launch
                val clip = (original ?: Clip("","")).copy(title = result.name,body = input,recipe = result)
                nav.saveAndCook(clip)
                verify = false
            } catch (_: RecipeVerification) {
                error = if (canVerify) "Xiachufang needs you to complete a verification check before it shows the recipe."
                    else "This site requires verification. Open it in your browser and paste the ingredients and method here."
            } catch (e: Exception) {
                ensureActive()
                error = e.summary()
            } finally { loading = false }
        }
    }
    if (verify) {
        RecipeVerificationView(link,loading, { verify = false; error = "" }) { if (!loading) startImport(it) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error,color = colors.error)
        return
    }
    fun read(kind: RecipeFile, uris: List<Uri> = emptyList(), markup: String? = null) {
        if (reading != null || uris.isEmpty() && markup == null) return
        error = ""
        progress = "Reading ${kind.label} on this tablet…"
        reading = scope.launch {
            try {
                val draft = if (markup != null) withContext(Dispatchers.Default) { recipeDraft(RecipePage(markup)) }
                else readRecipeFiles(context, kind, uris, choose = { count ->
                    withContext(Dispatchers.Main.immediate) {
                        val choice = PageChoice(count)
                        pages = choice
                        try { choice.range.await() } finally { pages = null }
                    }
                }, report = { progress = it })
                if (h.member != user) return@launch
                source = draft.text
                details = draft.details
                fromFile = kind
                useAgent = false
            } catch (e: Exception) {
                ensureActive()
                error = e.summary()
            } finally { reading = null }
        }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { read(RecipeFile.PDF,listOf(it)) }
    }
    val html = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { read(RecipeFile.HTML,listOf(it)) }
    }
    val mht = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { read(RecipeFile.MHT,listOf(it)) }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(RECIPE_PAGES)) {
        read(RecipeFile.PHOTOS,it)
    }
    if (reading != null) {
        val choice = pages
        if (choice != null) ChooseRecipePages(choice) else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(progress)
        }
        TextButton({ reading?.cancel() }) { Text("Cancel") }
        return
    }
    fun pick(open: () -> Unit) {
        try { open() } catch (_: android.content.ActivityNotFoundException) {
            error = "No file picker available. Paste the recipe below."
        }
    }
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val inset = PaddingValues(horizontal = 7.dp)
        OutlinedButton({ pick { pdf.launch(arrayOf("application/pdf")) } },enabled = !loading,contentPadding = inset) {
            Icon(icons.PictureAsPdf,null,Modifier.size(18.dp))
            Text("Choose PDF",Modifier.padding(start = 5.dp))
        }
        OutlinedButton({ pick {
            photos.launch(PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                .setOrderedSelection(true).build())
        } },
            enabled = !loading,contentPadding = inset) {
            Icon(icons.PhotoLibrary,null,Modifier.size(18.dp))
            Text("Photos",Modifier.padding(start = 5.dp))
        }
        OutlinedButton({ pick { html.launch(arrayOf("text/html","application/xhtml+xml")) } },
            enabled = !loading,contentPadding = inset) {
            Text("HTML")
        }
        // Android providers disagree on the media type for .mht and .mhtml.
        // Let the reader validate the MIME structure after the file is picked.
        OutlinedButton({ pick { mht.launch(arrayOf("*/*")) } },
            enabled = !loading,contentPadding = inset) {
            Text("MHT")
        }
    }
    if (fromFile != null) Text("Check the quantities and line breaks before saving. Keep one recipe with ingredient and method headings.")
    OutlinedTextField(source,{
        when {
            it.length > HTML_LIMIT_MB * 1024 * 1024 -> error = "Choose a smaller HTML file."
            it.length > source.length + 20 && looksLikeRecipeHtml(it) -> read(RecipeFile.HTML,markup = it)
            it.length > RECIPE_TEXT_LIMIT -> error = "Use up to 24,000 characters."
            else -> {
                if (it.substringBefore('\n') != source.substringBefore('\n')) details = ""
                source = it
                if (it.isBlank()) fromFile = null
                error = ""
            }
        }
    },Modifier.fillMaxWidth(),
        label = { Text(fromFile?.let { "Recipe text from ${it.label}" } ?: "HTTPS recipe link or recipe text") },
        minLines = 3,maxLines = 7,enabled = !loading)
    if (!loading) {
        if (connected) {
            Toggle("Organize with my agent",useAgent) { useAgent = it; error = "" }
            Text(if (useAgent) "Sends recipe text to your connected agent to identify steps and match ingredients. Check the result against the source."
                else "Read the original recipe on this tablet. Your agent won’t receive it.")
        } else Text("Paste a link or a recipe with Ingredients and Method headings. Chinese headings such as 用料 and 做法 also work.")
        if (error.isNotEmpty()) Text(error,color = colors.error)
        if (canVerify && error.isNotEmpty()) OutlinedButton({ verify = true; error = "" }) {
            Text("Open Xiachufang to verify")
        }
        Button({
            startImport()
        },enabled = source.isNotBlank(),modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(if (useAgent) "Import with agent and cook" else "Save and cook")
        }
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(if (useAgent) "Preparing steps with your agent…" else "Reading the recipe…")
    }
}

private class PageChoice(val count: Int) {
    val range = CompletableDeferred<IntRange>()
}

@Composable private fun ChooseRecipePages(choice: PageChoice) {
    var first by remember(choice) { mutableStateOf("") }
    var last by remember(choice) { mutableStateOf("") }
    val start = first.toIntOrNull() ?: 0
    val end = if (last.isBlank()) start else last.toIntOrNull() ?: 0
    val valid = validPageRange(start,end,choice.count)
    Text("This PDF has ${choice.count} pages. Choose up to $RECIPE_PAGES pages for one recipe.")
    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
        OutlinedTextField(first,{ first = it.filter(Char::isDigit).take(8) },Modifier.weight(1f),
            singleLine = true,keyboardOptions = numeric,label = { Text("First page") })
        OutlinedTextField(last,{ last = it.filter(Char::isDigit).take(8) },Modifier.weight(1f),
            singleLine = true,keyboardOptions = numeric,label = { Text("Last page") },
            placeholder = { Text(first) })
    }
    if (first.isNotEmpty() && !valid) Text("Choose a range within pages 1–${choice.count}, up to $RECIPE_PAGES pages.",color = colors.error)
    Button({ choice.range.complete(start..end) },enabled = valid) { Text(if (start == end) "Read page" else "Read pages") }
}

// A card and its full-screen view share the same progress while the page is open.
internal class CookingProgress {
    val step = mutableIntStateOf(0)
    val font = mutableIntStateOf(44)
    val checked = mutableStateOf(emptyList<Int>())
    val list = mutableStateOf(false)
}

@Composable internal fun CookingView(recipe: Recipe, close: () -> Unit, collapse: (() -> Unit)? = null,
    progress: CookingProgress? = null) {
    val h = hub
    val inline = cardActions.inline
    val compact = inline && !LocalFullWidget.current
    val paper = frost
    val charcoal = ink
    val leaf = mint
    if (inline) DisposableEffect(h) {
        h.cookingCards++
        onDispose { h.cookingCards-- }
    }
    BackHandler(onBack = collapse ?: close)
    var step by (progress?.step ?: rememberSaveable(recipe) { mutableIntStateOf(0) })
    var font by (progress?.font ?: rememberSaveable { mutableIntStateOf(44) })
    val checkedState: MutableState<List<Int>> = progress?.checked ?: rememberSaveable(recipe) { mutableStateOf(emptyList<Int>()) }
    val listState: MutableState<Boolean> = progress?.list ?: rememberSaveable { mutableStateOf(false) }
    var checked by checkedState
    var list by listState
    val count = recipe.steps.size
    val needed = recipe.uses.getOrNull(step).orEmpty()
    val order = remember(recipe,step) {
        val (current,other) = recipe.ingredients.indices.partition { it in needed }
        current + other
    }
    val buttonSize = if (compact) 48.dp else 72.dp
    val buttonFont = if (compact) 17.sp else 24.sp
    @Composable fun Ingredients(modifier: Modifier) {
        val inset = if (compact) 8.dp else 16.dp
        Column(modifier.background(lerp(charcoal,leaf,.085f),round).padding(inset)) {
            Text(if (needed.isEmpty()) "Ingredients" else "Ingredients · ${needed.size} this step",
                color = leaf,fontSize = if (compact) 18.sp else 25.sp,fontWeight = FontWeight.Bold)
            if (!compact && recipe.details.isNotBlank()) Text(recipe.details,color = paper,fontSize = 17.sp,lineHeight = 1.3.em)
            Spacer(Modifier.height(inset))
            val ingredients = key(step) { rememberLazyListState() }
            LazyColumn(Modifier.fillMaxWidth().weight(1f),state = ingredients,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(order,key = { it }) { i ->
                    val line = recipe.ingredients[i]
                    val done = i in checked
                    val match = i in needed
                    Row(Modifier.fillMaxWidth().testTag("ingredient-$i").clip(RoundedCornerShape(12.dp))
                        .background(if (match) leaf.copy(.14f) else Color.Transparent)
                        .toggleable(done,role = Role.Checkbox) { checked = if (it) checked+i else checked-i }
                        .heightIn(min = 48.dp).padding(vertical = 9.dp,horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (done) icons.CheckCircle else icons.RadioButtonUnchecked,
                            null,Modifier.size(if (compact) 22.dp else 28.dp),tint = if (done || match) leaf else paper.copy(.55f))
                        Text(line,color = if (done) paper.copy(.55f) else if (match) leaf else paper,
                            fontSize = if (compact) 17.sp else (font*.59f).sp,lineHeight = 1.22.em,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None)
                    }
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize().testTag("cooking"),color = charcoal,contentColor = paper) {
        BoxWithConstraints(Modifier.fillMaxSize().then(if (compact) Modifier else Modifier.safeDrawingPadding())) {
            val wide = maxWidth >= 880.dp && maxHeight >= 460.dp
            val pad = if (wide) 28.dp else if (compact) 6.dp else 14.dp
            val space = if (compact) 4.dp else 16.dp
            Column(Modifier.fillMaxSize().padding(horizontal = pad,vertical = space),
                verticalArrangement = Arrangement.spacedBy(space)) {
                if (!compact) Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                    IconButton(collapse ?: close) {
                        if (collapse == null) Icon(icons.Close,"Close cooking view")
                        else Icon(icons.FullscreenExit,"Exit full screen")
                    }
                    Text(recipe.name,Modifier.weight(1f).padding(horizontal = 8.dp),fontSize = if (wide) 28.sp else 21.sp,
                        maxLines = 1,overflow = TextOverflow.Ellipsis,fontWeight = FontWeight.SemiBold)
                    IconButton({ font -= 4 },enabled = font > 32) { Icon(icons.TextDecrease,"Smaller instructions") }
                    IconButton({ font += 4 },enabled = font < 64) { Icon(icons.TextIncrease,"Larger instructions") }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pad)) {
                    if (wide || list) Ingredients(Modifier.weight(if (wide) .39f else 1f).fillMaxHeight())
                    if (!wide && list) return@Row
                    Column(Modifier.weight(.61f).fillMaxHeight().padding(horizontal = 8.dp,vertical = if (compact) 0.dp else 8.dp)) {
                        Text("Step ${step+1} of $count",color = leaf,fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 18.sp else 26.sp,modifier = Modifier.testTag("recipe-step"))
                        Spacer(Modifier.height(space))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (count > 50) LinearProgressIndicator({ (step+1).toFloat()/count },
                                Modifier.fillMaxWidth(),color = leaf,trackColor = paper.copy(.19f))
                            else repeat(count) { i ->
                                Box(Modifier.weight(1f).height(7.dp).background(if (i <= step) leaf else paper.copy(.19f),round))
                            }
                        }
                        val scope = rememberCoroutineScope()
                        val scroll = key(step) { rememberScrollState() }
                        val more = scroll.canScrollForward
                        val previous = scroll.canScrollBackward
                        fun pageBy(direction: Int) {
                            if (!scroll.isScrollInProgress) scope.launch {
                                scroll.animateScrollTo((scroll.value+direction*scroll.viewportSize*4/5).coerceIn(0,scroll.maxValue))
                            }
                        }
                        AnimatedContent(step to scroll,modifier = Modifier.fillMaxWidth().weight(1f),label = "Recipe step") { (page,offset) ->
                            Column(Modifier.fillMaxSize().verticalScroll(offset).padding(vertical = if (compact) 6.dp else 22.dp),
                                verticalArrangement = Arrangement.Center) {
                                Text(recipe.steps[page],fontSize = if (compact) 21.sp else font.sp,lineHeight = 1.19.em,color = paper,
                                    fontWeight = FontWeight.Medium)
                            }
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            FilledTonalButton({ if (previous) pageBy(-1) else if (step > 0) step-- },
                                Modifier.weight(1f).heightIn(min = buttonSize),enabled = previous || step > 0,
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = lerp(charcoal,leaf,.17f),
                                    contentColor = paper,disabledContentColor = paper.copy(.38f),disabledContainerColor = paper.copy(.08f))) {
                                Text("Back",fontSize = buttonFont)
                            }
                            Button({ if (more) pageBy(1) else if (step == count-1) close() else step++ },
                                Modifier.weight(1.3f).heightIn(min = buttonSize),
                                colors = ButtonDefaults.buttonColors(containerColor = leaf,contentColor = charcoal)) {
                                Text(if (more) "More" else if (step == count-1) "Finish" else "Next",fontSize = buttonFont,fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (!wide) TextButton({ list = !list },Modifier.fillMaxWidth()) {
                    Text(if (list) "Return to step ${step+1}" else "Ingredients",fontSize = if (compact) 16.sp else 20.sp,color = leaf)
                }
            }
        }
    }
}
