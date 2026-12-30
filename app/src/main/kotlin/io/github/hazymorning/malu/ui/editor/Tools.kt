package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind

/** [with] in place of what lies between [from] and [to], and what is selected then. */
internal data class Rewrite(val from: Int, val to: Int, val with: String, val selected: TextRange)

/** What is tedious to do with a finger. Whole lines stay whole lines, and part of a line stays part of it. */
internal object Tools {
    fun duplicate(text: String, selected: TextRange): Rewrite {
        val whole = wholeLines(text, selected)
        val range = whole ?: selected
        val copy = text.substring(range.min, range.max)
        val start = range.max + if (whole != null) 1 else 0
        return Rewrite(range.max, range.max, if (whole != null) "\n$copy" else copy, TextRange(start, start + copy.length))
    }

    fun delete(text: String, selected: TextRange): Rewrite {
        val lines = wholeLines(text, selected) ?: return Rewrite(selected.min, selected.max, "", TextRange(selected.min))
        // Lines go with the break after them, the last ones with the break before.
        val last = lines.max == text.length
        val from = if (last) (lines.min - 1).coerceAtLeast(0) else lines.min
        return Rewrite(from, if (last) lines.max else lines.max + 1, "", TextRange(from))
    }

    /** Past the line above or below, or past all of the element or rule that ends or starts there. */
    fun move(kind: BlockKind, text: String, selected: TextRange, up: Boolean): Rewrite? {
        val own = Lines.touched(text, selected)
        if (if (up) own.min == 0 else own.max == text.length) return null
        val line = Lines.touched(text, TextRange(if (up) own.min - 1 else own.max + 1))
        val other = Structure(text, kind).beside(own, line)
        val (first, second) = if (up) other to own else own to other
        val by = if (up) -(other.length + 1) else other.length + 1
        val with = text.substring(second.min, second.max) + "\n" + text.substring(first.min, first.max)
        return Rewrite(first.min, second.max, with, TextRange(selected.min.coerceIn(own.min, own.max) + by, selected.max.coerceIn(own.min, own.max) + by))
    }

    fun indent(text: String, selected: TextRange): Rewrite = eachLine(text, selected) { if (it.isBlank()) it else CodeInput.INDENT + it }

    fun outdent(text: String, selected: TextRange): Rewrite =
        eachLine(text, selected) { line -> if (line.startsWith("\t")) line.drop(1) else line.drop(line.take(CodeInput.INDENT.length).takeWhile { it == ' ' }.length) }

    /** Takes the lines out of use, or puts them back. Null where a comment inside would end the one around it. */
    fun comment(kind: BlockKind, text: String, selected: TextRange): Rewrite? {
        val lines = Lines.touched(text, selected)
        return when (Structure(text, kind).kindAt(lines.min)) {
            BlockKind.SCRIPT -> {
                val used = text.substring(lines.min, lines.max).lines().filter { it.isNotBlank() }
                val off = used.all { it.trimStart().startsWith("//") }
                val indent = used.minOfOrNull { line -> line.indexOfFirst { !it.isWhitespace() } } ?: return null
                eachLine(text, selected) { line ->
                    when {
                        line.isBlank() -> line
                        off -> line.replaceFirst(LINE_COMMENT, "")
                        else -> line.take(indent) + "// " + line.drop(indent)
                    }
                }
            }
            BlockKind.STYLE -> wrap(text, lines, "/*", "*/")
            BlockKind.MODULE -> wrap(text, lines, "<!--", "-->")
        }
    }

    private fun wrap(text: String, lines: TextRange, open: String, close: String): Rewrite? {
        val code = text.substring(lines.min, lines.max)
        val said = code.trim()
        val indent = code.takeWhile { it.isWhitespace() }
        val with = when {
            said.startsWith(open) && said.endsWith(close) && said.length >= open.length + close.length ->
                said.substring(open.length, said.length - close.length).trim().takeIf { open !in it } ?: return null
            said.isEmpty() || close in said -> return null
            else -> "$open $said $close"
        }
        return Rewrite(lines.min, lines.max, indent + with, TextRange(lines.min + indent.length, lines.min + indent.length + with.length))
    }

    private fun eachLine(text: String, selected: TextRange, change: (String) -> String): Rewrite {
        val lines = Lines.touched(text, selected)
        val old = text.substring(lines.min, lines.max)
        val with = old.split("\n").joinToString("\n", transform = change)
        // The caret keeps its place in its line, a selection takes in all it touched.
        val then = if (selected.collapsed) TextRange((selected.min + with.length - old.length).coerceAtLeast(lines.min)) else TextRange(lines.min, lines.min + with.length)
        return Rewrite(lines.min, lines.max, with, then)
    }

    /** The lines of [selected] where it leaves nothing of them out but space. */
    private fun wholeLines(text: String, selected: TextRange): TextRange? {
        val lines = Lines.touched(text, selected)
        val whole = selected.collapsed ||
            (text.substring(lines.min, selected.min).isBlank() && text.substring(selected.max.coerceAtMost(lines.max), lines.max).isBlank())
        return lines.takeIf { whole }
    }

    private val LINE_COMMENT = Regex("// ?")
}

/** Where [query] stands in [text]. */
internal fun placesOf(query: String, text: String, exact: Boolean): List<Int> {
    if (query.isEmpty()) return emptyList()
    val places = mutableListOf<Int>()
    var at = text.indexOf(query, ignoreCase = !exact)
    while (at >= 0) {
        places += at
        at = text.indexOf(query, at + query.length, ignoreCase = !exact)
    }
    return places
}

/** All [places], each [length] long, become [with], in one step that one undo takes back. The caret keeps its place in the code. */
internal fun replaceAll(text: String, places: List<Int>, length: Int, with: String, caret: Int): Rewrite {
    val from = places.first()
    val to = places.last() + length
    val code = buildString {
        var at = from
        for (place in places) {
            append(text, at, place).append(with)
            at = place + length
        }
    }
    val then = caret + places.count { it + length <= caret } * (with.length - length)
    return Rewrite(from, to, code, TextRange(then.coerceIn(0, text.length + code.length - (to - from))))
}
