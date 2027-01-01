package io.github.hazymorning.malu.content

import java.text.Normalizer

/** An element that lies in no other one of its markup. Words that stand loose make one without a name. */
internal class Element(val name: String, val attributes: Map<String, String>, val inner: String, val outer: String) {
    operator fun get(attribute: String): String? = attributes[attribute]?.trim()?.ifEmpty { null }
}

internal object Markup {
    /** Elements that hold nothing and need no end. */
    val VOID = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")

    /** The names of Malu's short form, which the page unfolds. */
    private val SHORT = setOf("card", "page", "tile", "box", "row", "ring", "chart", "icon")
    private val LONG_FORM = Regex("""\bdata-(?:entity|action|show|view|info|count|area)\b|\bclass="(?:tile|grid|scene|section-head|greeting)\b""")

    private val COMMENT = Regex("""<!--[\s\S]*?(?:-->|$)""")
    private val TAG = Regex("""<!--[\s\S]*?(?:-->|$)|<(/?)([a-zA-Z][\w-]*)((?:"[^"]*"|'[^']*'|[^"'<>]+)*+)>""")
    private val ATTRIBUTE = Regex("""([^\s=/"'<>]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?""")

    /** In these a `<` starts no element. */
    private val RAW = setOf("style", "script", "textarea", "title")

    /** Whether the page draws [html] as it draws its own cards, so that it needs no card around it; it may hold parts of the short form. */
    fun isLong(html: String): Boolean = LONG_FORM.containsMatchIn(html) && top(html).none { it.name in SHORT }

    /** The elements at the top of [html] in their order. One left open ends with the one around it, or with the markup. */
    fun top(html: String): List<Element> {
        val found = mutableListOf<Element>()
        val open = ArrayDeque<String>()
        var first: MatchResult? = null
        var last = 0

        fun words(end: Int) {
            val text = html.substring(last, end).replace(COMMENT, "").trim()
            if (text.isNotEmpty()) found += Element("", emptyMap(), text, text)
        }

        fun close(tag: MatchResult, end: Int, after: Int) {
            val (_, name, attributes) = tag.destructured
            found += Element(name.lowercase(), attributesOf(attributes), html.substring(tag.range.last + 1, end), html.substring(tag.range.first, after))
            last = after
        }

        var tag = TAG.find(html)
        while (tag != null) {
            val (end, written, attributes) = tag.destructured
            val name = written.lowercase()
            var next = tag.range.last + 1
            if (end.isNotEmpty()) {
                if (name in open) {
                    while (open.last() != name) open.removeLast()
                    open.removeLast()
                    if (open.isEmpty()) close(checkNotNull(first), tag.range.first, next)
                }
            } else if (name.isNotEmpty()) {
                val single = name in VOID || attributes.trimEnd().endsWith('/')
                if (open.isEmpty()) {
                    words(tag.range.first)
                    first = tag
                    if (single) close(tag, next, next)
                }
                if (!single) open += name
                if (!single && name in RAW) next = html.indexOf("</$name", next, ignoreCase = true).let { if (it < 0) html.length else it }
            }
            tag = if (next <= html.length) TAG.find(html, next) else null
        }
        if (open.isEmpty()) words(html.length)
        else checkNotNull(first).let { close(it, html.length, html.length) }
        return found
    }

    private fun attributesOf(tag: String): Map<String, String> = ATTRIBUTE.findAll(tag).associate { match ->
        val (name, quoted, single, bare) = match.destructured
        name.lowercase() to (quoted + single + bare)
    }

    private val FENCE = Regex("""```([a-zA-Z]*)[^\n]*\n([\s\S]*?)(?:```|$)""")

    /** Elements that hardly stand in a message unless it is code. */
    private val TELLING = "!doctype|html|dashboard|${SHORT.joinToString("|")}|nav|style|script|section|header|main|article|aside|div|svg|button|figure|form|ul|table"
    private val FIRST = Regex("""<(?:$TELLING)\b""", RegexOption.IGNORE_CASE)

    /** What begins with an element is code from there on, also with one that could stand in a message. */
    private val MARKUP_START = Regex(
        """\s*+(?:<!--[\s\S]*?-->\s*+)*+<(?:$TELLING|h[1-6]|p|a|b|i|em|strong|small|big|span|img|picture|canvas|video|iframe|label|input|select|textarea|""" +
            """progress|meter|details|dialog|template|footer|fieldset|ol|dl|pre|blockquote|hr|time)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val SCRIPT_START = Regex(
        """\s*+(?:(?:/\*[\s\S]*?\*/|//[^\n]*)\s*+)*+(?:(?:const|let|var)\s+[^\s=;][^=;\n]*=|\(?(?:async\s+)?function\s*\w*\s*\(|\(?(?:async\s*)?\([^\n()]*\)\s*=>|""" +
            """(?:ha|document|window|localStorage)\.\w+\s*[(.\[=]|(?:draw|addEventListener|setInterval|setTimeout)\()""",
    )
    private val STYLES = setOf("css", "scss", "less")
    private val SCRIPTS = setOf("js", "javascript", "mjs", "jsx", "ts", "typescript")
    private val MARKUPS = setOf("", "html", "htm", "xhtml", "xml", "svg", "vue", "jinja", "text", "txt", "plaintext")
    private val STYLE_COMMENT = Regex("""/\*[\s\S]*?\*/""")
    private val SELECTOR = Regex("""(?::root|@|[.#*]|\w)[^{};]*\{[^{}]*[:{]""")
    private val DOCUMENT = Regex("""<(?:html|body)\b""", RegexOption.IGNORE_CASE)
    private val HEAD = Regex("""<head\b[\s\S]*?</head>""", RegexOption.IGNORE_CASE)
    private val BODY = Regex("""<body\b[^>]*>([\s\S]*?)(?:</body>|$)""", RegexOption.IGNORE_CASE)
    private val DOCTYPE = Regex("""<!doctype[^>]*>""", RegexOption.IGNORE_CASE)

    /** The code in what an AI wrote, without the words around it. */
    fun codeIn(text: String): String? {
        val fenced = FENCE.findAll(text).map { it.groupValues[1].lowercase() to it.groupValues[2] }.toList()
        return fenced.ifEmpty { listOf("" to text) }.mapNotNull { (language, block) -> codeOf(block, language)?.let(::unframed) }.joinToString("\n").ifBlank { null }
    }

    /** [code] without the frame of a document of its own. */
    private fun unframed(code: String): String {
        if (!DOCUMENT.containsMatchIn(code)) return code
        val kept = HEAD.find(code)?.let { head -> top(head.value).flatMap { top(it.inner) }.filter { it.name == "style" || it.name == "script" } }.orEmpty()
        return (listOf(BODY.find(code)?.groupValues?.get(1) ?: code.replace(HEAD, "")) + kept.map { it.outer }).joinToString("\n").replace(DOCTYPE, "").trim()
    }

    /** Its beginning tells what a block is, or else the [language] it says it is in: a script may write elements itself. */
    private fun codeOf(text: String, language: String): String? = when {
        text.isBlank() -> null
        MARKUP_START.matchesAt(text, 0) -> text.trim()
        language in SCRIPTS || language in MARKUPS && SCRIPT_START.matchesAt(text, 0) -> "<script>\n${text.trim()}\n</script>"
        language in STYLES || language in MARKUPS && isRules(text) -> "<style>\n${text.trim()}\n</style>"
        language in MARKUPS -> FIRST.find(text)?.let { text.substring(it.range.first).trim() }?.takeIf { "</" in it || "/>" in it }
        else -> null
    }

    private fun isRules(text: String): Boolean =
        text.replace(STYLE_COMMENT, "").trim().let { it.endsWith('}') && SELECTOR.matchesAt(it, 0) }

    private val UMLAUTS = mapOf('ä' to "ae", 'ö' to "oe", 'ü' to "ue", 'ß' to "ss")

    /** The address of the page with this [title], which a link names after its `#`; the page finds it the same way. */
    fun address(title: String): String {
        val spelled = title.lowercase().map { UMLAUTS[it] ?: "$it" }.joinToString("")
        return Normalizer.normalize(spelled, Normalizer.Form.NFD).replace(Regex("""\p{M}"""), "")
            .replace(Regex("""[^\p{L}\p{N}]+"""), "-").trim('-')
    }

    /** What an attribute or a text says, for a place that takes no markup. */
    fun plain(text: String): String = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}
