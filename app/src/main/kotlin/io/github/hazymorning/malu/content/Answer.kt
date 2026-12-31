package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.attr
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.util.onOneLine
import io.github.hazymorning.malu.util.shortened

/** A library with the answer to [wish] in it, the card that the dashboard then opens with, and whether it takes the place of all cards. */
class Answered(val wish: Wish, val library: Library, val shows: String?, val replacesAll: Boolean)

/** Whether [text] holds something to put on a dashboard. */
fun holdsCode(text: String): Boolean = Markup.codeIn(text) != null

/**
 * This library with what an AI wrote for [wish] where it belongs: cards, pages, a whole dashboard, styles or functions, told
 * by the elements at the top of the code. Null as long as there is no code.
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
    const val OWN_LAYER = "@layer own "

    private class Frame(val mark: String, opening: String, val end: String) {
        val start = mark + opening
    }

    // A function draws anew whenever something changes that it has read. The rules of a style win over Malu's, however plain
    // their selectors are.
    private val FRAMES = mapOf(
        BlockKind.SCRIPT to Frame("ha.script(", "(draw, ha) => {\n", "\n});"),
        BlockKind.STYLE to Frame(OWN_LAYER, "{\n", "\n}"),
    )
    private val COMMENT = Regex("""/\*[\s\S]*?\*/""")

    /** What a rule is for and what it sets. */
    private val NAME = Regex("""(?<=^|[{};])[^{};:]+(?=[{:])""")

    fun isEmpty(block: Block): Boolean = block.content.replace(COMMENT, "").isBlank()

    fun written(block: Block): String {
        val tag = if (block.kind == BlockKind.STYLE) "style" else "script"
        return "<$tag${attr("name", block.name)}>\n${codeIn(block)}\n</$tag>"
    }

    fun codeIn(block: Block): String {
        val code = block.content.trim()
        val frame = FRAMES.getValue(block.kind)
        return if (code.startsWith(frame.start) && code.endsWith(frame.end)) code.removePrefix(frame.start).removeSuffix(frame.end) else code
    }

    fun read(kind: BlockKind, code: String): String {
        val inner = code.trim('\n', '\r').trimEnd()
        val frame = FRAMES.getValue(kind)
        return if (frame.mark in inner) "$inner\n" else "${frame.start}$inner${frame.end}\n"
    }

    /** The style [css] for the pages alone that lie at these [views]. */
    fun within(views: List<String>, css: String): String =
        "@scope (${views.joinToString(", ") { ":root[data-view=\"$it\"]" }}) {\n${css.trim('\n', '\r').trimEnd()}\n}"

    /** Whether the style [css] sets all that [former] does, so that nothing is lost where it takes its place. */
    fun covers(css: String, former: String): Boolean = namesIn(css).containsAll(namesIn(former))

    private fun namesIn(css: String): Set<String> = NAME.findAll(css.replace(COMMENT, "")).mapTo(HashSet()) { it.value.trim() }
}

private class Placing(private var library: Library, private val wish: Wish, private val texts: Cards.Texts) {
    private val before = library

    /** The card that the wish is about, until something took its place. */
    private var aim = (wish.about as? Wish.About.Card)?.let { library[it.id] }
    private var made = 0
    private var shows: String? = null

    fun place(top: List<Element>): Answered? {
        val dashboard = top.firstOrNull { it.name == "dashboard" }
        val parts = if (dashboard == null) top else Markup.top(dashboard.inner).filter { it.name.isNotEmpty() } + top.filter { it.name in ASIDE }
        if (parts.isEmpty()) return null
        val alone = parts.all { it.name in ASIDE }
        val whole = !alone && (dashboard != null || library.cards().isEmpty() && parts.any { it.name == "page" })
        val dressed = aim?.takeIf { card -> alone && Markup.top(card.content).any { it.name == "card" || it.name == "page" } }
        // A style or a function with a name counts for all of the dashboard, any other one for what stands beside it.
        val (own, rest) = parts.partition { it.name in ASIDE && (it["name"] != null || whole || alone && dressed == null) }
        bringStyle(parts)
        when {
            rest.isEmpty() -> Unit
            whole -> replaceDashboard(dashboard?.get("title"), rest, own)
            dressed != null -> dress(dressed, rest)
            else -> placeParts(rest)
        }
        for ((tag, kind) in ASIDE) placeOwn(kind, own.filter { it.name == tag }, isNew = whole && kind == BlockKind.STYLE)
        letGo()
        if (MaluStyle.isOn(library)) library = MaluStyle.added(library, MaluStyle.missingMusic(library), texts)
        return Answered(wish, library, shows ?: aim?.id ?: inView(wish.view).firstOrNull()?.id, replacesAll = whole && before.cards().isNotEmpty())
    }

    /**
     * What Malu draws needs its style. A dashboard without any stylesheet gets it, and one that has only its own as soon as
     * something in the short form or a function joins it. Of a style that is on, what the user switched off stays off.
     */
    private fun bringStyle(parts: List<Element>) {
        val isOn = listOf(BlockKind.STYLE, BlockKind.SCRIPT).all { kind -> library.enabled(kind).any(MaluStyle::isMalu) }
        val hasNone = library.of(BlockKind.STYLE).isEmpty()
        val asks = parts.any { it.name == "script" || it.name != "style" && (hasNone || !Markup.isLong(it.outer)) }
        if (asks && !isOn) library = library.withMaluStyle(texts)
    }

    /** Styles and functions go with the last of the cards that came in the same answer. */
    private fun letGo() {
        val gone = before.cards().mapNotNullTo(HashSet(), ::answerOf) - library.cards().mapNotNull(::answerOf).toSet()
        switchOff { it.kind != BlockKind.MODULE && answerOf(it) in gone }
    }

    private fun answerOf(block: Block): String? = block.id.takeIf { it.startsWith(ANSWER) }?.substringBeforeLast('-')

    private fun inView(view: String?): List<Block> = library.cards().filter { view != null && view in Cards.viewsOf(it.content) }

    private fun views(): Set<String> = library.cards().flatMapTo(LinkedHashSet()) { Cards.viewsOf(it.content) }

    private fun leadOf(block: Block): Element? = Markup.top(block.content).firstOrNull { it.name.isNotEmpty() }

    /** The same answer to the same wish always makes the same blocks, so that a card keeps its place in the page. */
    private fun block(kind: BlockKind, name: String?, content: String): Block {
        val called = name ?: wish.text.onOneLine().ifEmpty { null }?.shortened(MOST_NAME) ?: texts(KINDS.getValue(kind))
        return Block(id = "$ANSWER${wish.asked.toString(36)}-${made++}", kind = kind, name = called, content = content)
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

    private fun switchOff(which: (Block) -> Boolean) {
        library = library.copy(blocks = library.blocks.map { if (it.enabled && which(it)) it.copy(enabled = false) else it })
    }

    /** [html] takes the place of [former]. A name often says more than the [title], such as the room. */
    private fun replace(former: Block, title: String?, html: String) {
        change(former.id) { it.copy(name = title?.takeUnless { new -> new in it.name } ?: it.name, content = withStart(html, listOf(former)), enabled = true) }
        shows = shows ?: former.id
    }

    /** [html] with the link that tells where the dashboard starts, if that lay in what [html] takes the place of. */
    private fun withStart(html: String, former: List<Block>): String {
        val link = former.firstNotNullOfOrNull { START_LINK.find(it.content) }?.value
        return if (link == null || START_LINK.containsMatchIn(html)) html else "$html\n$link"
    }

    /** Only the style or the function of a card came back, as for a small change. */
    private fun dress(card: Block, asides: List<Element>) {
        val kept = Markup.top(card.content).filterNot { old ->
            asides.any { it.name == old.name && (it.name == "script" || Pieces.covers(it.inner, old.inner)) }
        }
        replace(card, null, (kept + asides).joinToString("\n") { it.outer })
    }

    /** Pages, a bar and cards, each with what stands beside. The pages go first, as the dashboard opens with what was placed first. */
    private fun placeParts(parts: List<Element>) {
        val bar = barOf()
        val leads = setOfNotNull("page", "card", "nav".takeIf { if (aim == null) wish.about is Wish.About.Dashboard else aim?.id == bar?.id })
        val runs = parts.runs { run, next ->
            val lead = run.firstOrNull { it.name in leads }?.name
            next.name in leads && lead != null && (next.name != lead || lead != "card" && run.last().name != lead)
        }
        val (paged, rest) = runs.partition { run -> run.any { it.name == "page" } }
        val (bars, cards) = rest.partition { run -> "nav" in leads && run.any { it.name == "nav" } }
        paged.forEach(::joinPages)
        bars.forEach { placeBar(it, bar) }
        if (cards.isNotEmpty()) placeCards(cards.flatten())
    }

    private fun placeBar(run: List<Element>, former: Block?) {
        val (asides, shown) = run.partition { it.name in ASIDE }
        val name = texts(R.string.example_menu)
        placeBeside(asides, name, emptyList())
        val html = shown.joinToString("\n") { if (it.name == "nav") asBar(it, startOf(library)) else it.outer }
        if (former == null) add(listOf(block(BlockKind.MODULE, name, html)), null) else replace(former, null, html)
    }

    /** These elements in runs: a new one begins where [parts] tells so for the run and what follows it. */
    private inline fun List<Element>.runs(parts: (List<Element>, Element) -> Boolean): List<List<Element>> {
        val runs = mutableListOf<MutableList<Element>>()
        for (element in this) if (runs.isEmpty() || parts(runs.last(), element)) runs += mutableListOf(element) else runs.last() += element
        return runs
    }

    /** Styles and functions named after what they stand beside; a style counts for the pages at these [views] alone, if there are any. */
    private fun placeBeside(asides: List<Element>, name: String?, views: List<String>) {
        for ((tag, kind) in ASIDE) {
            val code = codeOf(asides.filter { it.name == tag }) ?: continue
            place(kind, if (kind == BlockKind.STYLE && views.isNotEmpty()) Pieces.within(views, code) else code, null, name)
        }
    }

    private fun codeOf(elements: List<Element>): String? = elements.joinToString("\n\n") { it.inner.trim('\n', '\r').trimEnd() }.ifBlank { null }

    private class Card(val title: String?, heading: String?, val html: String) {
        val name = title ?: heading
    }

    /**
     * The cards in [elements], each with the style and the script beside it, which count for that card alone. What lies
     * loose between two cards is one of its own.
     */
    private fun cardsIn(elements: List<Element>): List<Card> {
        val groups = elements.runs { group, next ->
            next.name !in ASIDE && group.any { it.name !in ASIDE } && (next.name == "card" || group.any { it.name == "card" })
        }
        return groups.map { group ->
            val (asides, shown) = group.partition { it.name in ASIDE }
            val html = shown.joinToString("\n") { it.outer }
            val isLoose = shown.none { it.name == "card" || it.name in BESIDE } && !Markup.isLong(html)
            val title = shown.firstNotNullOfOrNull { it["title"] }?.let(Markup::plain)
            Card(title, headingIn(html), (listOf(if (isLoose) "<card>\n$html\n</card>" else html) + asides.map { it.outer }).joinToString("\n"))
        }
    }

    private fun headingIn(html: String): String? = HEADING.find(html)?.groupValues?.get(1)?.let(Markup::plain)?.trim()?.ifEmpty { null }

    private fun Block.isCalled(title: String): Boolean =
        name == title || name.endsWith(" · $title") || (leadOf(this)?.get("title")?.let(Markup::plain) ?: headingIn(content)) == title

    /**
     * One card takes the place of the one that the wish is about. After a wish for the dashboard, each takes that of the only
     * one in sight with its title. Any other is new.
     */
    private fun placeCards(elements: List<Element>) {
        val cards = cardsIn(elements)
        val target = aim.also { aim = null }
        val place = library.placeOf(target?.id ?: (wish.about as? Wish.About.NewCard)?.after, wish.view)
        val inSight = library.cards().filter { wish.about is Wish.About.Dashboard && (wish.view == null || wish.view in Cards.viewsOf(it.content)) }
        val changed = target?.let { former -> cards.firstOrNull { it.name != null && former.isCalled(it.name) } ?: cards.first() }
        val added = cards.mapNotNull { card ->
            val former = if (card === changed) target else card.name?.let { name -> inSight.singleOrNull { it.isCalled(name) } }
            val views = if (former == null) place.views else Cards.viewsOf(former.content)
            val html = if (views.isEmpty() || Cards.viewsOf(card.html).isNotEmpty()) card.html else Cards.inViews(card.html, views)
            if (former == null) block(BlockKind.MODULE, card.name, html) else null.also { replace(former, card.title, html) }
        }
        add(added, place.after)
    }

    /** What the new dashboard shows takes the place of all cards; they stay in the library, switched off. */
    private fun replaceDashboard(title: String?, parts: List<Element>, own: List<Element>) {
        val former = library.cards().mapTo(HashSet()) { it.id }
        // A look of its own goes with the cards that it was made for.
        val css = codeOf(own.filter { it.name == "style" })
        switchOff { it.id in former || css != null && it.kind == BlockKind.STYLE && !MaluStyle.isMalu(it) && !Pieces.isEmpty(it) }

        val bar = parts.firstOrNull { it.name == "nav" }
        val shown = (parts - setOfNotNull(bar)).let { rest -> if (rest.any { it.name == "page" }) rest else listOf(asPage(title, rest)) }
        val pages = LinkedHashMap<Element, String>()
        for (page in shown) if (page.name == "page") pages[page] = free(addressOf(page) ?: PAGE, pages.values)
        val several = pages.size > 1
        val start = pages.values.first()
        val modules = shown.runs { run, next -> next.name == "page" || run.last().name == "page" }.flatMap { run ->
            val view = pages[run.first()]
            // What stands beside the pages shows on each of them.
            if (view == null) cardsIn(run).map { block(BlockKind.MODULE, it.name, it.html) }
            else modulesOf(run.first(), view.takeIf { several }, back = start.takeIf { view != start })
        }
        val menu = when {
            bar != null -> block(BlockKind.MODULE, texts(R.string.example_menu), asBar(bar, start, css.orEmpty()))
            several && !pages.keys.first().isBare() -> bar(pages.entries.take(MOST_KEYS).map { (page, view) -> key(page, view, isStart = view == start) })
            else -> null
        }
        if (modules.isEmpty()) return
        add(modules + listOfNotNull(menu), null)
        // The page starts with the view of the link to "#", wherever that lies. Any other link may come first.
        val holder = menu ?: modules.first()
        if (several && !START_KEY.containsMatchIn(holder.content)) {
            change(holder.id) { it.copy(content = it.content + "\n" + """<a href="#" data-view-link="$start" hidden></a>""") }
        }
    }

    private fun asPage(title: String?, parts: List<Element>): Element {
        val inner = parts.joinToString("\n") { it.outer }
        return Element("page", mapOf("title" to title.orEmpty()), inner, inner)
    }

    private fun Element.isBare() = "bare" in attributes

    private fun addressOf(page: Element): String? = (page["id"] ?: page["title"])?.let { Markup.address(Markup.plain(it)) }?.ifEmpty { null }

    /** An address that begins as [wanted] and is none of the [taken] ones. */
    private fun free(wanted: String, taken: Collection<String>): String =
        generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted-$it" }.first { it !in taken }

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
        ) + cardsIn(Markup.top(page.inner).map { it.under(title) } + beside).map { module(it.name, it.html) }
    }

    /** A card with the title of its page leaves that to the page. */
    private fun Element.under(title: String?): Element =
        if (name != "card" || title == null || this["title"] != title) this else Element(name, attributes - "title", inner, outer.replaceFirst(TITLE, ""))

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

    /** The bar of the whole dashboard, not a row of links on one of its pages. */
    private fun barOf(): Block? = library.cards().let { cards ->
        cards.firstOrNull { MENU_BAR.containsMatchIn(it.content) } ?: cards.firstOrNull { leadOf(it)?.name == "nav" && Cards.viewsOf(it.content).isEmpty() }
    }

    /**
     * A bar that the dashboard draws itself stays as it is; any other one looks as Malu's. Its links say which page they lead
     * to, so that the one in sight is marked.
     */
    private fun asBar(bar: Element, start: String?, css: String = ""): String {
        val own = library.enabled(BlockKind.STYLE).filterNot(MaluStyle::isMalu).joinToString("\n", css) { it.content }
        val isDrawn = bar["class"] != null || "<style" in bar.inner || NAV_RULE.containsMatchIn(own)
        return LINK.replace(if (isDrawn) bar.outer else bar.outer.replaceFirst("<nav", """<nav class="menu-bar"""")) { link ->
            val name = link.groupValues[1]
            val view = if (name.isEmpty()) start else views().firstOrNull { it == name } ?: Markup.address(name)
            if ("data-view-link" in link.value || view == null) link.value else link.value.dropLast(1) + """ data-view-link="$view">"""
        }
    }

    /** The view that a page lies in, null on a dashboard of one page, and what that holds so far. */
    private class Spot(val view: String?, val former: List<Block>)

    private fun spotOf(page: Element): Spot {
        val address = addressOf(page)
        val cards = library.cards()
        val same = aim?.takeIf { leadOf(it)?.name == "page" }?.also { aim = null }
            ?: cards.singleOrNull { card -> address != null && leadOf(card)?.takeIf { it.name == "page" }?.let(::addressOf) == address }
        if (same != null) return Spot(Cards.viewsOf(same.content).firstOrNull(), listOf(same))
        // The view of the details is Malu's own.
        val views = views() - Examples.INFO
        if (address != null && views.isEmpty() && cards.any { headingIn(it.content)?.let(Markup::address) == address }) {
            return Spot(null, cards.filterNot(::isBeside))
        }
        val view = views.firstOrNull { it == page["id"] || it == page["data-view"] } ?: views.firstOrNull { Markup.address(it) == address }
        return if (view != null) Spot(view, inView(view)) else Spot(free(address ?: PAGE, views()), emptyList())
    }

    /** Pages join the dashboard with what stands beside them, of which a style counts for them alone. */
    private fun joinPages(run: List<Element>) {
        val (pages, beside) = run.partition { it.name == "page" }
        val (asides, loose) = beside.partition { it.name in ASIDE }
        val only = pages.singleOrNull() ?: return joinSeveral(pages, asides, loose)
        val view = join(only, if (only.isBare()) beside else loose)
        if (!only.isBare()) placeBeside(asides, only["title"]?.let(Markup::plain), listOfNotNull(view))
    }

    private fun joinSeveral(pages: List<Element>, asides: List<Element>, loose: List<Element>) {
        val views = pages.mapNotNull { join(it, emptyList()) }
        add(cardsIn(loose).map { block(BlockKind.MODULE, it.name, Cards.inViews(it.html, views)) }, null)
        placeBeside(asides, pages.first()["title"]?.let(Markup::plain), views)
    }

    /** [page] takes the place of the one that is there already, or gets a key in the menu bar. Gives the view it lies in. */
    private fun join(page: Element, beside: List<Element>): String? {
        val spot = spotOf(page)
        val view = spot.view
        val start = startOf(library) ?: Examples.START
        if (spot.former.isEmpty() && views().isEmpty()) divide(start)
        val bars = spot.former.filter { BACK in it.content && !page.isBare() }
        val needsBack = view != null && view != start && !page.isBare() && bars.isEmpty()
        val shared = if (needsBack) library.cards().firstOrNull { BACK in it.content && Cards.viewsOf(it.content).size > 1 } else null
        val modules = modulesOf(page, view, start.takeIf { needsBack && shared == null }, beside)
        val same = spot.former.singleOrNull()?.takeIf { page.isBare() && leadOf(it)?.name == "page" }
        if (same != null) return view.also { replace(same, page["title"]?.let(Markup::plain), modules.single().content) }

        for (card in spot.former - bars.toSet()) {
            val others = Cards.viewsOf(card.content) - setOfNotNull(view)
            change(card.id) { if (others.isEmpty()) it.copy(enabled = false) else it.copy(content = Cards.inViews(it.content, others)) }
        }
        shared?.let { bar -> change(bar.id) { it.copy(content = Cards.inViews(it.content, Cards.viewsOf(it.content) + listOfNotNull(view))) } }
        val first = modules.take(1).map { it.copy(content = withStart(it.content, spot.former)) }
        add(first + modules.drop(1), spot.former.lastOrNull()?.id)
        if (spot.former.isEmpty() && view != null) addKey(page, view, start)
        return view
    }

    /** What lies over the cards or beside them in every view. */
    private fun isBeside(card: Block) = leadOf(card)?.name.let { it == "nav" || it in BESIDE }

    /** A dashboard without views gets its first: what it shows so far becomes the [start]. */
    private fun divide(start: String) {
        for (card in library.cards().filterNot(::isBeside)) change(card.id) { it.copy(content = Cards.inViews(it.content, listOf(start))) }
    }

    private fun addKey(page: Element, address: String, start: String) {
        val bar = barOf()
        if (bar == null) {
            val home = Element("page", mapOf("title" to texts(R.string.wish_start), "icon" to "home"), "", "")
            return add(listOf(bar(listOf(key(home, start, isStart = true), key(page, address, isStart = false)))), null)
        }
        if ("""data-view-link="$address"""" in bar.content) return
        val last = KEY.findAll(bar.content).lastOrNull()
        // The settings stay the last key. A bar that the dashboard draws itself gets one more like its last.
        val (at, key) = if (MENU_BAR.containsMatchIn(bar.content) || last == null) {
            (SETTINGS_KEY.find(bar.content)?.range?.first ?: bar.content.lastIndexOf("</nav>")) to key(page, address, isStart = false) + "\n  "
        } else {
            last.range.last + 1 to "\n  " + last.value.replaceFirst(HREF, "href=\"#$address\"").replace(VIEW, "data-view-link=\"$address\"")
                .replace(PICTURE, "<icon name=\"${page["icon"] ?: "dots"}\"></icon>").replace(WORDS, Regex.escapeReplacement(page["title"] ?: address))
        }
        if (at >= 0) change(bar.id) { it.copy(content = it.content.take(at) + key + it.content.drop(at)) }
    }

    /**
     * Styles or functions for the whole dashboard. One takes the place of the block with its name that the message held or an
     * answer made. One without a name takes that of the one that the wish is about, or a style that of the only one that the
     * message held, as long as it sets all that this did. Any other goes after the rest, so that its rules win.
     */
    private fun placeOwn(kind: BlockKind, elements: List<Element>, isNew: Boolean) {
        val meant = (wish.about as? Wish.About.Dashboard)?.own?.let { library[it] }?.takeIf { it.kind == kind }
        val held = if (isNew) emptyList() else (listOfNotNull(meant) + library.handedOver(kind)).distinctBy { it.id }
        val known = if (isNew) emptyList() else held + library.blocks.filter { it.kind == kind && answerOf(it) != null }
        val (named, nameless) = elements.partition { it["name"] != null }
        for (element in named) {
            val name = Markup.plain(checkNotNull(element["name"]))
            place(kind, element.inner, known.firstOrNull { it.name == name }, name)
        }
        val code = codeOf(nameless) ?: return
        val only = (meant ?: held.singleOrNull())?.takeIf {
            if (kind == BlockKind.SCRIPT) it == meant
            else wish.about is Wish.About.Dashboard && wish.text.isNotEmpty() && Pieces.covers(code, Pieces.codeIn(it))
        }
        place(kind, code, only ?: library.enabled(kind).firstOrNull { it.part == MaluStyle.OWN && Pieces.isEmpty(it) }, null)
    }

    private fun place(kind: BlockKind, code: String, former: Block?, name: String?) {
        val content = Pieces.read(kind, code)
        if (former != null) change(former.id) { it.copy(content = content, enabled = true) } else library = library.with(block(kind, name, content), null)
    }

    private companion object {
        /** How the names of blocks begin that an answer made. */
        const val ANSWER = "wish-"
        val ASIDE = mapOf("style" to BlockKind.STYLE, "script" to BlockKind.SCRIPT)
        val KINDS = mapOf(BlockKind.MODULE to R.string.wish_card, BlockKind.STYLE to R.string.wish_style, BlockKind.SCRIPT to R.string.wish_function)

        /** What lies over the cards or shows nothing itself, so that it needs none around it. */
        val BESIDE = setOf("aside", "dialog", "template", "svg")
        val NAV_RULE = Regex("""(?:^|[\s,>}])nav(?![\w-])""")
        val MENU_BAR = Regex("""<nav\b[^>]*\bclass="[^"]*\bmenu-bar\b""")
        val SETTINGS_KEY = Regex("""<\w+\b[^>]*\bmalu-settings\b""")
        val START_KEY = Regex("""<a\b[^>]*\bhref="#"[^>]*\bdata-view-link=""")
        val START_LINK = Regex("""<a href="#" data-view-link="[^"]*" hidden></a>""")
        val HEADING = Regex("""<h[1-3]\b[^>]*>([^<{]+)</h[1-3]>""")
        val TITLE = Regex("""\s+title\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'>]+)""", RegexOption.IGNORE_CASE)
        val LINK = Regex("""<a\b[^>]*\bhref="#([^"]*)"[^>]*>""")
        val KEY = Regex("""(?:<li\b[^>]*>\s*)?<a\b[^>]*\bhref="#[\s\S]*?</a>(?:\s*</li>)?""")
        val HREF = Regex("""\bhref="[^"]*"""")
        val PICTURE = Regex("""<svg\b[\s\S]*?</svg>|<icon\b[^>]*>(?:</icon>)?""")
        val WORDS = Regex("""(?<=>)[^<>]*[^<>\s][^<>]*(?=<)|(?<=\baria-label=")[^"]*""")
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
