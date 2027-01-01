package dev.homecentre

import kotlin.math.roundToLong

internal data class RecipeTimer(val duration: Long, val source: String, val action: String?, val isRange: Boolean)

private val timeAmount = """(?:$recipeAmountPattern(?:\s+and\s+a\s+half|\s*个半|\s*個半)?|an?|half\s+an?)"""
private val timed = Regex(
    """(?<![A-Za-z\d.])($timeAmount)(?:$recipeRangeSeparator($timeAmount))?\s*(?:[-‑]\s*)?(?:个|個)?\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s|days?|小時|小时|分鐘|分钟|分|秒鐘|秒钟|秒|天)(?![A-Za-z])""",
    RegexOption.IGNORE_CASE
)
private val timeConnector = Regex("""\s*(?:(?:and|零|,|，)\s*)?""", RegexOption.IGNORE_CASE)
private val timeAction = Regex(
    """\b(?:bake|roast|grill|broil|air[- ]fry|fry|sauté|saute|stir|simmer|boil|steam|cook|chill|refrigerate|freeze|rise|proof|rest|soak|marinate|cool|wait|stand|knead|reduce|return|warm|heat|set aside)\b|焖煮|燉煮|炖煮|小火煮|大火煮|冷藏|冷却|冷卻|发酵|發酵|静置|靜置|浸泡|腌制|醃製|翻炒|煎|煮|炖|燉|烤|焖|燜|蒸""",
    RegexOption.IGNORE_CASE
)
private val elapsedOrRate = Regex("""^\s*(?:ago\b|per\b|/|每|前)""", RegexOption.IGNORE_CASE)

private fun timerAmount(text: String): Double? {
    val value = text.lowercase()
    return when {
        value in setOf("a", "an") -> 1.0
        value in setOf("half a", "half an") -> .5
        value.endsWith(" and a half") -> recipeAmount(value.removeSuffix(" and a half"))?.plus(.5)
        value.endsWith("个半") || value.endsWith("個半") -> recipeAmount(value.dropLast(2).trim())?.plus(.5)
        else -> recipeAmount(value)
    }
}

internal fun suggestedRecipeTimers(step: String): List<RecipeTimer> {
    val matches = timed.findAll(step).toList()
    val timers = mutableListOf<RecipeTimer>()
    var previousEnd = 0
    var index = 0
    fun unit(match: MatchResult) = when (val text = match.groupValues[3].lowercase()) {
        "天", "day", "days" -> 86400
        "小时", "小時" -> 3600
        "分", "分钟", "分鐘" -> 60
        else -> when (text.first()) {
            'h' -> 3600
            'm' -> 60
            else -> 1
        }
    }
    while (index < matches.size) {
        val first = matches[index]
        var last = first
        var previousUnit = Int.MAX_VALUE
        var ranged = false
        var seconds = 0.0
        while (index < matches.size) {
            val match = matches[index]
            val unitSeconds = unit(match)
            if (match != first && (unitSeconds >= previousUnit ||
                    !timeConnector.matches(step.substring(last.range.last + 1, match.range.first)))) break
            val lower = timerAmount(match.groupValues[1])
            val upper = match.groups[2]?.value?.let(::timerAmount)
            if (lower != null) seconds += minOf(lower, upper ?: lower) * unitSeconds
            ranged = ranged || upper != null
            previousUnit = unitSeconds
            last = match
            index++
        }
        val end = last.range.last + 1
        val recent = step.substring(previousEnd, first.range.first)
        val clause = recent.split(Regex("[.!?;。！？；]")).last()
        val action = timeAction.findAll(clause).lastOrNull()?.value
        if (seconds in .5..(7 * 86400.0) && !elapsedOrRate.containsMatchIn(step.substring(end))) {
            timers += RecipeTimer(seconds.roundToLong() * 1000, step.substring(first.range.first, end), action, ranged)
        }
        previousEnd = end
    }
    return timers
}
