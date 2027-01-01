package dev.homecentre

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    fun read(uris: List<Uri> = emptyList(), markup: String? = null) {
        if (reading != null || uris.isEmpty() && markup == null) return
        error = ""
        progress = "Reading files on this tablet…"
        reading = scope.launch {
            try {
                val kind = if (markup != null) RecipeFile.HTML else selectedRecipeKind(context,uris)
                progress = "Reading ${kind.label} on this tablet…"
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
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { read(uris = it) }
    if (reading != null) {
        val choice = pages
        if (choice != null) ChooseRecipePages(choice) else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(progress)
        }
        TextButton({ reading?.cancel() }) { Text("Cancel") }
        return
    }
    OutlinedButton({
        // Providers can report saved web archives as generic documents.
        try { files.launch(arrayOf("*/*")) } catch (_: android.content.ActivityNotFoundException) {
            error = "No file picker available. Paste the recipe below."
        }
    },enabled = !loading) {
        Icon(icons.FolderOpen,null,Modifier.size(18.dp))
        Text("Choose files",Modifier.padding(start = 8.dp))
    }
    if (fromFile != null) Text("Check quantities and line breaks before saving.")
    OutlinedTextField(source,{
        when {
            it.length > HTML_LIMIT_MB * 1024 * 1024 -> error = "Choose a smaller HTML file."
            it.length > source.length + 20 && looksLikeRecipeHtml(it) -> read(markup = it)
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
            Text(if (useAgent) "Sends text to your agent to structure steps. Check against the source."
                else "Parsed locally. Nothing sent to your agent.")
        } else Text("Paste a link or recipe with Ingredients/Method (or 用料/做法) headings.")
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
    val factor = mutableDoubleStateOf(1.0)
    val timers = mutableStateOf(emptyMap<String, String>())
}

@Composable internal fun CookingView(recipe: Recipe, close: () -> Unit, collapse: (() -> Unit)? = null,
    progress: CookingProgress? = null) {
    val h = hub
    val inline = cardActions.inline
    val compact = inline && !LocalFullWidget.current
    val paper = frost
    val charcoal = ink
    val leaf = mint
    val nextAccent = peach
    if (inline) DisposableEffect(h) {
        h.cookingCards++
        onDispose { h.cookingCards-- }
    }
    BackHandler(onBack = collapse ?: close)
    val exitCooking: () -> Unit = {
        close()
        collapse?.invoke()
    }
    var step by (progress?.step ?: rememberSaveable(recipe) { mutableIntStateOf(0) })
    var font by (progress?.font ?: rememberSaveable { mutableIntStateOf(44) })
    val checkedState: MutableState<List<Int>> = progress?.checked ?: rememberSaveable(recipe) { mutableStateOf(emptyList<Int>()) }
    val listState: MutableState<Boolean> = progress?.list ?: rememberSaveable { mutableStateOf(false) }
    var checked by checkedState
    var list by listState
    var factor by (progress?.factor ?: rememberSaveable(recipe) { mutableDoubleStateOf(1.0) })
    val timersState: MutableState<Map<String, String>> = progress?.timers
        ?: remember(recipe) { mutableStateOf(emptyMap()) }
    var timerIds by timersState
    var portions by remember { mutableStateOf(false) }
    if (portions) RecipePortions(recipe, factor, { portions = false }) {
        factor = it
        portions = false
    }
    val names = remember(recipe.ingredients) { RecipeIngredientNames(recipe.ingredients) }
    val uses = remember(recipe) {
        recipe.steps.mapIndexed { index, line ->
            recipe.uses.getOrNull(index).orEmpty().ifEmpty { names.usedIn(line) }
                .filter { it in recipe.ingredients.indices && !ingredientGroup(recipe.ingredients[it]) }.toSet()
        }
    }
    val count = recipe.steps.size
    val needed = uses.getOrNull(step).orEmpty()
    val upcoming = uses.getOrNull(step + 1).orEmpty()
    val order = remember(recipe,step) {
        recipe.ingredients.indices.filterNot { ingredientGroup(recipe.ingredients[it]) }.sortedBy {
            when (it) {
                in needed -> 0
                in upcoming -> 1
                else -> 2
            }
        }
    }
    val scaled = remember(recipe,factor) { recipe.ingredients.map { scaleRecipeLine(it, factor) } }
    val scaledSteps = remember(recipe,factor) { recipe.steps.map { scaleRecipeLine(it, factor, names.all) } }
    val suggestions = remember(recipe,step) { suggestedRecipeTimers(recipe.steps[step]) }
    val servings = remember(recipe.details) { recipeServings(recipe.details) }
    val details = if (servings == null || factor == 1.0) recipe.details else
        recipe.details.replaceRange(servings.range, formatRecipeAmount(requireNotNull(recipeAmount(servings.value)) * factor))
    val buttonSize = if (compact) 48.dp else 72.dp
    val buttonFont = if (compact) 17.sp else 24.sp
    @Composable fun Ingredients(modifier: Modifier) {
        val inset = if (compact) 8.dp else 16.dp
        val ingredientFont = if (compact) 17.sp else (font*.59f).sp
        val centerAboveBaseline = with(LocalDensity.current) { (ingredientFont * .35f).roundToPx() }
        Column(modifier.background(lerp(charcoal,leaf,.085f),round).padding(inset)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Ingredients", Modifier.weight(1f),color = leaf,
                    fontSize = if (compact) 18.sp else 25.sp,fontWeight = FontWeight.Bold)
                TextButton({ portions = true }, colors = ButtonDefaults.textButtonColors(contentColor = leaf)) {
                    Text(if (factor == 1.0) "Portions" else "Portions · ${formatRecipeAmount(factor)}×")
                }
            }
            if (details.isNotBlank() && !compact) Text(details,color = paper,fontSize = 17.sp,lineHeight = 1.3.em)
            if (needed.isNotEmpty() || upcoming.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (needed.isNotEmpty()) Text("${needed.size} this step",color = leaf)
                    if (upcoming.isNotEmpty()) Text("${upcoming.size} next step",color = nextAccent)
                }
            }
            Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
            val ingredients = key(step) { rememberLazyListState() }
            LazyColumn(Modifier.fillMaxWidth().weight(1f),state = ingredients,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(order,key = { it }) { i ->
                    val line = scaled[i]
                    val done = i in checked
                    val accent = when (i) {
                        in needed -> leaf
                        in upcoming -> nextAccent
                        else -> Color.Unspecified
                    }
                    val label = when {
                        i in needed && i in upcoming -> "Used this step and next step"
                        i in needed -> "Used this step"
                        i in upcoming -> "Used next step"
                        else -> null
                    }
                    Row(Modifier.fillMaxWidth().testTag("ingredient-$i").clip(RoundedCornerShape(12.dp))
                        .background(if (label != null) accent.copy(.14f) else Color.Transparent)
                        .toggleable(done,role = Role.Checkbox) { checked = if (it) checked+i else checked-i }
                        .then(if (label == null) Modifier else Modifier.semantics {
                            stateDescription = if (done) "Checked, $label" else "Unchecked, $label"
                        })
                        .heightIn(min = 48.dp).padding(vertical = 9.dp,horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (done) icons.CheckCircle else icons.RadioButtonUnchecked,
                            null,Modifier.size(if (compact) 22.dp else 28.dp).alignBy { it.measuredHeight / 2 },
                            tint = if (label != null) accent else if (done) leaf else paper.copy(.55f))
                        Text(line,Modifier.weight(1f).alignBy { it[FirstBaseline] - centerAboveBaseline },
                            color = if (done) paper.copy(.55f) else if (label != null) accent else paper,
                            fontSize = ingredientFont,lineHeight = 1.22.em,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None)
                        if (i in needed && i in upcoming) {
                            Box(Modifier.size(9.dp).alignBy { it.measuredHeight / 2 }.background(nextAccent,round))
                        }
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
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                    IconButton(exitCooking) { Icon(icons.Close,"Close cooking view") }
                    Text(recipe.name,Modifier.weight(1f).padding(horizontal = 8.dp),
                        fontSize = if (wide) 28.sp else if (compact) 17.sp else 21.sp,
                        maxLines = 1,overflow = TextOverflow.Ellipsis,fontWeight = FontWeight.SemiBold)
                    if (!compact) {
                        if (collapse != null) FullScreenExitPlacement { move ->
                            IconButton(collapse,move) { Icon(icons.FullscreenExit,"Exit full screen") }
                        }
                        IconButton({ font -= 4 },enabled = font > 32) { Icon(icons.TextDecrease,"Smaller instructions") }
                        IconButton({ font += 4 },enabled = font < 64) { Icon(icons.TextIncrease,"Larger instructions") }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pad)) {
                    if (wide || list) Ingredients(Modifier.weight(if (wide) .39f else 1f).fillMaxHeight())
                    if (!wide && list) return@Row
                    Column(Modifier.weight(.61f).fillMaxHeight().padding(horizontal = 8.dp,vertical = if (compact) 0.dp else 8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Step ${step+1} of $count",color = leaf,fontWeight = FontWeight.Bold,
                                fontSize = if (compact) 18.sp else 26.sp,modifier = Modifier.weight(1f).testTag("recipe-step"))
                            if (suggestions.isNotEmpty()) key(step) {
                                RecipeTimerMenu(suggestions, compact, { timerIds["$step:$it"] }) { index, id ->
                                    timerIds = timerIds + ("$step:$index" to id)
                                }
                            }
                        }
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
                        AnimatedContent(step to scroll,modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),label = "Recipe step") { (page,offset) ->
                            Column(Modifier.fillMaxSize().verticalScroll(offset).padding(vertical = if (compact) 6.dp else 22.dp),
                                verticalArrangement = Arrangement.Center) {
                                Text(scaledSteps[page],fontSize = if (compact) 21.sp else font.sp,lineHeight = 1.19.em,color = paper,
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
                            Button({ if (more) pageBy(1) else if (step == count-1) exitCooking() else step++ },
                                Modifier.weight(1f).heightIn(min = buttonSize),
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

@Composable private fun RecipePortions(recipe: Recipe, factor: Double, close: () -> Unit, apply: (Double) -> Unit) {
    val servings = remember(recipe.details) { recipeServings(recipe.details) }
    val baseYield = servings?.value?.let(::recipeAmount)
    val choices = remember(recipe.ingredients) {
        recipe.ingredients.mapNotNull { line ->
            ingredientBaseAmount(line)?.value?.let(::recipeAmount)?.let { line to it }
        }
    }
    var byIngredient by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(formatRecipeAmount((baseYield ?: 1.0) * factor)) }
    val base = if (byIngredient) choices[selected].second else baseYield ?: 1.0
    val newFactor = recipeAmount(input)?.div(base)?.takeIf { it in .001..1000.0 }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Adjust portions") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (choices.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!byIngredient, {
                        if (byIngredient) input = formatRecipeAmount((baseYield ?: 1.0) * (newFactor ?: factor))
                        byIngredient = false
                    }, { Text(if (baseYield == null) "Multiplier" else "Recipe yield") })
                    FilterChip(byIngredient, {
                        if (!byIngredient) input = formatRecipeAmount(choices[selected].second * (newFactor ?: factor))
                        byIngredient = true
                    }, { Text("Available ingredient") })
                }
                if (byIngredient) Box {
                    OutlinedButton({ expanded = true },Modifier.fillMaxWidth()) {
                        Text(choices[selected].first, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(icons.ArrowDropDown,"Choose ingredient")
                    }
                    DropdownMenu(expanded, { expanded = false },Modifier.heightIn(max = 320.dp)) {
                        choices.forEachIndexed { index, (line, amount) ->
                            DropdownMenuItem(text = { Text(line) }, onClick = {
                                selected = index
                                input = formatRecipeAmount(amount * (newFactor ?: factor))
                                expanded = false
                            })
                        }
                    }
                }
                OutlinedTextField(input, { input = it.take(24) }, Modifier.fillMaxWidth(),
                    label = { Text(if (byIngredient) "Amount on hand" else if (baseYield != null) "Target yield" else "Recipe multiplier") },
                    supportingText = {
                        Text(when {
                            input.isNotBlank() && newFactor == null -> "Enter an amount between 0.001× and 1,000× the original."
                            byIngredient -> "Use the unit shown in the ingredient."
                            baseYield != null -> "Original recipe · ${recipe.details.substringBefore('·').trim()}"
                            else -> "1× is the original recipe."
                        })
                    },
                    isError = input.isNotBlank() && newFactor == null,
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                TextButton({ input = formatRecipeAmount(base) }) { Text("Reset to original") }
            }
        },
        confirmButton = { Button({ newFactor?.let(apply) }, enabled = newFactor != null) { Text("Apply") } },
        dismissButton = { TextButton(close) { Text("Cancel") } }
    )
}

@Composable private fun RecipeTimerMenu(timers: List<RecipeTimer>, compact: Boolean, timerId: (Int) -> String?,
    started: (Int, String) -> Unit) {
    val h = hub
    var expanded by remember { mutableStateOf(false) }
    val entries = timers.indices.map { i -> h.timers.entries.firstOrNull { it.id == timerId(i) } }
    val alarm = entries.filterNotNull().firstOrNull { it.id in TimerAlarmService.ringing }
    val active = entries.filterNotNull().filter { it.countdown.running(h.now) }.minByOrNull { it.countdown.end }
    Box {
        val accent = if (alarm != null) peach else mint
        FilledTonalButton({
            if (alarm != null) TimerAlarmService.stop(alarm.id) else expanded = true
        }, Modifier.heightIn(min = if (compact) 48.dp else 64.dp).testTag("recipe-timers"),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = accent.copy(.17f),contentColor = accent),
            contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 20.dp,vertical = 8.dp)) {
            Icon(if (alarm != null) icons.Stop else icons.Timer,null,Modifier.size(if (compact) 20.dp else 28.dp))
            Spacer(Modifier.width(8.dp))
            Text(when {
                alarm != null -> "Stop alarm"
                active != null -> active.countdown.display(h.now)
                timers.size == 1 -> "Timer"
                else -> "Timers (${timers.size})"
            }, fontSize = if (compact) 16.sp else 22.sp,fontWeight = FontWeight.SemiBold,maxLines = 1)
        }
        DropdownMenu(expanded, { expanded = false },containerColor = lerp(ink,mint,.085f)) {
            timers.forEachIndexed { index, timer ->
                val entry = entries[index]
                val running = entry?.countdown?.running(h.now) == true
                val paused = entry?.countdown?.end == 0L
                val ringing = entry?.id in TimerAlarmService.ringing
                val verb = when {
                    ringing -> "Stop alarm"
                    running -> "Pause"
                    paused -> "Resume"
                    entry != null -> "Restart"
                    else -> "Start"
                }
                val label = listOfNotNull(timer.action?.replaceFirstChar { it.titlecase() }, timer.source).joinToString(" · ")
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 8.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("$verb · $label", color = frost, style = MaterialTheme.typography.bodyLarge)
                            val detail = when {
                                entry != null -> entry.countdown.display(h.now)
                                timer.isRange -> "First check at ${Countdown(timer.duration).display(0L)}"
                                else -> null
                            }
                            if (detail != null) Text(detail,color = frost.copy(.78f),style = MaterialTheme.typography.bodyMedium)
                        }
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                    onClick = {
                        when {
                            entry == null -> started(index, h.startTimer(timer.duration))
                            ringing -> TimerAlarmService.stop(entry.id)
                            else -> h.toggleTimer(entry.id)
                        }
                        expanded = false
                    }
                )
            }
        }
    }
}
