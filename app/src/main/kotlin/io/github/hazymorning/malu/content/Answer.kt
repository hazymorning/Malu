package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.attr
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.util.onOneLine
import io.github.hazymorning.malu.util.shortened

/** A library with an answer in it, and the card that the dashboard then opens with. */
class Answered(val library: Library, val shows: String?)

/** Whether [text] holds something to put on a dashboard. */
fun holdsCode(text: String): Boolean = Markup.codeIn(text) != null

/**
 * This library with what an AI wrote for [wish] where it belongs: cards, a page, a whole dashboard, styles or functions,
 * told by the elements at the top of the code. Null as long as there is no code.
 */
fun Library.answered(wish: Wish, texts: Cards.Texts): Answered? {
    val code = wish.answer?.let(Markup::codeIn) ?: return null
    return Placing(this, wish, texts).place(Markup.top(code).filter { it.name.isNotEmpty() })
}

/**
 * The user's own styles or functions as the message for an AI holds them. Many of them would drown the wish, so they are
 * left out from some length on.
 */
internal fun Library.handedOver(kind: BlockKind): List<Block> =
    enabled(kind).filterNot { MaluStyle.isMalu(it) || Pieces.isEmpty(it) }.takeIf { own -> own.sumOf { it.content.length } <= MOST_OWN }.orEmpty()

private const val MOST_OWN = 8_000

/** Styles and functions between their block and the element that an AI knows them by. */
internal object Pieces {
    private const val OPEN = "ha.script((draw, ha) => {\n"
    private const val CLOSE = "\n});"
    private val COMMENT = Regex("""/\*[\s\S]*?\*/""")

    fun isEmpty(block: Block): Boolean = block.content.replace(COMMENT, "").isBlank()

    fun written(block: Block): String {
        val tag = if (block.kind == BlockKind.STYLE) "style" else "script"
        val code = block.content.trim()
        val inner = if (code.startsWith(OPEN) && code.endsWith(CLOSE)) code.removePrefix(OPEN).removeSuffix(CLOSE) else code
        return "<$tag${attr("name", block.name)}>\n$inner\n</$tag>"
    }

    /** A function draws anew whenever something changes that it has read, which the wrap around it sees to. */
    fun read(kind: BlockKind, code: String): String {
        val inner = code.trim('\n', '\r').trimEnd()
        return if (kind == BlockKind.STYLE || "ha.script(" in inner) "$inner\n" else "$OPEN$inner$CLOSE\n"
    }
}

private class Placing(private var library: Library, private val wish: Wish, private val texts: Cards.Texts) {
    private var made = 0
    private var shows: String? = null

    fun place(top: List<Element>): Answered? {
        val dashboard = top.firstOrNull { it.name == "dashboard" }
        val parts = if (dashboard == null) top else Markup.top(dashboard.inner) + top.filter { it.name in ASIDE }
        // A style or a script with a name stands for itself, and so does each one without a card or a page beside it.
        val alone = parts.all { it.name in ASIDE }
        val pages = parts.filter { it.name == "page" }
        val whole = !alone && (dashboard != null || pages.size > 1 || pages.isNotEmpty() && library.cards().isEmpty())
        val page = pages.firstOrNull().takeIf { !whole }
        val (own, rest) = parts.partition { it.name in ASIDE && (alone || whole || it["name"] != null || page?.isBare() == false) }
        if (rest.isEmpty() && own.isEmpty()) return null
        when {
            rest.isEmpty() -> Unit
            whole -> replaceDashboard(dashboard?.get("title"), rest, own)
            page != null -> join(page, rest - page)
            else -> placeCards(cardsIn(rest))
        }
        placeOwn(BlockKind.STYLE, own.filter { it.name == "style" }, isNew = whole)
        placeOwn(BlockKind.SCRIPT, own.filter { it.name == "script" }, isNew = false)
        val complete = if (own.any { it.name == "script" } || rest.isNotEmpty()) library.withMaluStyle(texts) else library
        return Answered(complete, shows ?: aim()?.id ?: inView(wish.view).firstOrNull()?.id)
    }

    private fun aim(): Block? = (wish.about as? Wish.About.Card)?.let { library[it.id] }

    private fun inView(view: String?): List<Block> = library.cards().filter { view != null && view in Cards.viewsOf(it.content) }

    /** The same answer to the same wish always makes the same blocks, so that a card keeps its place in the page. */
    private fun block(kind: BlockKind, name: String?, content: String): Block {
        val called = name ?: wish.text.onOneLine().ifEmpty { null }?.shortened(MOST_NAME) ?: texts(KINDS.getValue(kind))
        return Block(id = "wish-${wish.asked.toString(36)}-${made++}", kind = kind, name = called, content = content)
    }

    private fun add(blocks: List<Block>, after: String?) {
        var last = after
        for (block in blocks) {
            library = library.with(block, last)
            last = block.id
        }
        shows = shows ?: blocks.firstOrNull()?.id
    }

    private fun change(id: String, transform: (Block) -> Block) {
        library = library.copy(blocks = library.blocks.map { if (it.id == id) transform(it) else it })
    }

    private class Card(val title: String?, val html: String)

    /**
     * The cards in [elements], each with the style and the script beside it, which count for that card alone. What lies
     * loose between two cards is one of its own.
     */
    private fun cardsIn(elements: List<Element>): List<Card> {
        val groups = mutableListOf<MutableList<Element>>()
        for (element in elements) {
            val group = groups.lastOrNull()
            val joins = group != null && (element.name in ASIDE || group.all { it.name in ASIDE } || element.name != "card" && group.none { it.name == "card" })
            if (joins) group += element else groups += mutableListOf(element)
        }
        return groups.map { group ->
            val (aside, shown) = group.partition { it.name in ASIDE }
            val html = shown.joinToString("\n") { it.outer }
            val bare = shown.none { it.name == "card" || it.name in EVERYWHERE } && !Markup.isLong(html)
            Card(shown.firstNotNullOfOrNull { it["title"] }?.let(Markup::plain), (listOf(if (bare) "<card>\n$html\n</card>" else html) + aside.map { it.outer }).joinToString("\n"))
        }
    }

    private fun placeCards(cards: List<Card>) {
        val former = aim()
        val place = library.placeOf(former?.id ?: (wish.about as? Wish.About.NewCard)?.after, wish.view)
        val placed = cards.map { it.title to if (place.views.isEmpty() || Cards.viewsOf(it.html).isNotEmpty()) it.html else Cards.inViews(it.html, place.views) }
        if (former == null) return add(placed.map { (title, html) -> block(BlockKind.MODULE, title, html) }, place.after)
        val (title, html) = placed.first()
        // The name often says more than the title, such as the room.
        change(former.id) { it.copy(name = title?.takeUnless { new -> new in it.name } ?: it.name, content = html, enabled = true) }
        shows = former.id
        add(placed.drop(1).map { (other, content) -> block(BlockKind.MODULE, other, content) }, former.id)
    }

    /** What the new dashboard shows takes the place of all cards; they stay in the library, switched off. */
    private fun replaceDashboard(title: String?, parts: List<Element>, own: List<Element>) {
        val former = library.cards().mapTo(HashSet()) { it.id }
        // A look of its own goes with the cards that it was made for.
        if (own.any { it.name == "style" }) library.enabled(BlockKind.STYLE).filterNot { MaluStyle.isMalu(it) || Pieces.isEmpty(it) }.mapTo(former) { it.id }
        library = library.copy(blocks = library.blocks.map { if (it.id in former) it.copy(enabled = false) else it })
        val bar = parts.firstOrNull { it.name == "nav" }
        val pages = parts.filter { it.name == "page" }.ifEmpty { listOf(asPage(title, parts - setOfNotNull(bar))) }
        val taken = mutableSetOf<String>()
        val addresses = pages.map { page ->
            val wanted = addressOf(page, taken.size + 1)
            generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted-$it" }.first(taken::add)
        }
        val several = pages.size > 1
        val start = addresses.first()
        val modules = pages.zip(addresses).flatMapIndexed { index, (page, address) ->
            modulesOf(page, address.takeIf { several }, back = start.takeIf { index > 0 })
        }.toMutableList()
        val withBar = bar == null && several && !pages.first().isBare()
        if (bar != null) {
            val styles = own.filter { it.name == "style" }.joinToString("\n") { it.inner }
            // A bar that the dashboard draws itself stays as it is; any other one looks as Malu's.
            val drawn = bar["class"] != null || "<style" in bar.inner || NAV_RULE.containsMatchIn(styles)
            modules += block(BlockKind.MODULE, texts(R.string.example_menu), if (drawn) bar.outer else bar.outer.replaceFirst("<nav", """<nav class="menu-bar""""))
        }
        if (withBar) modules += bar(pages.zip(addresses).take(MOST_KEYS).mapIndexed { index, (page, address) -> key(page, address, index == 0) })
        // The page starts with the view of the link to "#", wherever that lies.
        else if (several) modules[0] = modules[0].copy(content = modules[0].content + "\n" + """<a href="#" data-view-link="$start" hidden></a>""")
        add(modules, null)
    }

    private fun asPage(title: String?, parts: List<Element>): Element {
        val inner = parts.joinToString("\n") { it.outer }
        return Element("page", mapOf("title" to title.orEmpty()), inner, inner)
    }

    private fun Element.isBare() = "bare" in attributes

    private fun addressOf(page: Element, number: Int) =
        (page["id"] ?: page["title"])?.let { Markup.address(Markup.plain(it)) }?.ifEmpty { null } ?: "$PAGE-$number"

    /**
     * The modules of [page] in its [view]: a head and its cards, or for a bare one just what it holds with what stands
     * [beside] it. [back] is the start that a key leads back to.
     */
    private fun modulesOf(page: Element, view: String?, back: String?, beside: List<Element> = emptyList()): List<Block> {
        val title = page["title"]
        val name = title?.let(Markup::plain)
        fun module(part: String?, html: String) =
            block(BlockKind.MODULE, listOfNotNull(name, part).joinToString(" · ").ifEmpty { null }, if (view == null) html else Cards.inViews(html, listOf(view)))
        if (page.isBare()) return listOf(module(null, (listOf(page) + beside).joinToString("\n") { it.outer }))
        return listOfNotNull(
            back?.let { module(texts(R.string.example_back), backBar(it)) },
            title?.let { module(texts(R.string.example_header), """<header class="greeting">""" + "\n  <h1>$it</h1>\n</header>") },
        ) + cardsIn(Markup.top(page.inner) + beside).map { module(it.title, it.html) }
    }

    private fun backBar(start: String) = """<div class="top">""" + "\n  " +
        """<a class="round key" href="#" data-view-link="$start" data-back${attr("aria-label", texts(R.string.example_back))}>${Cards.icon("back")}</a>""" + "\n</div>"

    private fun key(page: Element, address: String, isStart: Boolean): String {
        val label = page["title"] ?: address
        return """<a href="#${if (isStart) "" else address}" data-view-link="$address" aria-label="$label">${Cards.icon(page["icon"] ?: if (isStart) "home" else "dots")}</a>"""
    }

    private fun bar(keys: List<String>) = block(
        BlockKind.MODULE, texts(R.string.example_menu),
        (listOf("""<nav class="menu-bar"${attr("aria-label", texts(R.string.example_main_menu))}>""") + (keys + settingsKey()).map { "  $it" } + "</nav>").joinToString("\n"),
    )

    private fun settingsKey() = """<button class="malu-settings"${attr("aria-label", texts(R.string.example_settings))}>${Cards.icon("gear")}</button>"""

    /**
     * One [page] joins the dashboard. If that already has one at the same address, the new one takes its place; else it gets
     * a key in the menu bar.
     */
    private fun join(page: Element, beside: List<Element>) {
        val address = addressOf(page, 1)
        if (library.cards().none { Cards.viewsOf(it.content).isNotEmpty() }) divide()
        val start = startOf(library) ?: Examples.START
        val former = inView(address)
        val bars = former.filter { BACK in it.content }
        for (card in former) {
            val others = Cards.viewsOf(card.content) - address
            change(card.id) {
                when {
                    card in bars && !page.isBare() -> it
                    others.isEmpty() -> it.copy(enabled = false)
                    else -> it.copy(content = Cards.inViews(it.content, others))
                }
            }
        }
        val shared = if (page.isBare() || bars.isNotEmpty()) null else library.cards().firstOrNull { BACK in it.content && Cards.viewsOf(it.content).size > 1 }
        shared?.let { bar -> change(bar.id) { it.copy(content = Cards.inViews(it.content, Cards.viewsOf(it.content) + address)) } }
        val needsBack = address != start && bars.isEmpty() && shared == null
        add(modulesOf(page, address, start.takeIf { needsBack }, beside), former.lastOrNull()?.id)
        if (former.isEmpty()) addKey(page, address, start)
    }

    /** A dashboard without views gets its first: what it shows so far becomes the start. */
    private fun divide() {
        for (card in library.cards()) {
            if (Markup.top(card.content).firstOrNull { it.name.isNotEmpty() }?.name in EVERYWHERE) continue
            change(card.id) { it.copy(content = Cards.inViews(it.content, listOf(Examples.START))) }
        }
    }

    private fun addKey(page: Element, address: String, start: String) {
        val bar = library.cards().firstOrNull { MENU_BAR.containsMatchIn(it.content) }
        if (bar == null) {
            val home = Element("page", mapOf("title" to texts(R.string.wish_start), "icon" to "home"), "", "")
            return add(listOf(bar(listOf(key(home, start, isStart = true), key(page, address, isStart = false)))), null)
        }
        change(bar.id) {
            // The settings stay the last key.
            val at = SETTINGS_KEY.find(it.content)?.range?.first ?: it.content.lastIndexOf("</nav>")
            if (at < 0) it else it.copy(content = it.content.take(at) + key(page, address, isStart = false) + "\n  " + it.content.drop(at))
        }
    }

    /**
     * Styles or functions of their own. One takes the place of the block with the same name; a style without a name takes that
     * of the only one that the message held. Any other goes after the rest, so that its rules win, as those of a new dashboard do.
     */
    private fun placeOwn(kind: BlockKind, elements: List<Element>, isNew: Boolean) {
        val known = if (isNew) emptyList() else library.blocks.filter { it.kind == kind && !MaluStyle.isMalu(it) }
        val named = elements.filter { it["name"] != null }
        val nameless = (elements - named.toSet()).joinToString("\n\n") { it.inner.trim('\n', '\r').trimEnd() }.ifBlank { null }
        for (element in named) {
            val name = Markup.plain(checkNotNull(element["name"]))
            place(kind, element.inner, known.firstOrNull { it.name == name }, name)
        }
        if (nameless == null) return
        val handed = wish.about == Wish.About.Dashboard && wish.text.isNotEmpty() && kind == BlockKind.STYLE && !isNew
        val only = if (handed) library.handedOver(kind).singleOrNull() else null
        place(kind, nameless, only ?: library.enabled(kind).firstOrNull { it.part == MaluStyle.OWN && Pieces.isEmpty(it) }, null)
    }

    private fun place(kind: BlockKind, code: String, former: Block?, name: String?) {
        val content = Pieces.read(kind, code)
        if (former != null) change(former.id) { it.copy(content = content, enabled = true) } else library = library.with(block(kind, name, content), null)
    }

    private companion object {
        val ASIDE = setOf("style", "script")
        val KINDS = mapOf(BlockKind.MODULE to R.string.wish_card, BlockKind.STYLE to R.string.wish_style, BlockKind.SCRIPT to R.string.wish_function)

        /** What stands beside the cards in every view. */
        val EVERYWHERE = setOf("nav", "aside", "dialog", "template", "svg")
        val NAV_RULE = Regex("""(?:^|[\s,>}])nav(?![\w-])""")
        val MENU_BAR = Regex("""<nav\b[^>]*\bclass="[^"]*\bmenu-bar\b""")
        val SETTINGS_KEY = Regex("""<\w+\b[^>]*\bmalu-settings\b""")
        const val BACK = "data-back"
        const val PAGE = "page"
        const val MOST_KEYS = 4
        const val MOST_NAME = 40
    }
}

/** The view that the dashboard starts with, as the page finds it: that of the link to "#", else of the first link. */
internal fun startOf(library: Library): String? {
    val links = library.cards().flatMap { card -> VIEW_LINK.findAll(card.content).map { it.value }.toList() }
    return (links.firstOrNull { "href=\"#\"" in it } ?: links.firstOrNull())?.let { VIEW.find(it) }?.groupValues?.get(1)
}

private val VIEW_LINK = Regex("""<\w+\b[^>]*\bdata-view-link="[^>]*>""")
private val VIEW = Regex("""\bdata-view-link="([^"]*)"""")
