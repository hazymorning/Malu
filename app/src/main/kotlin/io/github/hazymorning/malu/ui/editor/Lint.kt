package io.github.hazymorning.malu.ui.editor

import androidx.annotation.StringRes
import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Markup
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityIdPattern
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.web.EntityRefs
import kotlinx.serialization.json.JsonObject

enum class Severity { ERROR, WARNING }

enum class Issue(@StringRes val text: Int?) {
    PLACEHOLDER_OPEN(R.string.lint_placeholder_open),
    PLACEHOLDER_SHAPE(R.string.lint_placeholder_shape),
    UNKNOWN_ENTITY(R.string.lint_unknown_entity),
    UNKNOWN_ATTRIBUTE(R.string.lint_unknown_attribute),
    ENTITY_SHAPE(R.string.lint_entity_shape),
    ACTION_SHAPE(R.string.lint_action_shape),
    UNKNOWN_ACTION(R.string.lint_unknown_action),
    PARAMS_JSON(R.string.lint_params_json),
    PARAMS_OBJECT(R.string.lint_params_object),
    TAG_UNCLOSED(R.string.lint_tag_unclosed),
    TAG_UNEXPECTED(R.string.lint_tag_unexpected),
    BRACE_UNCLOSED(R.string.lint_brace_unclosed),
    BRACE_UNEXPECTED(R.string.lint_brace_unexpected),
    COMMENT_OPEN(R.string.lint_comment_open),
    PLACEHOLDER_IN_STYLE(R.string.lint_placeholder_in_style),
    SCRIPT_ERROR(R.string.problem_script),

    /** Its argument is the whole text. */
    PAGE_PROBLEM(null),
}

/** A problem of a draft: lint marks its [range], a script error in the preview names its [line], anything else neither. */
data class Diagnostic(
    val severity: Severity,
    val issue: Issue,
    val argument: String = "",
    val range: TextRange? = null,
    val line: Int? = null,
    /** The attribute that the entity in [argument] lacks. */
    val attribute: String = "",
) {
    fun lineIn(text: String): Int? =
        line ?: range?.let { range -> (0 until range.start.coerceAtMost(text.length)).count { text[it] == '\n' } + 1 }

    fun rangeIn(text: CharSequence): TextRange? {
        if (range != null) return TextRange(range.start.coerceAtMost(text.length), range.end.coerceAtMost(text.length))
        return line?.let { Lines.at(text, it) }
    }
}

class Checked(val text: String, val problems: List<Diagnostic>)

object Lint {
    private val placeholder = Regex("""\{\{(.*?)\}\}""")
    private val expression = Regex("""^[a-z0-9_]+\.[a-z0-9_]+(\.[^\s.{}]+)*$""")

    /** What people know from Home Assistant's own templates, which the page reads as well. */
    private val templates = listOf(
        Regex("""^states\(\s*["']([^"']+)["'].*\)$""") to "$1",
        Regex("""^state_attr\(\s*["']([^"']+)["']\s*,\s*["']([^"']+)["']\s*\)$""") to "$1.$2",
        Regex("""^states\.(\w+\.\w+)\.state$""") to "$1",
    )
    private const val NOW = "now"
    private val attribute = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*("([^"]*)"|'([^']*)')""")
    private val haEntityCall = Regex("""\bha\.(state|attr|entity|on)\(\s*(["'])([^"']*)\2""")
    private val haActionCall = Regex("""\bha\.call\(\s*(["'])([^"']*)\1""")
    private const val NO_ACTION = "none"
    private val pairs = setOf("{}", "()", "[]")
    private val tag = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9-]*)\b[^>]*?(/?)>""")

    /** Comments, an unclosed one running to the end, and style and script elements, whose text is no markup. */
    private val notMarkup = Regex("""<!--.*?(?:-->|\z)|<(script|style)(?=[\s/>])[^>]*>(?<text>.*?)</\1\s*>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun check(kind: BlockKind, text: String, catalog: Catalog?): List<Diagnostic> = when (kind) {
        BlockKind.MODULE -> module(text, catalog)
        BlockKind.STYLE -> style(text)
        BlockKind.SCRIPT -> script(text, catalog)
    }.sortedBy { it.range?.start }

    private fun module(text: String, catalog: Catalog?): List<Diagnostic> {
        val found = mutableListOf<Diagnostic>()
        val hidden = notMarkup.findAll(text).toList()
        val comments = hidden.filter { it.value.startsWith("<!--") }
        val commented = { at: Int -> comments.any { at in it.range } }
        placeholders(text, catalog, commented, found)
        for (match in attribute.findAll(text)) {
            if (commented(match.range.first)) continue
            val (value, at) = match.groups[3] ?: match.groups[4] ?: continue
            when (match.groupValues[1].lowercase()) {
                "data-entity", "entity" -> if ("{{" !in value) entity(value.trim(), at, catalog, found)
                "data-action", "tap" -> if ("{{" !in value && value.trim() != NO_ACTION) action(value.trim(), at, catalog, found)
                "data-params", "data" -> params(value, at, found)
                "when", "on", "alert", "info" -> EntityRefs.listedIn(value).forEach { listed ->
                    entity(listed.value, at.first + listed.range.first..at.first + listed.range.last, catalog, found)
                }
            }
        }
        tags(text, hidden.map { it.groups["text"]?.range ?: it.range }, found)
        val unclosed = comments.lastOrNull()?.takeUnless { it.value.endsWith("-->") }
        if (unclosed != null) found += errorAt(unclosed.range.first until unclosed.range.first + 4, Issue.COMMENT_OPEN)
        return found
    }

    private fun placeholders(text: String, catalog: Catalog?, commented: (Int) -> Boolean, found: MutableList<Diagnostic>) {
        var from = 0
        while (true) {
            val open = text.indexOf("{{", from)
            if (open < 0) break
            if (commented(open)) {
                from = open + 2
                continue
            }
            val close = text.indexOf("}}", open + 2)
            val nextOpen = text.indexOf("{{", open + 2)
            if (close < 0 || (nextOpen in 0 until close)) {
                found += errorAt(open until open + 2, Issue.PLACEHOLDER_OPEN)
                from = open + 2
                continue
            }
            from = close + 2
            val at = open until from
            val inner = text.substring(open + 2, close).trim()
            // After a line stands how the value is said, such as "round(1)".
            val source = templates.fold(inner.substringBefore('|').trim()) { source, (written, meant) -> source.replace(written, meant) }
            if (source == NOW) continue
            if (!expression.matches(source)) {
                found += errorAt(at, Issue.PLACEHOLDER_SHAPE, inner)
                continue
            }
            val parts = source.split('.')
            val id = "${parts[0]}.${parts[1]}"
            entity(id, at, catalog, found)
            val attributes = catalog?.entity(id)?.attributes
            if (attributes != null && parts.size > 2 && parts[2] !in attributes) {
                found += warningAt(at, Issue.UNKNOWN_ATTRIBUTE, id).copy(attribute = parts[2])
            }
        }
    }

    private fun entity(id: String, at: IntRange, catalog: Catalog?, found: MutableList<Diagnostic>) {
        if (!EntityIdPattern.matches(id)) found += errorAt(at, Issue.ENTITY_SHAPE, id)
        else if (catalog?.lacksEntity(id) == true) found += errorAt(at, Issue.UNKNOWN_ENTITY, id)
    }

    private fun action(id: String, at: IntRange, catalog: Catalog?, found: MutableList<Diagnostic>) {
        if (!EntityIdPattern.matches(id)) found += errorAt(at, Issue.ACTION_SHAPE, id)
        else if (catalog?.lacksAction(id) == true) found += errorAt(at, Issue.UNKNOWN_ACTION, id)
    }

    private fun params(value: String, at: IntRange, found: MutableList<Diagnostic>) {
        if (value.isBlank()) return
        val probe = placeholder.replace(value.replace("\$value", "0"), "0")
        val parsed = try {
            HaJson.parseToJsonElement(probe)
        } catch (e: Exception) {
            found += errorAt(at, Issue.PARAMS_JSON, e.message?.substringBefore('\n').orEmpty())
            return
        }
        if (parsed !is JsonObject) found += errorAt(at, Issue.PARAMS_OBJECT)
    }

    private fun tags(text: String, hidden: List<IntRange>, found: MutableList<Diagnostic>) {
        val open = ArrayDeque<Pair<String, Int>>()
        fun unclosed(tag: Pair<String, Int>) = tag.let { (name, at) -> warningAt(at..at + name.length, Issue.TAG_UNCLOSED, name) }
        for (match in tag.findAll(text)) {
            if (hidden.any { match.range.first in it }) continue
            val name = match.groupValues[2].lowercase()
            if (name in Markup.VOID || match.groupValues[3] == "/") continue
            if (match.groupValues[1].isEmpty()) {
                open.addLast(name to match.range.first)
            } else if (open.none { it.first == name }) {
                found += warningAt(match.range, Issue.TAG_UNEXPECTED, name)
            } else {
                while (open.last().first != name) found += unclosed(open.removeLast())
                open.removeLast()
            }
        }
        open.mapTo(found, ::unclosed)
    }

    private fun style(text: String): List<Diagnostic> {
        val found = mutableListOf<Diagnostic>()
        braces(text, found, script = false)
        val firstPlaceholder = text.indexOf("{{")
        if (firstPlaceholder >= 0 && text.indexOf("}}", firstPlaceholder) > 0) {
            found += warningAt(firstPlaceholder until firstPlaceholder + 2, Issue.PLACEHOLDER_IN_STYLE)
        }
        return found
    }

    private fun script(text: String, catalog: Catalog?): List<Diagnostic> {
        val found = mutableListOf<Diagnostic>()
        braces(text, found, script = true)
        if (catalog == null) return found
        for (match in haEntityCall.findAll(text)) {
            val (id, at) = match.groups[3] ?: continue
            if (id == "*" && match.groupValues[1] == "on") continue
            if (catalog.lacksEntity(id)) found += warningAt(at, Issue.UNKNOWN_ENTITY, id)
        }
        for (match in haActionCall.findAll(text)) {
            val (id, at) = match.groups[2] ?: continue
            if (catalog.lacksAction(id)) found += errorAt(at, Issue.UNKNOWN_ACTION, id)
        }
        return found
    }

    private fun braces(text: String, found: MutableList<Diagnostic>, script: Boolean) {
        val open = ArrayDeque<Int>()
        var i = 0
        while (i < text.length) {
            val quote = Syntax.quoteAt(text, i, script)
            if (quote != null) {
                if (quote.kind == Quote.Kind.OPEN_COMMENT) {
                    found += errorAt(i until i + 2, Issue.COMMENT_OPEN)
                    return
                }
                i = quote.end
                continue
            }
            when (val c = text[i]) {
                '{', '(', '[' -> open.addLast(i)
                '}', ')', ']' -> {
                    val match = open.indexOfLast { "${text[it]}$c" in pairs }
                    if (match < 0) found += errorAt(i..i, Issue.BRACE_UNEXPECTED, c.toString())
                    // Whatever opened after the one that ends here was left open.
                    while (match >= 0 && open.lastIndex > match) open.removeLast().let { found += errorAt(it..it, Issue.BRACE_UNCLOSED, text[it].toString()) }
                    if (match >= 0) open.removeLast()
                }
            }
            i++
        }
        for (at in open) found += errorAt(at..at, Issue.BRACE_UNCLOSED, text[at].toString())
    }

    private fun errorAt(at: IntRange, issue: Issue, argument: String = "") = Diagnostic(Severity.ERROR, issue, argument, TextRange(at.first, at.last + 1))

    private fun warningAt(at: IntRange, issue: Issue, argument: String = "") = errorAt(at, issue, argument).copy(severity = Severity.WARNING)
}
