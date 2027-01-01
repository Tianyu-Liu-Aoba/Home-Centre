package dev.homecentre

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecipeTest {
    @Test fun onlyPublishedRecipePathsAreOfferedForImport() {
        val link = """<a href="/food/recipes/applecrumble_2971"><h3 class="promo__title">Apple crumble</h3></a>"""
        val html = link + link + link.replace("/food", "https://example.com/food") + link.replace("/food", "/news")
        assertEquals(listOf(FoodResult("Apple crumble","https://www.bbc.co.uk/food/recipes/applecrumble_2971")),foodResults(html))
    }

    @Test fun chineseIngredientRowsAndAgentPreserveSourceLanguage() {
        val html = """<div class="recipe-show"><h1>番茄汤</h1><h2>用料</h2>
            <div class="ings"><table><tr><td><a>番茄</a></td><td>两个</td></tr>
            <tr><td>清水</td><td>500毫升</td></tr></table></div>
            <div class="steps"><h2>番茄汤的做法</h2><ol>
            <li><p class="text">番茄切块。</p><img alt="photo"></li>
            <li><p class="text">加入清水煮开。</p></li></ol></div><h3>评论</h3><p>不错！</p></div>"""
        val agent = object: AgentPort {
            override fun ask(prompt: String): String {
                assertFalse(prompt.contains("评论"))
                return """{"name":"Soup","ingredients":["translated"],"steps":["changed"],"uses":[[0],[1]]}"""
            }
        }
        val recipe = prepareRecipe("",html,agent)
        assertEquals("番茄汤",recipe.name)
        assertEquals(listOf("番茄 两个","清水 500毫升"),recipe.ingredients)
        assertEquals(listOf("番茄切块。","加入清水煮开。"),recipe.steps)
        val plain = "简介\n用料：\n番茄\t两个\n清水 500毫升\n番茄汤的做法\n番茄切块。\n加入清水煮开。\n小贴士\n试试"
        assertEquals(recipe.copy(uses = emptyList()),importRecipe(plain,null))
    }

    @Test fun verificationIsNeverParsedOrSentToTheAgent() {
        val blocked = "<title>滑动验证</title><div id='aliyundun-validate'></div>"
        assertThrows(RecipeVerification::class.java) {
            prepareRecipe("",blocked,object: AgentPort {
                override fun ask(prompt: String): String = error("verification sent to agent")
            })
        }
        assertTrue(xiachufangRecipe("https://www.xiachufang.com/recipe/100034806/"))
        val url = "https://www.xiachufang.com/recipe/100034806/"
        assertEquals(url,recipeLink("[$url]($url)"))
        assertEquals(url,recipeLink("试试（$url）"))
        assertEquals(url,sharedRecipeLink("西红柿牛腩的做法\n\n$url\n来自下厨房"))
        assertNull(sharedRecipeLink("来源 $url\n用料\n番茄 两个\n做法\n切片。"))
        assertFalse(xiachufangRecipe("https://www.xiachufang.com.example.com/recipe/100034806/"))
        assertFalse(xiachufangRecipe("https://www.xiachufang.com/account/login/"))
        assertFalse(xiachufangRecipe("http://www.xiachufang.com/recipe/100034806/"))
    }

    @Test fun headingListsAndMicrodataExcludeOtherSections() {
        val page = """<article><h1>Fruit</h1><h2>Ingredients</h2><ul><li>1 pear</li></ul>
            <h2>Directions</h2><ol><li>Peel it.</li><li>Slice it.</li></ol>
            <h2>Notes</h2><p>Skip this</p></article>"""
        val expected = Recipe("Fruit",listOf("1 pear"),listOf("Peel it.","Slice it."))
        assertEquals(expected,structuredRecipe(page))
        assertEquals(expected,structuredRecipe("""<article itemtype="https://schema.org/Recipe">
            <h1>Fruit</h1><div itemprop="recipeIngredient">1 pear</div>
            <div itemprop="recipeInstructions"><p>Peel it.</p><p>Slice it.</p></div></article>"""))
    }

    @Test fun webActionsAndIngredientGroupsAreExcludedBeforeTheAgentSeesTheRecipe() {
        val html = """<main><section class="recipe-header__buttons"><h1>Shopping listSharePrint</h1>
            <button>Share</button></section><h1>Roast vegetables</h1>
            <div class="recipe-metadata__serving">Serves 4</div>
            <section><h2>Ingredients</h2><h3>For the vegetables</h3>
            <ul><li class="recipe-ingredients__list-item">2 carrots <button>Buy now</button></li></ul>
            <div class="advertisement"><ul><li>Promoted product</li></ul></div></section>
            <section><h2>Method</h2><ol><li class="recipe-method__list-item">
            Roast the carrots for 15 minutes.</li></ol></section><section><h2>Related recipes</h2>
            <p>Make a pie.</p></section></main>"""
        val agent = object: AgentPort {
            override fun ask(prompt: String): String {
                listOf("Shopping listSharePrint","Buy now","Promoted product","For the vegetables","Make a pie.").forEach {
                    assertFalse(prompt.contains(it))
                }
                return """{"uses":[[0]]}"""
            }
        }
        val expected = Recipe("Roast vegetables",listOf("2 carrots"),listOf("Roast the carrots for 15 minutes."),
            "Serves 4",listOf(listOf(0)))
        assertEquals(expected,prepareRecipe("",html,agent))
        assertEquals(expected.copy(uses = emptyList()),structuredRecipe(
            html.replace("recipe-ingredients__list-item","").replace("recipe-method__list-item","")))
    }

    @Test fun unstructuredAgentInputContainsOnlyVisiblePageContent() {
        val html = """<main><h1>Roast carrots</h1><p>Shopping listSharePrint</p>
            <div hidden>fake method</div><p style="display: none">invisible ad</p>
            <div role="button">Open shopping list</div><p>2 carrots</p><p>Roast for 15 minutes.</p></main>"""
        val agent = object: AgentPort {
            override fun ask(prompt: String): String {
                for (noise in listOf("Shopping listSharePrint","fake method","invisible ad","Open shopping list")) {
                    assertFalse(prompt.contains(noise))
                }
                return """{"name":0,"ingredients":[1],"steps":[2],"uses":[[0]]}"""
            }
        }
        assertEquals("Roast carrots",prepareRecipe("",html,agent).name)
    }

    @Test fun pageMetadataSuppliesTheTitleWhenStructuredNameAndHeadingAreControls() {
        val html = """<head><meta property="og:site_name" content="BBC Food">
            <meta property="og:title" content="Roast chicken and gravy - BBC Food">
            <script type="application/ld+json">{"@type":"Recipe","name":"Shopping listSharePrint",
            "recipeIngredient":["1 chicken"],"recipeInstructions":["Roast the chicken."]}</script></head>
            <main><h1>Shopping listSharePrint</h1><span itemprop="name">A recipe author</span></main>"""
        assertEquals("Roast chicken and gravy",structuredRecipe(html)?.name)
    }

    @Test fun copiedWebRecipeKeepsItsHeadlineAndRepairsSavedAttributions() {
        val store = Household(RuntimeEnvironment.getApplication())
        val member = Member("saved-recipe-title","Test")
        val recipe = Recipe("From Best Home Cook",listOf("1 chicken"),listOf("Roast the chicken."))
        val source = """Roast chicken with perfect gravy
            Prepare
            less than 30 mins
            Serves 6
            A description of the dish.
            By Suzie Lee
            From Best Home Cook
            Shopping listSharePrint
            Ingredients
            1 chicken
            How-to videos
            Method
            Roast the chicken.""".trimIndent()
        val imported = importRecipe(source,null)
        assertEquals("Roast chicken with perfect gravy",imported.name)
        assertEquals(recipe.ingredients,imported.ingredients)
        val clip = Clip(recipe.name,source,recipe = recipe)
        store.store(member,listOf(clip))
        val restored = store.clips(member).single()
        assertEquals(clip.copy(title = imported.name, recipe = recipe.copy(name = imported.name)),restored)
        store.store(member,listOf(clip.copy(title = "Shopping listSharePrint", recipe = recipe.copy(name = "Shopping listSharePrint"))))
        assertEquals(imported.name,store.clips(member).single().recipe?.name)
        store.store(member,listOf(clip.copy(title = "Sunday roast")))
        assertEquals("Sunday roast",store.clips(member).single().recipe?.name)
    }

    @Test fun graphWithSectionsSurvivesASave() {
        val html = """<script type='application/ld+json'>{"@graph":[{"@type":"VideoObject"},
            {"@type":["Recipe"],"name":"Test &amp; cake","recipeYield":"Serves 3","prepTime":"PT12M",
             "recipeIngredient":["1 cup flour","½ tsp salt"],
             "recipeInstructions":[{"@type":"HowToSection","itemListElement":[{"text":"Heat to 170°C."}]},"Bake 12 min."]}]}</script>"""
        val agent = object: AgentPort {
            override fun ask(prompt: String): String {
                assertFalse(prompt.contains("VideoObject"))
                return """{"steps":["invalid replacement"],"uses":[[0,8],[]]}"""
            }
        }
        val recipe = prepareRecipe("",html,agent)
        assertEquals("Test & cake",recipe.name)
        assertEquals(listOf("Heat to 170°C.","Bake 12 min."),recipe.steps)
        assertEquals(listOf(listOf(0),emptyList<Int>()),recipe.uses)
        assertEquals(recipe,Recipe.read(recipe.json()))
    }

    @Test fun plainAndUnstructuredInputs() {
        val text = "Porridge\nIngredients\n30 g oats\nMethod\nSimmer gently."
        assertEquals(listOf("30 g oats"),prepareRecipe(text,null,null).ingredients)
        val page = "<main><script>noise()</script><h1>Oats</h1><p>30 g oats</p><p>Simmer gently.</p></main>"
        val agent = object: AgentPort {
            override fun ask(prompt: String): String {
                assertFalse(prompt.contains("noise()"))
                return """{"name":0,"ingredients":[1],"steps":[2],"uses":[[0]]}"""
            }
        }
        assertEquals("Simmer gently.",prepareRecipe("",page,agent).steps.single())
        val invalid = object: AgentPort {
            override fun ask(prompt: String) = """{"ingredients":[1,99],"steps":[2],"uses":[[0]]}"""
        }
        assertThrows(ServiceError::class.java) { prepareRecipe("",page,invalid) }
        assertThrows(ServiceError::class.java) { prepareRecipe("No recipe",null,null) }
    }
}
