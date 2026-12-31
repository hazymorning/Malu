package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.data.Wish.About
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTest {
    private val words = mapOf(
        R.string.wish_card to "Card", R.string.wish_style to "Style", R.string.wish_function to "Function", R.string.wish_start to "Start",
        R.string.example_menu to "Menu", R.string.example_back to "Back", R.string.example_header to "Header",
    )
    private val texts = Cards.Texts { words[it] ?: "" }

    private fun module(id: String, content: String, name: String = id) = Block(id = id, kind = BlockKind.MODULE, name = name, content = content)
    private fun style(id: String, content: String, name: String = id) = Block(id = id, kind = BlockKind.STYLE, name = name, content = content)
    private fun script(id: String, content: String, name: String = id) = Block(id = id, kind = BlockKind.SCRIPT, name = name, content = content)

    private val bar = module("menu", """<nav class="menu-bar"><a href="#garden" data-view-link="garden">x</a><button class="malu-settings">y</button></nav>""")
    private val views = listOf(
        module("back", """<div class="top" data-view="garden kitchen"><a href="#" data-view-link="start" data-back>b</a></div>"""),
        module("hello", """<header class="greeting" data-view="start"><h1>Hello</h1></header>"""),
        module("rooms", """<nav class="rooms" data-view="start"><a href="#kitchen" data-view-link="kitchen">Kitchen</a></nav>"""),
        module("lights", """<section data-view="garden kitchen"><button class="tile" data-entity="light.a"></button></section>""", "Kitchen · Lights"),
        module("beds", """<section data-view="garden">Beds</section>"""),
        bar,
    )

    private fun wish(text: String = "Make it nice", about: About = About.Dashboard, view: String? = null) = Wish(text, about, view, asked = 1_000)

    private fun Library.after(answer: String, wish: Wish = wish()) = checkNotNull(answered(wish.copy(answer = answer), texts))

    private fun Library.shown() = cards().map { it.name to it.content }
    private fun Library.own(kind: BlockKind) = blocks.filter { it.kind == kind && !MaluStyle.isMalu(it) && it.part != MaluStyle.OWN }

    @Test
    fun aCardTakesThePlaceTheViewsAndTheNameOfTheOneItIsFor() {
        val answer = "Here it is.\n\n```html\n<card title=\"Lights\">\n  <tile entity=\"light.a\"></tile>\n</card>\n<style>tile { color: red }</style>\n```\nTap copy."
        val result = Library(views).after(answer, wish(about = About.Card("lights")))
        val card = checkNotNull(result.library["lights"])
        assertEquals("Kitchen · Lights", card.name)
        assertEquals("<card data-view=\"garden kitchen\" title=\"Lights\">\n  <tile entity=\"light.a\"></tile>\n</card>\n<style>tile { color: red }</style>", card.content)
        assertEquals("lights", result.shows)
        assertEquals(views.map { it.id }, result.library.of(BlockKind.MODULE).map { it.id }.filterNot { it !in views.map(Block::id) })
        assertEquals("Heating", Library(views).after("<card title=\"Heating\">x</card>", wish(about = About.Card("lights"))).library["lights"]?.name)
    }

    @Test
    fun aCardInTheLongFormStaysAsItIsAlsoWithPartsOfTheShortOneInIt() {
        val long = """<section data-view="garden kitchen"><div class="grid"><tile entity="light.a"></tile></div><p when="light.a">On</p></section>"""
        assertEquals(long, Library(views).after(long, wish(about = About.Card("lights"))).library["lights"]?.content)
        val tiles = """<div class="grid"><button class="tile" data-entity="light.a"></button></div>"""
        assertEquals("the views of the former card stay", listOf("garden", "kitchen"), Cards.viewsOf(checkNotNull(Library(views).after(tiles, wish(about = About.Card("lights"))).library["lights"]).content))
        val loose = "<tile entity=\"light.a\"></tile>\n<p data-show=\"x\">On</p>"
        assertTrue("loose tiles need a card", Library().after(loose, wish(about = About.NewCard())).library.cards().single().content.startsWith("<card>\n<tile"))
    }

    @Test
    fun aNewCardGoesBelowTheChosenOneOrToTheEndOfTheViewInSight() {
        val below = Library(views).after("<card title=\"New\"><tile entity=\"light.b\"/></card>", wish(about = About.NewCard(after = "lights")))
        assertEquals(listOf("lights", below.shows, "beds"), below.library.cards().map { it.id }.dropWhile { it != "lights" }.take(3))
        assertEquals(listOf("garden", "kitchen"), Cards.viewsOf(checkNotNull(below.library[checkNotNull(below.shows)]).content))

        val atEnd = Library(views).after("<card><tile entity=\"light.b\"/></card>", wish("Who is home?", About.NewCard(), view = "garden"))
        val card = checkNotNull(atEnd.library[checkNotNull(atEnd.shows)])
        assertEquals("without a title it is called what was wished for", "Who is home?", card.name)
        assertEquals("only in the view that was in sight", listOf("garden"), Cards.viewsOf(card.content))
        assertEquals(listOf("beds", card.id, "menu"), atEnd.library.cards().map { it.id }.dropWhile { it != "beds" })

        val plain = Library().after("<card title=\"First\">x</card>", wish(about = About.NewCard()))
        assertEquals("<card title=\"First\">x</card>", plain.library.cards().single().content)
        assertTrue("the first card brings the style that draws it", MaluStyle.isOn(plain.library))
    }

    @Test
    fun severalCardsEachKeepTheStyleAndTheScriptBesideThem() {
        val answer = "<style>.a {}</style><card title=\"A\">a</card><script>one()</script><card title=\"B\">b</card><style>.b {}</style>"
        val shown = Library().after(answer).library.shown()
        assertEquals(
            listOf("A" to "<card title=\"A\">a</card>\n<style>.a {}</style>\n<script>one()</script>", "B" to "<card title=\"B\">b</card>\n<style>.b {}</style>"),
            shown,
        )
    }

    @Test
    fun theSameAnswerMakesTheSameBlocksAndALaterOneTakesTheirPlace() {
        val library = Library(views)
        val first = library.after("<card>1</card>", wish(about = About.NewCard()))
        val second = library.after("<card>2</card>", wish(about = About.NewCard()))
        assertEquals(first.shows, second.shows)
        assertEquals(first.library.cards().size, second.library.cards().size)
    }

    @Test
    fun codeInTheLongFormStaysAsItIsAndAnyOtherLiesInACard() {
        val long = """<section class="grid"><button class="tile" data-entity="light.a">A</button></section>"""
        assertEquals(long, Library().after(long).library.cards().single().content)
        assertEquals("<card>\n<div>Hi</div>\n</card>\n<style>div {}</style>", Library().after("<div>Hi</div><style>div {}</style>").library.cards().single().content)
        val changed = Library(views).after("""<nav class="menu-bar"><a href="#garden"><icon name="plant"></icon></a></nav>""", wish(about = About.Card("menu")))
        assertTrue("a bar never lies in a card", checkNotNull(changed.library["menu"]).content.startsWith("<nav "))
    }

    @Test
    fun aPageJoinsTheDashboardWithAWayThereAndBack() {
        val answer = "<page title=\"Kleines Büro\" icon=\"lamp\"><card title=\"Light\">l</card><card>c</card></page>"
        val result = Library(views).after(answer)
        val shown = result.library.shown().toMap()
        assertEquals("<header data-view=\"kleines-buero\" class=\"greeting\">\n  <h1>Kleines Büro</h1>\n</header>", shown["Kleines Büro · Header"])
        assertEquals("<card data-view=\"kleines-buero\" title=\"Light\">l</card>", shown["Kleines Büro · Light"])
        assertEquals("the key back that is there serves the new page, too", listOf("garden", "kitchen", "kleines-buero"), Cards.viewsOf(checkNotNull(result.library["back"]).content))
        val menu = checkNotNull(result.library["menu"]).content
        assertTrue(menu, """<a href="#kleines-buero" data-view-link="kleines-buero" aria-label="Kleines Büro"><svg class="icon"><use href="#lamp"/></svg></a>""" in menu)
        assertTrue("the settings stay the last key", menu.indexOf("kleines-buero") < menu.indexOf("malu-settings"))
        assertEquals("all that was there stays", views.map { it.id }, result.library.cards().map { it.id }.filter { id -> views.any { it.id == id } })
    }

    @Test
    fun aPageAtAnAddressThatIsThereTakesItsPlace() {
        val library = Library(views).after("<page id=\"garden\" title=\"Garden\"><card>new</card></page>").library
        assertFalse("what only that page held goes", checkNotNull(library["beds"]).enabled)
        assertEquals("what another page holds as well stays there", listOf("kitchen"), Cards.viewsOf(checkNotNull(library["lights"]).content))
        assertEquals("the way back stays", listOf("garden", "kitchen"), Cards.viewsOf(checkNotNull(library["back"]).content))
        assertEquals("the menu bar leads there already", bar.content, library["menu"]?.content)

        val bare = Library(views).after("<page id=\"garden\" bare>all</page><style>page {}</style>").library
        assertEquals("a bare page has nothing around it", listOf("kitchen"), Cards.viewsOf(checkNotNull(bare["back"]).content))
        assertEquals("<page data-view=\"garden\" id=\"garden\" bare>all</page>\n<style>page {}</style>", bare.cards().single { "all" in it.content }.content)
    }

    @Test
    fun theFirstPageBesideCardsWithoutViewsDividesTheDashboard() {
        val library = Library(listOf(module("a", "<card>a</card>"), module("b", "<card>b</card>"))).after("<page title=\"Garden\"><card>g</card></page>").library
        assertEquals(listOf("start"), Cards.viewsOf(checkNotNull(library["a"]).content))
        val menu = library.cards().single { it.name == "Menu" }.content
        assertTrue(menu, """<a href="#" data-view-link="start" aria-label="Start">""" in menu && """href="#garden"""" in menu && "malu-settings" in menu)
        assertTrue(library.cards().any { it.name == "Garden · Back" })
        assertEquals("start", startOf(library))
    }

    @Test
    fun aDashboardTakesThePlaceOfAllCardsAndOfTheirLook() {
        val before = Library(views + style("look", ":root { --page: red }") + script("bell", "ha.on()", "Bell"))
        val answer = """
            <dashboard title="Home">
              <page title="Home" icon="home"><card title="Light">l</card></page>
              <page title="Bath" icon="shower"><card>b</card></page>
              <page title="Bath"><card>c</card></page>
              <style>:root { --page: blue }</style>
              <script>draw(() => {})</script>
            </dashboard>
        """.trimIndent()
        val library = before.after(answer).library
        assertTrue("the former cards stay, switched off", views.none { checkNotNull(library[it.id]).enabled })
        assertFalse(checkNotNull(library["look"]).enabled)
        assertTrue("a function serves any dashboard", checkNotNull(library["bell"]).enabled)
        assertEquals(
            listOf("Home · Header", "Home · Light", "Bath · Back", "Bath · Header", "Bath", "Bath · Back", "Bath · Header", "Bath", "Menu"),
            library.cards().map { it.name },
        )
        assertEquals(listOf("home", "bath", "bath-2"), library.cards().flatMap { Cards.viewsOf(it.content) }.distinct())
        assertEquals("home", startOf(library))
        assertEquals(":root { --page: blue }\n", library.own(BlockKind.STYLE).single { it.enabled }.content)
        assertEquals("ha.script((draw, ha) => {\ndraw(() => {})\n});\n", library.own(BlockKind.SCRIPT).last().content)
    }

    @Test
    fun barePagesFindTheirStartWithoutABar() {
        val library = Library(views).after("<page title=\"One\" bare><a href=\"#two\">2</a></page>\n<page title=\"Two\" bare>2</page>").library
        assertEquals(listOf("One", "Two"), library.cards().map { it.name })
        assertEquals("one", startOf(library))
        assertTrue(library.cards().first().content.endsWith("<a href=\"#\" data-view-link=\"one\" hidden></a>"))
        val single = Library().after("<dashboard><page title=\"Only\" bare>1</page></dashboard>").library
        assertEquals("a single page needs no view", "<page title=\"Only\" bare>1</page>", single.cards().single().content)
    }

    @Test
    fun aDashboardsOwnBarLooksAsItsStyleSaysOrElseAsMalus() {
        fun bar(style: String) = Library().after("<dashboard><page title=\"A\">a</page><page title=\"B\">b</page><nav><a href=\"#b\">B</a></nav><style>$style</style></dashboard>")
            .library.cards().single { it.name == "Menu" }.content
        assertEquals("<nav class=\"menu-bar\"><a href=\"#b\">B</a></nav>", bar(":root {}"))
        assertEquals("<nav><a href=\"#b\">B</a></nav>", bar("nav { color: red }"))
    }

    @Test
    fun aStyleTakesThePlaceOfTheOneItWasMadeFrom() {
        val look = style("look", ":root { --page: red }", "Look")
        val library = Library(views + look)
        assertEquals(":root { --page: blue }\n", library.after("<style>:root { --page: blue }</style>").library["look"]?.content)
        val pasted = library.after("<style>.tile {}</style>", wish(text = "")).library
        assertEquals("a style from anywhere else adds to it", listOf(look.content, ".tile {}\n"), pasted.own(BlockKind.STYLE).map { it.content })
        val long = Library(listOf(style("look", "/**/ .a { color: red } ".repeat(1_000), "Look")))
        assertEquals("one too long to hand over stays", 2, long.after("<style>.b {}</style>").library.own(BlockKind.STYLE).size)
        val named = Library(listOf(look, style("other", ".o {}", "Other"))).after("<style name=\"Other\">.p {}</style><style>.q {}</style>").library
        assertEquals(listOf(look.content, ".p {}\n", ".q {}\n"), named.own(BlockKind.STYLE).map { it.content })
        val empty = Block(id = "own", kind = BlockKind.STYLE, name = "Own", content = "/* a hint */", part = MaluStyle.OWN)
        assertEquals("the empty one made for it is filled", ".q {}\n", Library(listOf(empty)).after("<style>.q {}</style>").library.blocks.single().content)
        assertNull("a style leaves the cards alone", library.after("<style>.q {}</style>", wish(view = "nowhere")).shows)
    }

    @Test
    fun aFunctionIsKnownByItsName() {
        val library = Library(listOf(script("bell", "old", "Bell")))
        val changed = library.after("<script name=\"Bell\">\n  ha.on(\"binary_sensor.bell\", ring);\n</script>").library.own(BlockKind.SCRIPT)
        assertEquals(listOf("ha.script((draw, ha) => {\n  ha.on(\"binary_sensor.bell\", ring);\n});\n"), changed.map { it.content })
        assertEquals("<script name=\"Bell\">\n  ha.on(\"binary_sensor.bell\", ring);\n</script>", Pieces.written(changed.single()))
        val added = library.after("<script>other()</script>", wish("Ring the bell")).library.own(BlockKind.SCRIPT)
        assertEquals(listOf("Bell", "Ring the bell"), added.map { it.name })
    }

    @Test
    fun onlyWhatIsCodeCountsAsAnAnswer() {
        assertFalse(holdsCode("Make the lights <3 warmer, at 5 < 6 lamps"))
        assertFalse(holdsCode("Zeig mir {Temperatur}: draußen"))
        assertNull(Library().answered(wish(), texts))
        assertEquals("<style>\n:root { --page: #fff; }\n</style>", Markup.codeIn("```css\n:root { --page: #fff; }\n```"))
        assertEquals("<style>\n/* a */\n.tile:hover { color: red }\n</style>", Markup.codeIn("/* a */\n.tile:hover { color: red }"))
        assertEquals("<script>\ndraw(() => { x: 1 })\n</script>", Markup.codeIn("```js\ndraw(() => { x: 1 })\n```"))
        assertEquals("<card>a</card>\n<style>b</style>", Markup.codeIn("One:\n```html\n<card>a</card>\n```\nand\n```html\n<style>b</style>\n```"))
        assertEquals(
            "<p>Hi</p>\n<style>p {}</style>",
            Markup.codeIn("<!DOCTYPE html>\n<html><head><title>T</title><style>p {}</style></head><body class=\"a\"><p>Hi</p></body></html>"),
        )
    }

    @Test
    fun theTopOfSomeMarkupIsReadAsABrowserWould() {
        val top = Markup.top("<!-- <card> --><card title='A \"b\"' bare when=\"sensor.a>5\"><p>open<li>x</card> words <tile entity=light.a /><img src=x><script>if (a < b) \"</card>\"</script><box>left")
        assertEquals(listOf("card", "", "tile", "img", "script", "box"), top.map { it.name })
        assertEquals("A \"b\"", top.first()["title"])
        assertEquals("sensor.a>5", top.first()["when"])
        assertTrue("bare" in top.first().attributes)
        assertEquals("<p>open<li>x", top.first().inner)
        assertEquals("light.a", top[2]["entity"])
        assertEquals("left", top.last().inner)
    }

    @Test
    fun longTextsAreReadInNoTime() {
        val odd = "<p ".repeat(20_000) + "\"" + " a".repeat(50_000) + "{:".repeat(20_000)
        val start = System.nanoTime()
        Markup.codeIn(odd)
        Markup.top(odd)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    }

    @Test
    fun theAddressOfAPageIsItsTitleAsALinkWritesIt() {
        assertEquals("kleines-bad", Markup.address("Kleines Bad"))
        assertEquals("kueche-und-flur", Markup.address(" Küche & und Flur! "))
        assertEquals("cafe", Markup.address("Café"))
        assertEquals("кухня", Markup.address("Кухня"))
        assertNotNull(Library(views).after("<page><card>x</card></page>"))
    }
}
