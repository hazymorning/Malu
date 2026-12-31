package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.content.Markup
import io.github.hazymorning.malu.data.BlockKind

/** The stretches of code that belong together, such as a value, an attribute, an element, or a rule with its selector. */
internal class Structure(private val text: String, private val kind: BlockKind) {
    private val found = mutableListOf<TextRange>()
    private val inner = mutableListOf<Pair<IntRange, BlockKind>>()

    /** Where the names of the opening tags end, by where their tags start. */
    private val names = mutableListOf<Pair<Int, Int>>()

    init {
        when (kind) {
            BlockKind.MODULE -> markup()
            BlockKind.STYLE -> brackets(0, text.length, script = false)
            BlockKind.SCRIPT -> brackets(0, text.length, script = true)
        }
    }

    /** What holds [selected] and a step more: a word, what is around it, and in the end all of the code. */
    fun around(selected: TextRange): TextRange {
        val lines = Lines.touched(text, selected)
        val steps = found.asSequence() + sequenceOf(
            wordAt(selected.min) { it.isLetterOrDigit() || it in "_-$" },
            wordAt(selected.min) { it.isLetterOrDigit() || it in "_-$." },
            trimmed(lines.min, lines.max).takeIf { '\n' !in text.substring(it.min, it.max) } ?: selected,
            TextRange(0, text.length),
        )
        return steps.filter { it.min <= selected.min && it.max >= selected.max && it.length > selected.length }.minByOrNull { it.length } ?: selected
    }

    /** The element, rule or statement that starts at [place]. */
    fun startingAt(place: Int): TextRange? = found.filter { it.min == place }.maxByOrNull { it.length }

    /** What stands right before or after the lines [own] and is left or entered as a whole. */
    fun beside(own: TextRange, line: TextRange): TextRange =
        found.asSequence().filter { it.max <= own.min || it.min >= own.max }
            .map { Lines.touched(text, it) }.filter { if (line.min < own.min) it.max == line.max else it.min == line.min }
            .filter { it.max <= own.min || it.min >= own.max }
            .maxByOrNull { it.length } ?: line

    /** The language at [place]: a module can hold a style or a script. */
    fun kindAt(place: Int): BlockKind = if (kind != BlockKind.MODULE) kind else inner.firstOrNull { place in it.first }?.second ?: kind

    private fun wordAt(place: Int, part: (Char) -> Boolean): TextRange {
        var start = place
        while (start > 0 && part(text[start - 1])) start--
        return TextRange(start, text.skipWhile(place, matches = part))
    }

    private fun trimmed(from: Int, to: Int): TextRange {
        val start = text.skipWhile(from, to, Char::isWhitespace)
        var end = to
        while (end > start && text[end - 1].isWhitespace()) end--
        return TextRange(start, end)
    }

    private fun add(from: Int, to: Int) {
        found += trimmed(from, to)
    }

    private fun brackets(from: Int, to: Int, script: Boolean) {
        val open = ArrayDeque<Pair<Int, Int>>()
        // Where the statement or the rule that the scan is in starts.
        var start = from
        var at = from
        while (at < to) {
            val quote = Syntax.quoteAt(text, at, script, from, to)
            if (quote != null) {
                if (quote.kind == Quote.Kind.STRING) add(at + 1, (quote.end - 1).coerceAtLeast(at + 1))
                add(at, quote.end)
                if (quote.kind != Quote.Kind.STRING && text.substring(start, at).isBlank()) start = quote.end
                at = quote.end
                continue
            }
            when (text[at]) {
                '{', '(', '[' -> {
                    open += at to start
                    start = at + 1
                }
                '}', ')', ']' -> open.removeLastOrNull()?.let { (bracket, began) ->
                    add(bracket + 1, at)
                    add(bracket, at + 1)
                    // Behind the brace of a function or a rule something new starts, unless the line goes on, as with `} else {`.
                    val ends = text[at] == '}' && (!script || text.skipWhile(at + 1, to) { it == ' ' }.let { it == to || text[it] == '\n' })
                    if (text[at] == '}') add(began, at + 1)
                    start = if (ends) at + 1 else began
                }
                ';' -> {
                    add(start, at + 1)
                    start = at + 1
                }
            }
            at++
        }
    }

    private class Tag(val name: String, val start: Int, val end: Int)

    private fun markup() {
        val open = ArrayDeque<Tag>()
        var at = 0
        while (at < text.length) {
            when {
                text.startsWith("<!--", at) -> at = text.indexAfterOrEnd("-->", at).also { add(at, it) }
                text.startsWith("{{", at) -> at = text.indexAfterOrEnd("}}", at).also { end ->
                    add(at + 2, end - 2)
                    add(at, end)
                }
                text.startsWith("</", at) -> {
                    val end = text.indexAfterOrEnd(">", at)
                    val name = nameAt(at + 2)
                    // Tags left open end with the one around them.
                    if (open.any { it.name == name }) {
                        while (open.last().name != name) open.removeLast()
                        val tag = open.removeLast()
                        add(tag.end, at)
                        add(tag.start, end)
                    }
                    at = end
                }
                text[at] == '<' && text.getOrNull(at + 1)?.isLetter() == true -> {
                    val name = nameAt(at + 1)
                    names += at to at + 1 + name.length
                    val end = tag(at + 1 + name.length)
                    add(at, end)
                    val raw = RAW[name]
                    if (raw != null) {
                        val close = text.indexOfOrEnd("</$name", end, ignoreCase = true)
                        inner += end..close to raw
                        brackets(end, close, script = raw == BlockKind.SCRIPT)
                        open += Tag(name, at, end)
                        at = close
                    } else {
                        if (name !in Markup.VOID && text[end - 2] != '/') open += Tag(name, at, end)
                        at = end
                    }
                }
                else -> at++
            }
        }
    }

    private fun nameAt(place: Int) = text.substring(place, text.skipWhile(place) { it.isLetterOrDigit() || it == '-' }).lowercase()

    /** Takes the attributes of a tag from the end of its name, and returns where the tag ends. */
    private fun tag(from: Int): Int {
        var at = from
        while (at < text.length && text[at] != '>') {
            if (text[at].isWhitespace() || text[at] == '/' || text[at] == '=') {
                at++
                continue
            }
            val start = at
            at = text.skipWhile(at) { !it.isWhitespace() && it !in "=>/" }
            if (text.getOrNull(at) == '=') {
                val quote = text.getOrNull(at + 1)?.takeIf { it == '"' || it == '\'' }
                val end = if (quote != null) text.indexAfterOrEnd(quote.toString(), at + 2) else text.skipWhile(at + 1) { !it.isWhitespace() && it != '>' }
                if (quote != null) add(at + 2, (end - 1).coerceAtLeast(at + 2))
                at = end
            }
            if (at == start) at++
            add(start, at)
        }
        return (at + 1).coerceAtMost(text.length)
    }

    companion object {
        private val RAW = mapOf("style" to BlockKind.STYLE, "script" to BlockKind.SCRIPT)

        /** The code of a module in which every tag names its place in [code]. */
        fun placed(code: String): String = buildString {
            var at = 0
            for ((tag, end) in Structure(code, BlockKind.MODULE).names) {
                append(code, at, end).append(" data-at=\"").append(tag).append('"')
                at = end
            }
            append(code, at, code.length)
        }
    }
}

internal object Lines {
    /** The lines that [selected] touches, whole, without the line break after them. */
    fun touched(text: CharSequence, selected: TextRange): TextRange {
        val start = text.lastIndexOf('\n', selected.min - 1) + 1
        // One that ends where a line starts leaves that line out.
        val last = if (selected.max > selected.min && text[selected.max - 1] == '\n') selected.max - 1 else selected.max
        return TextRange(start, text.indexOfOrEnd("\n", last))
    }

    /** The line with this [number], counted from one. */
    fun at(text: CharSequence, number: Int): TextRange {
        var start = 0
        repeat(number - 1) { start = text.indexAfterOrEnd("\n", start) }
        return TextRange(start, text.indexOfOrEnd("\n", start))
    }
}
