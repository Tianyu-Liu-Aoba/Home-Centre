package dev.homecentre

import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

// Parse a downloaded document only. No embedded links, images or scripts are loaded.
internal class RecipePage(private val document: Document) {
    constructor(html: String) : this(Jsoup.parse(html))
    private val main = document.selectFirst("[itemtype$=/Recipe], .recipe-show, .recipe-detail")
        ?: document.selectFirst("main, article") ?: document.body()

    fun read(): Recipe? {
        if (document.verificationRequired()) throw RecipeVerification()
        val data = document.select("script[type]").firstNotNullOfOrNull { script ->
            if (!script.attr("type").substringBefore(';').trim().equals("application/ld+json",true)) null
            else runCatching { findRecipe(JSONTokener(script.data().trim()).nextValue()) }.getOrNull()
        }
        if (data != null) return data
        main.select("script, style, svg, nav, footer, aside, noscript, template, iframe, [hidden], .comments, .related-recipes").remove()
        val title = main.selectFirst("h1")?.text()?.trim()?.ifBlank { null }
            ?: main.selectFirst("[itemprop=name]")?.valueText()
            ?: document.selectFirst("h1")?.text()
        // Xiachufang places the name and amount in separate cells. Keep the
        // whole row even if only the name carries the ingredient property.
        val foods = main.linesFor(".ings tr:has(td)", "[itemprop=recipeIngredient], [itemprop=ingredients], [itemprop=recipeIngredients]",
            ".wprm-recipe-ingredient", ".ingredients li", ".recipe-ingredients li")
        val steps = main.linesFor(".steps li p.text", ".steps li", "[itemprop=recipeInstructions] li",
            "[itemprop=recipeInstructions] p", "[itemprop=recipeInstructions]", ".wprm-recipe-instruction-text",
            ".recipe-instructions li", ".instructions li", ".directions li")
        if (foods.isNotEmpty() && steps.isNotEmpty()) return Recipe(title ?: "Recipe", foods, steps)
        // Only read up to the next heading, even if there are more lists below it.
        val headings = main.select("h2,h3,h4")
        val ingredient = headings.firstOrNull { isIngredients(it.text()) }
        val method = headings.firstOrNull { isMethod(it.text()) }
        val items = foods.ifEmpty { ingredient?.section().orEmpty() }
        val instructions = steps.ifEmpty { method?.section().orEmpty() }
        if (items.isEmpty() || instructions.isEmpty()) return null
        return Recipe(title ?: "Recipe",items,instructions)
    }

    fun visibleLines(): List<String> {
        // Preserve block boundaries on minified pages without splitting
        // inline links or emphasis into spurious ingredients.
        main.select("h1,h2,h3,h4,h5,h6,p,div,li,tr,section").forEach {
            it.prependText("\n").appendText("\n")
        }
        return main.wholeText().lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun Element.section(): List<String> = nextElementSiblings()
        .takeWhile { !it.tagName().matches(Regex("h[1-6]")) && !it.isBlockEnd() }
        .flatMap {
            val rows = it.select("li, tr:has(td)").ifEmpty { it.select("p") }
            if (rows.isEmpty()) it.wholeText().lines() else rows.map { row -> row.valueText() }
        }.map { it.trim() }.filter { it.isNotEmpty() }

    private fun Element.isBlockEnd() = selectFirst("h1,h2,h3,h4,h5,h6") != null
    private fun Element.valueText() = if (tagName() == "tr") select("td").map { it.text() }
        .filter { it.isNotBlank() }.joinToString(" ") else text().ifBlank { attr("content") }.trim()
    private fun Element.linesFor(vararg selectors: String) = selectors.firstNotNullOfOrNull { selector ->
        select(selector).map { it.valueText() }.filter { it.isNotBlank() }.ifEmpty { null }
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

internal fun fromHeadings(lines: List<String>): Recipe? {
    val start = lines.indexOfFirst(::isIngredients)
    if (start < 0) return null
    val method = (start+1..lines.lastIndex).firstOrNull { isMethod(lines[it]) } ?: return null
    val foods = lines.subList(start+1,method).map { it.replace(Regex("""\s+""")," ") }
    val steps = lines.drop(method+1).takeWhile {
        heading(it) !in setOf("小贴士","小窍门","评论","tips","notes","nutrition","comments") &&
            !heading(it).startsWith("参照这个菜谱")
    }.filterNot { it.matches(Regex("""(?:步骤\s*)?\d+[.、]?""")) }
    if (foods.isEmpty() || steps.isEmpty()) return null
    val methodTitle = lines[method].substringBeforeLast("的做法","").trim('#',' ','*')
    return Recipe(methodTitle.ifBlank { lines.getOrNull(start-1) ?: "Recipe" }, foods, steps)
}
