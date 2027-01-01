package dev.homecentre

import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

// Parse a downloaded document only. No embedded links, images or scripts are loaded.
internal class RecipePage(private val document: Document) {
    constructor(html: String) : this(Jsoup.parse(html))
    private val body by lazy {
        document.body().clone().apply {
            select("""
                script, style, svg, nav, footer, aside, noscript, template, iframe, form, menu, dialog,
                button, input, select, [role=button], [role=navigation], [role=complementary], [role=menu],
                [hidden], [aria-hidden=true], [style~=(?i)(?:display\s*:\s*none|visibility\s*:\s*hidden)],
                .ad, .ads, .advert, .advertisement, .cookie-banner, .comments, .related-recipes,
                [class*=ad-slot], [class*=advertisement], [class*=recipe-actions],
                [class*=recipe-header__buttons], [class*=shopping-list], [class*=social-share]
            """.trimIndent()).remove()
        }
    }
    private val main by lazy {
        body.selectFirst("[itemtype$=/Recipe], .recipe-show, .recipe-detail")
            ?: body.selectFirst("main") ?: body.selectFirst("article") ?: body
    }
    internal val titleText by lazy {
        val site = document.selectFirst("meta[property=og:site_name]")?.valueText().orEmpty()
        fun pageTitle(text: String): String? {
            val sites = listOf(site, "BBC Food", "Good Food", "BBC Good Food").filter(String::isNotBlank)
                .joinToString("|", transform = Regex::escape)
            return recipeTitle(text.replace(Regex("""\s+[|–—-]\s+(?:$sites)\s*$""", RegexOption.IGNORE_CASE), ""))
        }
        main.select("h1, .recipe-header__title, .wprm-recipe-name, [itemtype$=/Recipe] > [itemprop=name]")
            .firstNotNullOfOrNull { recipeTitle(it.valueText()) }
            ?: document.select("meta[property=og:title], meta[name=twitter:title]")
                .firstNotNullOfOrNull { pageTitle(it.valueText()) }
            ?: body.select("h1").firstNotNullOfOrNull { recipeTitle(it.valueText()) }
            ?: pageTitle(document.title())
    }

    fun read(): Recipe? {
        if (document.verificationRequired()) throw RecipeVerification()
        val data = document.select("script[type]").firstNotNullOfOrNull { script ->
            if (!script.attr("type").substringBefore(';').trim().equals("application/ld+json",true)) null
            else runCatching { findRecipe(JSONTokener(script.data().trim()).nextValue()) }.getOrNull()
        }
        if (data != null) return if (data.name == "Recipe" && titleText != null) data.copy(name = requireNotNull(titleText)) else data
        // Xiachufang places the name and amount in separate cells. Keep the
        // whole row even if only the name carries the ingredient property.
        val foods = main.linesFor(".ings tr:has(td)", "[itemprop=recipeIngredient], [itemprop=ingredients], [itemprop=recipeIngredients]",
            ".recipe-ingredients__list-item", ".wprm-recipe-ingredient", ".ingredients li", ".recipe-ingredients li")
        val steps = main.linesFor(".steps li p.text", ".steps li", "[itemprop=recipeInstructions] li",
            "[itemprop=recipeInstructions] p", "[itemprop=recipeInstructions]", ".recipe-method__list-item", ".wprm-recipe-instruction-text",
            ".recipe-instructions li", ".instructions li", ".directions li")
        val headings = main.select("h2,h3,h4")
        val ingredient = headings.firstOrNull { isIngredients(it.text()) }
        val method = headings.firstOrNull { isMethod(it.text()) }
        val items = foods.ifEmpty { ingredient?.section(includeGroups = true).orEmpty() }
            .filterNot(::ingredientGroup)
        val instructions = steps.ifEmpty { method?.section(includeGroups = false).orEmpty() }
        if (items.isEmpty() || instructions.isEmpty()) return null
        val details = main.select("[itemprop=recipeYield], .recipe-metadata__serving, .wprm-recipe-servings")
            .firstNotNullOfOrNull { it.valueText().takeIf(::recipeContentLine) }.orEmpty()
        return Recipe(titleText ?: "Recipe",items,instructions,details)
    }

    fun visibleLines(): List<String> {
        // Preserve block boundaries on minified pages without splitting
        // inline links or emphasis into spurious ingredients.
        val scope = main.clone()
        scope.select("h1,h2,h3,h4,h5,h6,p,div,li,tr,section,br").forEach {
            it.prependText("\n").appendText("\n")
        }
        return scope.wholeText().lines().map { it.replace(Regex("""\s+""")," ").trim() }.filter(::recipeContentLine)
    }

    private fun Element.section(includeGroups: Boolean): List<String> {
        val rank = tagName().last()
        val lines = mutableListOf<String>()
        fun collect(element: Element): Boolean {
            val tag = element.tagName()
            if (tag.matches(Regex("h[1-6]"))) {
                val label = element.text()
                return tag.last() > rank && includeGroups && !isMethod(label) && !recipeSectionEnd(label)
            }
            if (tag in setOf("li","tr","p") || element.children().none { it.tag().isBlock }) {
                if (tag == "li" && element.selectFirst("li")?.let { it != element } == true) {
                    return element.children().all(::collect)
                }
                element.valueText().takeIf(::recipeContentLine)?.let(lines::add)
                return true
            }
            return element.children().all(::collect)
        }
        // A heading can be wrapped in a header or a div separate from its list.
        val anchor = parent()?.takeIf { it.childrenSize() == 1 && it != main } ?: this
        anchor.nextElementSiblings().all(::collect)
        return lines
    }
    private fun Element.valueText() = if (tagName() == "tr") select("td").map { it.text() }
        .filter { it.isNotBlank() }.joinToString(" ") else text().ifBlank { attr("content") }.trim()
    private fun Element.linesFor(vararg selectors: String) = selectors.firstNotNullOfOrNull { selector ->
        select(selector).map { it.valueText() }.filter(::recipeContentLine).ifEmpty { null }
    }.orEmpty()
}

private fun Document.verificationRequired(): Boolean {
    val title = title().trim()
    return title.contains("滑动验证") || title.contains("安全验证") ||
        title.equals("Just a moment...",true) || getElementById("aliyundun-validate") != null
}

internal class RecipeVerification : Exception()

internal fun xiachufangRecipe(link: String): Boolean = runCatching {
    val url = URI(link)
    url.scheme.equals("https",true) && url.host?.lowercase() in
        setOf("www.xiachufang.com","m.xiachufang.com","xiachufang.com") &&
        url.userInfo == null && url.port in listOf(-1,443) && url.rawPath.matches(Regex("/recipe/[0-9]+/?"))
}.getOrDefault(false)

private fun heading(s: String) = s.trim().trimStart('#','*',' ').trimEnd(':','：','*',' ').lowercase()
internal fun isIngredients(line: String) = heading(line) in setOf("ingredients","用料","材料","食材","所需食材","配料")
internal fun isMethod(line: String) = heading(line).let {
    it.endsWith("的做法") || it in setOf("method","instructions","directions","preparation","steps","做法","制作步骤","步骤","做法步骤")
}
private val pageControl = Regex(
    """(?:shopping\s*list|share(?:\s*(?:this\s*)?recipe)?|print(?:\s*(?:this\s*)?recipe)?|save\s*recipe|jump\s*to\s*(?:the\s*)?recipe|how-to videos|advertis(?:e)?ment|advertising|sponsored|subscribe|sign\s*in|log\s*in|accept\s*(?:all\s*)?cookies|收藏|分享|广告)(?:\s*·?\s*(?:shopping\s*list|share|print))*""",
    RegexOption.IGNORE_CASE
)
internal fun recipeContentLine(line: String) = line.isNotBlank() && !pageControl.matches(heading(line))
internal fun recipeTitle(value: String): String? {
    val title = value.replace(Regex("""[\s\p{Zs}]+"""), " ").trim()
        .removeSuffix("的做法步骤").removeSuffix("的做法").trim('#','*',' ')
    return title.takeIf {
        recipeContentLine(it) && !isIngredients(it) && !isMethod(it) && !ingredientGroup(it) &&
            it.lowercase() !in setOf("recipe", "recipes", "search recipes", "bbc food", "good food") &&
            recipeLink(it) == null
    }
}

private val recipeAttribution = Regex("""^(?:[Bb]y|[Ff]rom|[Rr]ecipe by|[Aa]dapted from)\s+\p{Lu}.*""")
private val clipboardRecipeActions = Regex("""shopping\s*list\s*share\s*print""", RegexOption.IGNORE_CASE)
internal fun isRecipeAttribution(line: String) = recipeAttribution.matches(line.trim())

// A recipe copied from a page can include an author, programme and a row of
// controls between the actual headline and the ingredients.
internal fun copiedRecipeTitle(lines: List<String>): String? {
    val header = lines.takeWhile { !isIngredients(it) }
    if (!clipboardRecipeActions.containsMatchIn(header.joinToString(" "))) return null
    return header.firstNotNullOfOrNull { if (isRecipeAttribution(it)) null else recipeTitle(it) }
}
internal fun ingredientGroup(line: String): Boolean {
    val label = heading(line)
    return label.matches(Regex("""for (?:the|serving|decoration|garnish|topping|filling)(?: [\p{L} -]+)?""")) ||
        line.trim().endsWith(':') || line.trim().endsWith('：')
}
private fun recipeSectionEnd(line: String) = heading(line).let {
    it in setOf("小贴士","小窍门","评论","tips","notes","nutrition","comments","related recipes","reviews","recipe tips") ||
        it.startsWith("参照这个菜谱")
}

internal fun fromHeadings(lines: List<String>): Recipe? {
    val start = lines.indexOfFirst(::isIngredients)
    if (start < 0) return null
    val method = (start+1..lines.lastIndex).firstOrNull { isMethod(lines[it]) } ?: return null
    val foods = lines.subList(start+1,method).filter { recipeContentLine(it) && !ingredientGroup(it) }
        .map { it.replace(Regex("""\s+""")," ") }
    val steps = lines.drop(method+1).takeWhile { !recipeSectionEnd(it) }
        .filter { recipeContentLine(it) && !it.matches(Regex("""(?:步骤\s*)?\d+[.、]?""")) }
    if (foods.isEmpty() || steps.isEmpty()) return null
    val methodTitle = lines[method].substringBeforeLast("的做法","").let(::recipeTitle)
    val header = lines.take(start).filter(::recipeContentLine)
    val details = header.firstOrNull { recipeServings(it, allowNumber = false) != null }.orEmpty()
    val name = methodTitle ?: copiedRecipeTitle(lines) ?: header.asReversed().firstNotNullOfOrNull {
        if (it == details || isRecipeAttribution(it)) null else recipeTitle(it)
    }
    return Recipe(name ?: "Recipe", foods, steps, details)
}
