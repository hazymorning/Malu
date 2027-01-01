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

    private fun wish(text: String = "Make it nice", about: About = About.Dashboard(), view: String? = null) = Wish(text, about, view, asked = 1_000)

    private fun Library.after(answer: String, wish: Wish = wish()) = checkNotNull(answered(wish.copy(answer = answer), texts))

    private fun Library.shown() = cards().map { it.name to it.content }
    private fun Library.own(kind: BlockKind) = blocks.filter { it.kind == kind && !MaluStyle.isMalu(it) && !Pieces.isEmpty(it) }
    private fun Library.views(id: String) = Cards.viewsOf(checkNotNull(this[id]).content)

    /** The library with all of Malu's style in it, as every dashboard of the app has it. */
    private fun withStyle(vararg blocks: Block) = Library(MaluStyle.blocks(texts) + blocks)

    /** A style as it lies in the library, above Malu's. */
    private fun above(css: String) = "@layer own {\n$css\n}\n"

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
    fun aCardWithTheTitleOfItsPageLeavesThatToThePage() {
        val shown = Library(views).after("<page title=\"Cinema\"><card on=\"light.a=on\" title=\"Cinema\">c</card><card title=\"Light\">l</card></page>").library.shown().toMap()
        assertEquals("<card data-view=\"cinema\" on=\"light.a=on\">c</card>", shown["Cinema"])
        assertEquals("<card data-view=\"cinema\" title=\"Light\">l</card>", shown["Cinema · Light"])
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
        assertEquals(above(":root { --page: blue }"), library.own(BlockKind.STYLE).single { it.enabled }.content)
        assertEquals("ha.script((draw, ha) => {\ndraw(() => {})\n});\n", library.own(BlockKind.SCRIPT).last().content)
    }

    @Test
    fun onlyADashboardOverOneThatIsThereReplacesAll() {
        val library = Library(views)
        val page = "<page title=\"Cinema\"><card>c</card></page>"
        assertTrue(library.after("<dashboard>$page</dashboard>").replacesAll)
        for (answer in listOf(page, "<card>c</card>", "<style>:root { --page: red }</style>")) assertFalse(answer, library.after(answer).replacesAll)
        assertFalse("there is nothing yet that it could replace", Library().after("<dashboard>$page</dashboard>").replacesAll)
    }

    @Test
    fun barePagesFindTheirStartWithoutABar() {
        val pages = "<page title=\"One\" bare><a href=\"#two\">2</a></page>\n<page title=\"Two\" bare>2</page>"
        val library = Library(views).after("<dashboard>$pages</dashboard>").library
        assertEquals(listOf("One", "Two"), library.cards().map { it.name })
        assertEquals("one", startOf(library))
        assertTrue(library.cards().first().content.endsWith("<a href=\"#\" data-view-link=\"one\" hidden></a>"))
        val single = Library().after("<dashboard><page title=\"Only\" bare>1</page></dashboard>").library
        assertEquals("a single page needs no view", "<page title=\"Only\" bare>1</page>", single.cards().single().content)
        assertEquals("pages are a dashboard where there is none", library.shown(), Library().after(pages).library.shown())
    }

    @Test
    fun aDashboardsOwnBarLooksAsItsStyleSaysOrElseAsMalus() {
        fun bar(style: String, nav: String = "<nav><a href=\"#b\">B</a></nav>") =
            Library().after("<dashboard><page title=\"A\">a</page><page title=\"B\">b</page>$nav<style>$style</style></dashboard>").library
        fun Library.bar() = cards().single { it.name == "Menu" }.content
        val start = "\n<a href=\"#\" data-view-link=\"a\" hidden></a>"
        assertEquals("<nav class=\"menu-bar\"><a href=\"#b\" data-view-link=\"b\">B</a></nav>$start", bar(":root {}").bar())
        assertEquals("<nav><a href=\"#b\" data-view-link=\"b\">B</a></nav>$start", bar("nav { color: red }").bar())
        val whole = bar("nav {}", "<nav><a href=\"#\">A</a><a href=\"#b\">B</a></nav>")
        assertEquals("<nav><a href=\"#\" data-view-link=\"a\">A</a><a href=\"#b\" data-view-link=\"b\">B</a></nav>", whole.bar())
        assertEquals("a", startOf(whole))
    }

    @Test
    fun whatStandsBesideThePagesOfADashboardShowsOnEachInItsPlace() {
        val answer = "<dashboard><header><h1>Hi</h1></header><page title=\"A\"><card>a</card></page><page title=\"B\"><card>b</card></page>" +
            "<card title=\"Clock\">c</card><dialog id=\"my-dialog\">d</dialog></dashboard>"
        val cards = Library(views).after(answer).library.cards()
        assertEquals(listOf("Hi", "A · Header", "A", "B · Back", "B · Header", "B", "Clock", "Make it nice", "Menu"), cards.map { it.name })
        assertEquals("<card>\n<header><h1>Hi</h1></header>\n</card>", cards.first().content)
        assertEquals("<dialog id=\"my-dialog\">d</dialog>", cards.single { it.name == "Make it nice" }.content)
        assertTrue(listOf("Hi", "Clock", "Make it nice").all { name -> Cards.viewsOf(cards.single { it.name == name }.content).isEmpty() })
    }

    @Test
    fun severalPagesWithoutADashboardAroundThemJoinTheOneThatIsThere() {
        val answer = "<page title=\"One\"><card>1</card></page><page title=\"Two\" bare>2</page><style>.a {}</style>"
        val library = Library(views).after(answer).library
        assertTrue("nothing goes", views.all { checkNotNull(library[it.id]).enabled })
        assertEquals(listOf("one", "two"), library.cards().filter { it.name.startsWith("One") || it.name == "Two" }.flatMap { Cards.viewsOf(it.content) }.distinct())
        val menu = checkNotNull(library["menu"]).content
        assertTrue(menu, "href=\"#one\"" in menu && "href=\"#two\"" in menu)
        assertEquals(
            "their style is for the two of them",
            listOf("One" to above("@scope (:root[data-view=\"one\"], :root[data-view=\"two\"]) {\n.a {}\n}")),
            library.own(BlockKind.STYLE).map { it.name to it.content },
        )
    }

    @Test
    fun aStyleBesideAPageLeavesTheRestOfTheDashboardAlone() {
        val look = style("look", ":root { --page: red }", "Look")
        val library = withStyle(look, *views.toTypedArray())
        val first = library.after("<page title=\"Bath\"><card>1</card></page><style>:root { --page: blue }</style><script>one()</script>").library
        assertEquals("the user's own style stays as it is", look, first["look"])
        val limited = above("@scope (:root[data-view=\"bath\"]) {\n:root { --page: blue }\n}")
        assertEquals(listOf("Look" to look.content, "Bath" to limited), first.own(BlockKind.STYLE).map { it.name to it.content })
        assertEquals(listOf("Bath"), first.own(BlockKind.SCRIPT).map { it.name })

        val second = first.after("<page title=\"Bath\"><card>2</card></page><script>two()</script>", wish().copy(asked = 2_000)).library
        assertEquals("what came with the former page goes with it", listOf("Look"), second.own(BlockKind.STYLE).filter { it.enabled }.map { it.name })
        assertEquals(listOf("ha.script((draw, ha) => {\ntwo()\n});\n"), second.own(BlockKind.SCRIPT).filter { it.enabled }.map { it.content })
        assertEquals("one named for all is for all", above(".b {}"), library.after("<page title=\"Bath\">x</page><style name=\"All\">.b {}</style>").library.own(BlockKind.STYLE).last().content)
    }

    @Test
    fun aPageIsFoundByItsAddressHoweverTheViewIsWritten() {
        val library = Library(listOf(module("sofa", "<section data-view=\"living_room\">Sofa</section>"), module("start", "<section data-view=\"start\"><a href=\"#\" data-view-link=\"start\">s</a></section>")))
        for (page in listOf("title=\"Living room\"", "id=\"living_room\"", "data-view=\"living_room\" title=\"New name\"")) {
            val changed = library.after("<page $page><card>new</card></page>").library
            assertFalse(page, checkNotNull(changed["sofa"]).enabled)
            assertEquals(page, listOf("start", "living_room"), changed.cards().flatMap { Cards.viewsOf(it.content) }.distinct().sortedByDescending { it })
        }
        val details = Library(views + module("details", "<section class=\"info\" data-view=\"info\"></section>")).after("<page title=\"Info\"><card>i</card></page>").library
        assertTrue("Malu's own details stay", checkNotNull(details["details"]).enabled)
        assertTrue(details.cards().any { Cards.viewsOf(it.content) == listOf("info-2") })
        val nameless = Library(views).after("<page bare>1</page>").library.after("<page bare>2</page>", wish().copy(asked = 2_000)).library
        assertEquals("pages without a name are not the same one", listOf("page", "page-2"), nameless.cards().filter { "bare" in it.content }.flatMap { Cards.viewsOf(it.content) })
    }

    @Test
    fun theStartKeepsItsPlaceAndHasNoWayBack() {
        val library = Library(views).after("<page id=\"start\" title=\"Home\"><card>new</card></page>").library
        assertEquals("start", startOf(library))
        assertEquals(listOf("garden", "kitchen"), library.views("back"))
        assertEquals(listOf("Home · Header", "Home"), library.cards().filter { Cards.viewsOf(it.content) == listOf("start") }.map { it.name })
        val bare = Library().after("<page title=\"One\" bare>1</page><page title=\"Two\" bare>2</page>").library
        assertEquals("one", startOf(bare.after("<page title=\"One\" bare>new</page>", wish().copy(asked = 2_000)).library))
        val changed = bare.after("<page title=\"Another name\" bare>new</page>", wish(about = About.Card(bare.cards().first().id)).copy(asked = 2_000)).library
        assertEquals("a page that is shown as a card changes in its place", listOf("Another name", "Two"), changed.cards().map { it.name })
        assertEquals("one", startOf(changed))
    }

    @Test
    fun aDashboardOfOnePageIsChangedAndNotDivided() {
        val cards = Library().after("<dashboard title=\"Home\"><card title=\"A\">a</card><card title=\"B\">b</card></dashboard>").library
        val changed = cards.after("<page title=\"Home\"><card title=\"A\">new</card></page>", wish().copy(asked = 2_000)).library
        assertEquals(listOf("Home · Header", "Home · A"), changed.cards().map { it.name })
        assertTrue(changed.cards().all { Cards.viewsOf(it.content).isEmpty() })
        val bare = Library().after("<dashboard><page title=\"Night\" bare>1</page></dashboard>").library
        val later = bare.after("<page title=\"Night\" bare>2</page>", wish().copy(asked = 2_000)).library
        assertEquals(listOf("<page title=\"Night\" bare>2</page>"), later.cards().map { it.content })
        assertEquals("it changes in its place", bare.blocks.map { it.id }, later.blocks.map { it.id })
        val divided = bare.after("<page title=\"Garden\" bare>3</page>", wish().copy(asked = 2_000)).library
        assertEquals("start", startOf(divided))
        assertEquals(listOf("Night", "Garden", "Menu"), divided.cards().map { it.name })
    }

    @Test
    fun aNewPageGetsAKeyInABarThatTheDashboardDrawsItselfAsWell() {
        val nav = "<nav class=\"dock\"><ul><li><a href=\"#\"><icon name=\"home\"></icon><span>Home</span></a></li>\n" +
            "<li><a href=\"#light\" aria-label=\"Light\"><icon name=\"lamp\" class=\"i\"></icon><span>Light</span></a></li></ul><button class=\"malu-settings\">x</button></nav>"
        val library = Library().after("<dashboard><page title=\"Home\">h</page><page title=\"Light\">l</page>$nav</dashboard>").library
        val joined = library.after("<page title=\"Küche\" icon=\"pot\"><card>k</card></page>", wish().copy(asked = 2_000)).library
        val bar = joined.cards().single { it.name == "Menu" }.content
        val key = "<li><a href=\"#kueche\" aria-label=\"Küche\" data-view-link=\"kueche\"><icon name=\"pot\"></icon><span>Küche</span></a></li></ul>"
        assertTrue(bar, key in bar)

        val changed = joined.after("<nav class=\"dock\"><a href=\"#light\">L</a><a href=\"#\">H</a></nav>").library
        assertEquals("a bar in an answer takes the place of the one there", 1, changed.cards().count { "<nav" in it.content })
        assertEquals("home", startOf(changed))
        val row = Library(views).after("<nav><a href=\"#kitchen\">K</a></nav>", wish(about = About.NewCard(), view = "start"))
        assertEquals("a row of links in a new card is no bar", this.bar, row.library["menu"])
        assertEquals("<card data-view=\"start\">\n<nav><a href=\"#kitchen\">K</a></nav>\n</card>", row.library[checkNotNull(row.shows)]?.content)
    }

    @Test
    fun aCardThatIsInSightChangesInItsPlaceAfterAWishForTheDashboard() {
        val answer = "<card title=\"Lights\">new</card><card title=\"More\">more</card>"
        val inKitchen = Library(views).after(answer, wish(view = "kitchen"))
        assertEquals("<card data-view=\"garden kitchen\" title=\"Lights\">new</card>", inKitchen.library["lights"]?.content)
        assertEquals("lights", inKitchen.shows)
        assertEquals("any other card is new", listOf("kitchen"), Cards.viewsOf(inKitchen.library.cards().single { it.name == "More" }.content))
        val long = "<section data-view=\"garden kitchen\"><div class=\"section-head\"><h2>Lights</h2></div><div class=\"grid\"></div></section>"
        assertEquals("so does one in the long form by its heading", long, Library(views).after(long, wish(view = "kitchen")).library["lights"]?.content)
        val elsewhere = Library(views).after(answer, wish(view = "start")).library
        assertEquals("one that is out of sight stays", views.single { it.id == "lights" }, elsewhere["lights"])
        val twice = Library(views + module("others", "<card title=\"Lights\" data-view=\"kitchen\">o</card>")).after(answer, wish(view = "kitchen")).library
        assertEquals("and so do two of the same name", 3, twice.cards().count { "Lights" in it.name || it.id == "others" })
        val new = Library(views).after(answer, wish(about = About.NewCard(), view = "kitchen")).library
        assertEquals("a new card is new", views.single { it.id == "lights" }, new["lights"])
    }

    @Test
    fun theStyleOrTheFunctionOfACardAloneJoinsIt() {
        val (shown, look, run) = listOf("<card title=\"A\">a</card>", "<style>.a { color: red }\n.b { color: red }</style>", "<script>one()</script>")
        val card = module("card", "$shown\n$look\n$run")
        fun after(answer: String) = withStyle(card).after(answer, wish(about = About.Card("card"))).library
        val part = "<style>.a { color: blue }</style>"
        assertEquals("a part of the look joins it", "$shown\n$look\n$run\n$part", after(part)["card"]?.content)
        val whole = "<style>.b { color: blue } .a { color: blue }</style>"
        assertEquals("all of it takes its place", "$shown\n$run\n$whole", after(whole)["card"]?.content)
        assertEquals("a function never runs twice", "$shown\n$look\n<script>two()</script>", after("<script>two()</script>")["card"]?.content)
        assertEquals("one with a name is for all", card, after("<style name=\"All\">.c {}</style>")["card"])
    }

    @Test
    fun whatTheUserSwitchedOffStaysOff() {
        val off = MaluStyle.blocks(texts).map { if (it.part == MaluStyle.Part.CHARTS.key) it.copy(enabled = false) else it }
        val answer = "<card title=\"A\">a</card><script>one()</script>"
        val library = Library(off).after(answer, wish(about = About.NewCard())).library
        assertEquals("a part of the style", off, library.blocks.filter { it.part != null })

        val mine = style("mine", "body { color: red }")
        val long = """<section class="grid"><button class="tile" data-entity="light.a">A</button></section>"""
        assertFalse("all of the style, where nothing needs it", MaluStyle.isIn(Library(listOf(mine)).after(long).library))
        assertFalse(MaluStyle.isIn(Library(listOf(mine)).after("<style>.a {}</style>").library))
        assertTrue("the short form needs it", MaluStyle.isOn(Library(listOf(mine)).after(answer).library))
        assertTrue("and so does a function", MaluStyle.isOn(Library(listOf(mine)).after("<script>one()</script>").library))

        val own = checkNotNull(MaluStyle.own(texts).copy(id = "own", content = ":root { --page: red }"))
        val dressed = Library(MaluStyle.blocks(texts).map { if (it.part == MaluStyle.OWN) own else it }).after("<dashboard><card>a</card><style>:root { --page: blue }</style></dashboard>").library
        assertEquals("the look of the former dashboard", false, dressed["own"]?.enabled)
        assertEquals(above(":root { --page: blue }"), dressed.own(BlockKind.STYLE).single { it.enabled }.content)
    }

    @Test
    fun aDashboardGoesWithTheFunctionsThatCameWithIt() {
        val bell = script("bell", "ha.on()", "Bell")
        val first = withStyle(bell).after("<dashboard><card title=\"A\">a</card><script>one()</script></dashboard>").library
        val second = first.after("<dashboard><card title=\"B\">b</card><script>two()</script></dashboard>", wish().copy(asked = 2_000)).library
        assertEquals(listOf("ha.on()", "ha.script((draw, ha) => {\ntwo()\n});\n"), second.own(BlockKind.SCRIPT).filter { it.enabled }.map { it.content })
        val more = first.after("<card title=\"B\">b</card>", wish().copy(asked = 2_000)).library
        assertEquals("as long as a card of it is there they stay", 2, more.own(BlockKind.SCRIPT).count { it.enabled })
    }

    @Test
    fun aStyleTakesThePlaceOfTheOneItWasMadeFrom() {
        val look = style("look", ":root { --page: red }", "Look")
        val library = Library(views + look)
        assertEquals(above(":root { --page: blue }"), library.after("<style>:root { --page: blue }</style>").library["look"]?.content)
        val part = library.after("<style>:root { --ink: blue }</style>").library
        assertEquals("one that lacks something of it adds to it", listOf(look.content, above(":root { --ink: blue }")), part.own(BlockKind.STYLE).map { it.content })
        val pasted = library.after("<style>:root { --page: blue }</style>", wish(text = "")).library
        assertEquals("a style from anywhere else adds to it", listOf(look.content, above(":root { --page: blue }")), pasted.own(BlockKind.STYLE).map { it.content })
        val long = Library(listOf(style("look", "/**/ .a { color: red } ".repeat(1_000), "Look")))
        assertEquals("one too long to hand over stays", 2, long.after("<style>.a { color: blue }</style>").library.own(BlockKind.STYLE).size)
        assertEquals("also if it happens to have the same name", 2, long.after("<style name=\"Look\">.b {}</style>").library.own(BlockKind.STYLE).size)
        val named = Library(listOf(look, style("other", ".o {}", "Other"))).after("<style name=\"Other\">.p {}</style><style>.q {}</style>").library
        assertEquals(listOf(look.content, above(".p {}"), above(".q {}")), named.own(BlockKind.STYLE).map { it.content })
        val again = named.after("<style name=\"Other\">.r {}</style>").library
        assertEquals("an answer finds it again", listOf(look.content, above(".r {}"), above(".q {}")), again.own(BlockKind.STYLE).map { it.content })
        assertEquals("and is handed over without what lies around it", "<style name=\"Other\">\n.r {}\n</style>", Pieces.written(checkNotNull(again["other"])))
        val empty = Block(id = "own", kind = BlockKind.STYLE, name = "Own", content = "/* a hint */", part = MaluStyle.OWN)
        assertEquals("the empty one made for it is filled", above(".q {}"), Library(listOf(empty)).after("<style>.q {}</style>").library.blocks.single().content)
        assertNull("a style leaves the cards alone", library.after("<style>.q {}</style>", wish(view = "nowhere")).shows)
    }

    @Test
    fun aWishForOneStyleOrFunctionChangesJustThatOne() {
        val (look, other) = style("look", ".a { color: red }", "Look").copy(enabled = false) to style("other", ".b {}", "Other")
        val (bell, light) = script("bell", "ha.on()", "Bell") to script("light", "ha.call()", "Light")
        val library = Library(listOf(look, other, bell, light))
        fun after(id: String, answer: String) = library.after(answer, wish(about = About.Dashboard(id))).library
        val styled = after("look", "<style>.a { color: blue }</style>")
        assertEquals(above(".a { color: blue }"), styled["look"]?.content)
        assertEquals("one that was off is on, as the answer would not show", true, styled["look"]?.enabled)
        assertEquals("a part of it joins it", listOf(look.content, other.content, above(".c {}")), after("look", "<style>.c {}</style>").own(BlockKind.STYLE).map { it.content })
        val run = after("bell", "<script>two()</script>").own(BlockKind.SCRIPT)
        assertEquals(listOf("ha.script((draw, ha) => {\ntwo()\n});\n", light.content), run.map { it.content })
        val named = after("bell", "<script name=\"Light\">three()</script>").own(BlockKind.SCRIPT)
        assertEquals("a name says which", listOf(bell.content, "ha.script((draw, ha) => {\nthree()\n});\n"), named.map { it.content })
        val long = style("look", "/**/ .a { color: red } ".repeat(1_000), "Look")
        assertEquals("however long it is", above(".a { color: blue }"), Library(listOf(long)).after("<style name=\"Look\">.a { color: blue }</style>", wish(about = About.Dashboard("look"))).library.blocks.single().content)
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
        for (words in listOf(
            "Make the lights <3 warmer, at 5 < 6 lamps", "Zeig mir {Temperatur}: draußen", "Make the <div> with the clock larger",
            "for the kitchen (upstairs) and if (when it is dark) let me have more light", "const is a word (or not)",
            "```yaml\ntype: custom:button-card\nlabel: <div>Hi</div>\n```", "```json\n{ \"a\": \"<p>b</p>\" }\n```", "```\n\n```",
        )) assertFalse(words, holdsCode(words))
        assertNull(Library().answered(wish(), texts))
        assertEquals("<style>\n:root { --page: #fff; }\n</style>", Markup.codeIn("```css\n:root { --page: #fff; }\n```"))
        assertEquals("<style>\n/* a */\n.tile:hover { color: red }\n</style>", Markup.codeIn("/* a */\n.tile:hover { color: red }"))
        assertEquals("<script>\ndraw(() => { x: 1 })\n</script>", Markup.codeIn("```js\ndraw(() => { x: 1 })\n```"))
        assertEquals("<card>a</card>\n<style>b</style>", Markup.codeIn("One:\n```html\n<card>a</card>\n```\nand\n```html\n<style>b</style>\n```"))
        assertEquals(
            "<p>Hi</p>\n<style>p {}</style>",
            Markup.codeIn("<!DOCTYPE html>\n<html><head><title>T</title><style>p {}</style></head><body class=\"a\"><p>Hi</p></body></html>"),
        )
        val apart = "```html\n<html><body><p>Hi</p></body></html>\n```\n```js\ndraw(() => {})\n```"
        assertEquals("what stands in a block of its own stays", "<p>Hi</p>\n<script>\ndraw(() => {})\n</script>", Markup.codeIn(apart))
    }

    @Test
    fun codeCountsFromItsFirstLineOnWhateverItBeginsWith() {
        for (code in listOf("<h2>Title</h2>\n<card>a</card>", "<p>Hi <b>you</b></p>", "<a href=\"#x\">x</a>", "<!-- a -->\n<img src=\"x\">\n<card>a</card>", "<canvas></canvas><script>x()</script>")) {
            assertEquals(code, code, Markup.codeIn(code))
            assertEquals(code, code, Markup.codeIn("Here:\n```html\n$code\n```\nThat is it."))
        }
        assertEquals("<card>a</card>", Markup.codeIn("Here it is: <card>a</card>"))
        val script = "const box = document.querySelector(\"#x\");\nbox.innerHTML = `<div class=\"a\">b</div>`;"
        assertEquals("a function may write elements itself", "<script>\n$script\n</script>", Markup.codeIn(script))
        assertEquals("<script>\n$script\n</script>", Markup.codeIn("```javascript\n$script\n```"))
        assertEquals("<script>\n// one\nha.on(\"a.b\", x)\n</script>", Markup.codeIn("// one\nha.on(\"a.b\", x)"))
        val style = "/* <div> */\n.a::after { content: \"<p>\" }"
        assertEquals("and a style may speak of them", "<style>\n$style\n</style>", Markup.codeIn("```css\n$style\n```"))
        assertEquals("the language says less than the code", "<card>a</card>", Markup.codeIn("```js\n<card>a</card>\n```"))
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
