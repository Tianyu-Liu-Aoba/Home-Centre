package dev.homecentre

import java.math.BigDecimal
import java.math.RoundingMode

private val fractions = mapOf(
    '¼' to .25, '½' to .5, '¾' to .75, '⅓' to 1.0/3, '⅔' to 2.0/3,
    '⅛' to .125, '⅜' to .375, '⅝' to .625, '⅞' to .875,
    '⅕' to .2, '⅖' to .4, '⅗' to .6, '⅘' to .8, '⅙' to 1.0/6, '⅚' to 5.0/6
)
private val englishCounts = listOf("one","two","three","four","five","six","seven","eight","nine","ten")
private const val chineseDigits = "零一二三四五六七八九"
private const val chineseNumber = "[零一二两兩三四五六七八九十百千万半]+"
private val numeric = """(?:\d+\s+)?\d+\s*[/⁄]\s*\d+|(?:\d+\s*)?[${fractions.keys.joinToString("")}]|\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?|\.\d+"""
private val englishNumber = """(?:${englishCounts.joinToString("|")}|half)(?![A-Za-z])"""
internal val recipeAmountPattern = """(?:(?:$numeric|$englishNumber)(?:\s+and\s+(?:a|one)\s+half)?|$chineseNumber)"""
internal const val recipeRangeSeparator = """\s*(?:[–—~～-]|to\b|至|到)\s*"""
private val amount = recipeAmountPattern
private const val rangeJoin = recipeRangeSeparator
private val quantity = Regex("""(?<![A-Za-z\d.])($amount)(?:($rangeJoin)($amount))?""", RegexOption.IGNORE_CASE)
private val mixed = Regex("""(?:(\d+)\s+)?(\d+)\s*[/⁄]\s*(\d+)""")

internal fun recipeAmount(value: String): Double? {
    val text = value.trim().lowercase()
    val mixedWords = Regex("""(.+)\s+and\s+(?:a|one)\s+half""").matchEntire(text)
    if (mixedWords != null) return recipeAmount(mixedWords.groupValues[1])?.plus(.5)
    text.replace(",", "").toDoubleOrNull()?.let { return it.takeIf(Double::isFinite) }
    mixed.matchEntire(text)?.let {
        val (whole, numerator, denominator) = it.destructured
        return ((whole.toDoubleOrNull() ?: 0.0) + numerator.toDouble() / denominator.toDouble())
            .takeIf(Double::isFinite)
    }
    fractions[text.lastOrNull()]?.let { fraction ->
        val whole = text.dropLast(1).trim()
        return if (whole.isEmpty()) fraction else whole.toDoubleOrNull()?.plus(fraction)
    }
    val count = englishCounts.indexOf(text) + 1
    if (count > 0) return count.toDouble()
    if (text in setOf("half", "半")) return .5
    if (!text.matches(Regex(chineseNumber)) || '半' in text) return null
    var total = 0
    var group = 0
    var digit = 0
    for (char in text) {
        val unit = when (char) {
            '十' -> 10
            '百' -> 100
            '千' -> 1000
            else -> 0
        }
        when {
            char == '万' -> { total += (group + digit).coerceAtLeast(1) * 10000; group = 0; digit = 0 }
            unit > 0 -> { group += digit.coerceAtLeast(1) * unit; digit = 0 }
            else -> digit = if (char in "两兩") 2 else chineseDigits.indexOf(char)
        }
    }
    return (total + group + digit).toDouble()
}

internal fun formatRecipeAmount(value: Double): String = BigDecimal.valueOf(value)
    .setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private val yieldPattern = Regex(
    """(?:\b(?:serves?|makes|yields?)\s+($amount)|($amount)\s*(?:servings?\b|portions?\b|people\b|人份?|份))""",
    RegexOption.IGNORE_CASE
)

internal fun recipeServings(details: String, allowNumber: Boolean = true): MatchGroup? {
    val yieldText = details.substringBefore('·').trimEnd()
    val match = yieldPattern.find(yieldText)
    val group = match?.groups?.get(1) ?: match?.groups?.get(2)
        ?: if (allowNumber && recipeAmount(yieldText.trim()) != null)
            MatchGroup(yieldText.trim(), yieldText.indexOfFirst { !it.isWhitespace() }..yieldText.lastIndex) else null
    return group?.takeIf {
        (recipeAmount(it.value) ?: 0.0) > 0 &&
            !Regex("""^$rangeJoin$amount""", RegexOption.IGNORE_CASE).containsMatchIn(yieldText.drop(it.range.last + 1))
    }
}

private val measure = Regex(
    """^\s*(?:[-‑]\s*)?(?:a[n]?\s+)?(?:(?:kilograms?|grams?|milligrams?|kgs?|mg|g|pounds?|lbs?|ounces?|oz|millilit(?:er|re)s?|ml|centilit(?:er|re)s?|cl|lit(?:er|re)s?|l|cups?|tablespoons?|tbsps?|tbs|teaspoons?|tsps?|pinch(?:es)?|handfuls?|dashes?|drops?|knobs?)\b\.?|千克|公斤|毫克|克|毫升|公升|升|大匙|小匙|茶匙|汤匙|汤勺|大勺|小勺|勺|两|斤)""",
    RegexOption.IGNORE_CASE
)
private val countUnit = Regex(
    """^\s*(?:a\s+)?(?:(?:cloves?|cans?|tins?|jars?|packs?|packets?|bunch(?:es)?|sprigs?|slices?|stalks?|sticks?|scoops?|leaves|heads?|pinch(?:es)?|handfuls?)\b|个|個|颗|顆|瓣|棵|根|枚|粒|片|块|塊|张|張|滴|把|袋|罐|瓶|只|隻|条|條)""",
    RegexOption.IGNORE_CASE
)
private val packageUnit = Regex("""^\s*\)?\s*(?:cans?|tins?|jars?|packs?|packets?|bottles?)\b""", RegexOption.IGNORE_CASE)
private val packageSize = Regex("""^\s*(?:[x×]\s*|\(\s*|-\s*|\s+)($amount)""", RegexOption.IGNORE_CASE)
private val multipliedSize = Regex("""^\s*[x×]\s*""", RegexOption.IGNORE_CASE)
private val fixedUnit = Regex(
    """^\s*(?:[-‑]\s*)?(?:(?:hours?|hrs?|h|minutes?|mins?|seconds?|secs?|s|days?|weeks?|cm|mm|inches|inch|feet|ft|times?|sides?|batches|parts?|speed|degrees?|gas\s+mark|per)\b|[°℃℉%”″"]|[度秒天周]|分(?:钟|鐘)|公分|厘米|毫米|次|倍|成|号|號|档|檔|小時|小时|英寸)""",
    RegexOption.IGNORE_CASE
)
private val fixedContext = Regex(
    """(?:\b(?:step|mark|speed|setting|every|per|each|at|out of)\s*|\b(?:cut|divide|chop|slice|shape)\b[^.!?;,]{0,60}\binto\s*|切成|分成|每|步骤|步驟|第)\s*$""",
    RegexOption.IGNORE_CASE
)
private val qualifiers = Regex(
    """^\s*(?:[-‑]\s*)?(?:(?:of|a|an|the|remaining|other|fresh|dried|finely|roughly|chopped|sliced|small|medium|large|whole|extra)\b[\s-]*)*""",
    RegexOption.IGNORE_CASE
)
private val indefiniteUnit = Regex("""^(\s+)an?\s+(?=\p{L})""", RegexOption.IGNORE_CASE)
private val relativeAmount = Regex("""^\s+(?:of\s+)?(?:the|this|that|your)\b""", RegexOption.IGNORE_CASE)
private val splitAmount = Regex("""(?:,|，|\band)\s*$""", RegexOption.IGNORE_CASE)

private fun ingredientAmounts(line: String, names: List<Regex>?): List<MatchResult> =
    quantity.findAll(line).filter { number ->
        val prefix = line.substring(0, number.range.first)
        val suffix = line.substring(number.range.last + 1)
        if (fixedUnit.containsMatchIn(suffix) || fixedContext.containsMatchIn(prefix)) return@filter false
        val unit = measure.find(suffix)
        if (unit != null) return@filter !packageUnit.containsMatchIn(suffix.drop(unit.value.length)) &&
            !Regex("""\d\s*[x×]\s*$""", RegexOption.IGNORE_CASE).containsMatchIn(prefix)
        if (relativeAmount.containsMatchIn(suffix) && (recipeAmount(number.groupValues[1]) ?: 2.0) < 1) return@filter false
        val containerSize = packageSize.find(suffix)
        if (containerSize != null) {
            val afterSize = suffix.drop(containerSize.value.length)
            val sizeUnit = measure.find(afterSize)
            if (sizeUnit != null && (multipliedSize.containsMatchIn(suffix) ||
                    packageUnit.containsMatchIn(afterSize.drop(sizeUnit.value.length)))) return@filter true
        }
        if (names == null) {
            return@filter prefix.isBlank() || countUnit.containsMatchIn(suffix) ||
                prefix.trimEnd().lastOrNull() in listOf('、', '/', '／') ||
                splitAmount.containsMatchIn(prefix)
        }
        val count = countUnit.find(suffix) ?: countUnit.find(suffix.drop(qualifiers.find(suffix)?.value?.length ?: 0))
        val rest = if (count == null) suffix else suffix.substringAfter(count.value)
        namesIngredientAfter(prefix, rest, names) ||
            (count != null && count.value.trim().any { it in '\u4e00'..'\u9fff' } &&
                names.any { it.containsMatchIn(prefix.takeLast(24)) })
    }.toList()

private fun namesIngredientAfter(prefix: String, suffix: String, names: List<Regex>): Boolean {
    val rest = suffix.drop(qualifiers.find(suffix)?.value?.length ?: 0)
    if (names.any { it.find(rest)?.range?.first == 0 }) return true
    // Keep split quantities such as "2 onions, 1 sliced and 1 diced".
    return splitAmount.containsMatchIn(prefix) &&
        rest.matches(Regex("""(?is)(?:(?:,|\band\b).*)?""")) && suffix != rest
}

internal fun ingredientBaseAmount(line: String): MatchGroup? {
    val match = ingredientAmounts(line, null).firstOrNull() ?: return null
    return match.groups[1]?.takeIf { match.groups[3] == null && (recipeAmount(it.value) ?: 0.0) > 0 }
}

internal fun scaleRecipeLine(line: String, factor: Double, names: List<Regex>? = null): String {
    if (factor == 1.0) return line
    val quantities = ingredientAmounts(line, names)
    return buildString {
        var start = 0
        for (match in quantities) {
            val first = recipeAmount(match.groupValues[1])?.takeIf { (it * factor).isFinite() } ?: continue
            val second = recipeAmount(match.groupValues[3])?.takeIf { (it * factor).isFinite() }
            if (match.groups[3] != null && second == null) continue
            append(line, start, match.range.first)
            append(formatRecipeAmount(first * factor))
            if (second != null) append(match.groupValues[2]).append(formatRecipeAmount(second * factor))
            start = match.range.last + 1
            if (match.groupValues[1].equals("half", true)) {
                indefiniteUnit.find(line.substring(start))?.let {
                    append(it.groupValues[1])
                    start += it.value.length
                }
            }
        }
        append(line, start, line.length)
    }
}

private val prepWords = Regex(
    """(?i)\b(?:large|small|medium|fresh|dried|whole|ground|ripe|chopped|sliced|minced|crushed|diced|peeled|grated|finely|roughly|of|a|an|extra)\b"""
)
private val han = Regex("""[\u3400-\u9fff]+""")

internal class RecipeIngredientNames(ingredients: List<String>) {
    private val labels = ingredients.map { ingredient ->
        if (ingredientGroup(ingredient)) return@map emptyList()
        val line = ingredient.substringBefore('(').substringBefore('（').substringBefore(',').substringBefore('，')
        val matched = ingredientAmounts(line, null)
        val first = matched.firstOrNull()
        val isChinese = han.containsMatchIn(line)
        if (isChinese) {
            val name = when {
                first == null -> line.trim().substringBefore(' ')
                first.range.first > 0 -> line.take(first.range.first)
                else -> line.drop(first.range.last + 1)
                    .replaceFirst(measure, "").replaceFirst(countUnit, "")
            }
            return@map listOfNotNull(han.find(name)?.value?.removeSuffix("适量")?.removeSuffix("少许")
                ?.takeIf { it.isNotBlank() })
        }
        val tail = when {
            first == null -> line
            first.range.first > 0 -> line.take(first.range.first)
            else -> line.drop(first.range.last + 1)
        }
        val name = tail.trimStart().trimStart('-', '‑').replaceFirst(measure, "").replaceFirst(countUnit, "")
            .replace(prepWords, " ").trim()
        val words = Regex("[A-Za-z]+").findAll(name).map { it.value }.toList().takeWhile {
            it.lowercase() !in setOf("or", "for", "to", "plus", "as", "and")
        }
        if (words.isEmpty()) return@map emptyList()
        val full = words.joinToString("\\s+") { inflected(it) }
        val head = inflected(words.dropLastWhile { countUnit.matches(it) }.lastOrNull() ?: words.last())
        listOf(full, head).distinct().map { "(?<![A-Za-z])$it(?![A-Za-z])" }
    }
    private val patterns = labels.map { names -> names.map { Regex(it, RegexOption.IGNORE_CASE) } }
    val all = patterns.flatten().distinctBy { it.pattern }

    fun usedIn(step: String): List<Int> {
        val mentions = patterns.flatMapIndexed { index, names ->
            names.flatMap { name -> name.findAll(step).map { index to it.range }.toList() }
        }
        return mentions.filter { (_, range) ->
            mentions.none { (_, other) -> other != range && range.first >= other.first && range.last <= other.last }
        }.map { it.first }.distinct()
    }

    private fun inflected(word: String): String {
        val lower = word.lowercase()
        val whole = Regex.escape(lower)
        return when {
            lower == "leaf" || lower == "leaves" -> "(?:leaf|leaves)"
            lower.endsWith("ies") -> "(?:${Regex.escape(lower.dropLast(3))}(?:y|ies))"
            lower.endsWith("oes") -> "${Regex.escape(lower.dropLast(2))}(?:es)?"
            lower.endsWith("s") && !lower.endsWith("ss") -> "${Regex.escape(lower.dropLast(1))}s?"
            lower.endsWith("o") -> "$whole(?:es)?"
            else -> "$whole(?:s)?"
        }
    }
}
