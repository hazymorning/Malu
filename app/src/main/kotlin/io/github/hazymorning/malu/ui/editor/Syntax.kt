package io.github.hazymorning.malu.ui.editor

/** A comment, string or regular expression: a stretch of code in which brackets and words mean nothing. */
internal class Quote(val end: Int, val kind: Kind) {
    enum class Kind { COMMENT, OPEN_COMMENT, STRING }
}

internal object Syntax {
    val voidElements = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")

    private val operators = "(,=:[!&|?{};+-*%<>~^".toSet()
    private val keywords = setOf("return", "typeof", "case", "do", "else", "in", "of", "new", "delete", "void", "throw", "instanceof", "yield", "await")

    fun quoteAt(text: String, at: Int, script: Boolean, from: Int = 0, to: Int = text.length): Quote? {
        val c = text[at]
        return when {
            text.startsWith("/*", at) -> {
                val close = text.indexOf("*/", at + 2)
                if (close < 0 || close + 2 > to) Quote(to, Quote.Kind.OPEN_COMMENT) else Quote(close + 2, Quote.Kind.COMMENT)
            }
            script && text.startsWith("//", at) -> Quote(text.indexOfOrEnd("\n", at).coerceAtMost(to), Quote.Kind.COMMENT)
            c == '"' || c == '\'' || (script && c == '`') -> Quote(stringEnd(text, at, to), Quote.Kind.STRING)
            script && c == '/' && regexAt(text, at, from) -> Quote(regexEnd(text, at, to), Quote.Kind.STRING)
            else -> null
        }
    }

    /**
     * Only a template string runs across lines; a backslash keeps the next character, a line break included. The
     * substitutions of a template are code, so their quotes do not end it.
     */
    private fun stringEnd(text: String, start: Int, to: Int): Int {
        val quote = text[start]
        var i = start + 1
        while (i < to) {
            when (text[i]) {
                quote -> return i + 1
                '\\' -> i++
                '\n' -> if (quote != '`') return i
                '$' -> if (quote == '`' && text.startsWith("\${", i)) i = substitutionClose(text, i + 2, to)
            }
            i++
        }
        return to
    }

    private fun substitutionClose(text: String, from: Int, to: Int): Int {
        var depth = 0
        var i = from
        while (i < to) {
            val quote = quoteAt(text, i, script = true, from, to)
            if (quote != null) {
                i = quote.end
                continue
            }
            when (text[i]) {
                '{' -> depth++
                '}' -> if (depth-- == 0) return i
            }
            i++
        }
        return to
    }

    /** A slash starts a regular expression where a value cannot end, and divides after one. */
    private fun regexAt(text: String, at: Int, from: Int): Boolean {
        var j = at - 1
        while (j >= from && text[j].isWhitespace()) j--
        if (j < from) return true
        val before = text[j]
        if (before in operators) return true
        if (!before.isLetter() && before != '_' && before != '$') return false
        var k = j
        while (k >= from && (text[k].isLetterOrDigit() || text[k] == '_' || text[k] == '$')) k--
        return text.substring(k + 1, j + 1) in keywords
    }

    private fun regexEnd(text: String, start: Int, to: Int): Int {
        var j = start + 1
        var inClass = false
        while (j < to) {
            when (text[j]) {
                '\\' -> j++
                '\n' -> return j
                '[' -> inClass = true
                ']' -> inClass = false
                '/' -> if (!inClass) return text.skipWhile(j + 1, to, Char::isLetter)
            }
            j++
        }
        return to
    }
}

internal fun CharSequence.indexOfOrEnd(mark: String, from: Int, ignoreCase: Boolean = false): Int =
    indexOf(mark, from, ignoreCase).let { if (it < 0) length else it }

internal fun CharSequence.indexAfterOrEnd(mark: String, from: Int): Int = (indexOfOrEnd(mark, from) + mark.length).coerceAtMost(length)

internal inline fun CharSequence.skipWhile(from: Int, to: Int = length, matches: (Char) -> Boolean): Int {
    var at = from
    while (at < to && matches(this[at])) at++
    return at
}
