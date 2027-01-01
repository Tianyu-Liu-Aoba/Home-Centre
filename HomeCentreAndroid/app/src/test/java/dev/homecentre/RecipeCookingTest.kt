package dev.homecentre

import org.junit.Assert.*
import org.junit.Test

class RecipeCookingTest {
    @Test fun scalesSplitAmountsAndRangesAcrossIngredientsAndSteps() {
        val ingredients = listOf("2 large brown onions, 1 roughly chopped and 1 finely sliced",
            "200g/7oz smoked bacon lardons", "1½ tsp salt", "3–4 carrots", "牛腩 500克", "蒜 三瓣")
        val names = RecipeIngredientNames(ingredients)
        assertEquals("4 large brown onions, 2 roughly chopped and 2 finely sliced", scaleRecipeLine(ingredients[0],2.0))
        assertEquals("400g/14oz smoked bacon lardons", scaleRecipeLine(ingredients[1],2.0))
        assertEquals("0.75 tsp salt", scaleRecipeLine(ingredients[2],.5))
        assertEquals("6–8 carrots", scaleRecipeLine(ingredients[3],2.0))
        assertEquals("牛腩 250克", scaleRecipeLine(ingredients[4],.5))
        assertEquals("蒜 6瓣", scaleRecipeLine(ingredients[5],2.0))
        assertEquals(
            "Add 2 sliced onion, 400g bacon and 6–8 carrots. Roast at 180°C for 10–15 minutes in a 20-cm tin.",
            scaleRecipeLine("Add 1 sliced onion, 200g bacon and 3–4 carrots. Roast at 180°C for 10–15 minutes in a 20-cm tin.",
                2.0,names.all)
        )
        assertEquals("加入250克牛腩和1.5瓣蒜，炖煮三十分钟。",
            scaleRecipeLine("加入500克牛腩和三瓣蒜，炖煮三十分钟。",.5,names.all))
        assertEquals("Add 1 cup water and 3 tsp salt.", scaleRecipeLine(
            "Add half a cup water and one and a half tsp salt.", 2.0, names.all))
        assertEquals("2 x 400g cans of tomatoes", scaleRecipeLine("1 x 400g cans of tomatoes",2.0))
        assertEquals("4×400 g canned tomatoes", scaleRecipeLine("2×400 g canned tomatoes",2.0))
        assertEquals("Set aside half the salt. Cut the carrots into 4 pieces.",
            scaleRecipeLine("Set aside half the salt. Cut the carrots into 4 pieces.",2.0,names.all))
        assertEquals("500", ingredientBaseAmount(ingredients[4])?.value)
        assertNull(ingredientBaseAmount(ingredients[3]))
        assertEquals("4",recipeServings("Serves 4   ·   Prep 12 min")?.value)
        assertEquals("两",recipeServings("两人份")?.value)
        assertNull(recipeServings("Serves 4–6"))
    }

    @Test fun findsIngredientNamesWithoutAnAgent() {
        val names = RecipeIngredientNames(listOf("1 large carrot, roughly chopped", "2 medium tomatoes",
            "姜 少许", "蒜 三瓣", "葱 1颗", "洋葱 1颗", "2 garlic cloves"))
        assertEquals(listOf(0,1),names.usedIn("Slice the carrots and tomato."))
        assertEquals(listOf(2,3,5),names.usedIn("姜、蒜和洋葱切片。"))
        assertEquals(listOf(6),names.usedIn("Mince the garlic."))
    }

    @Test fun suggestsSeparateTimersAndUsesTheStartOfARange() {
        val timers = suggestedRecipeTimers("Roast for another 1 hour 15 minutes at 180°C. " +
            "Return to the oven for 10–15 minutes, then rest for 10–15 minutes.")
        assertEquals(listOf(4500000L,600000L,600000L),timers.map { it.duration })
        assertEquals(listOf("Roast","Return","rest"),timers.map { it.action })
        assertEquals(listOf(false,true,true),timers.map { it.isRange })
        assertEquals(listOf(5400000L,30000L),suggestedRecipeTimers("小火炖一个半小时，再搅拌30秒。").map { it.duration })
        assertEquals(listOf(1800000L),suggestedRecipeTimers("Simmer for half an hour.").map { it.duration })
        assertTrue(suggestedRecipeTimers("Use a 20 cm tin and heat to 180°C.").isEmpty())
    }
}
