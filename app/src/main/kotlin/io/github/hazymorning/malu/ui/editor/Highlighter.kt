package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.Palette

enum class Token { TAG, ATTRIBUTE, STRING, NUMBER, COMMENT, PLACEHOLDER, KEYWORD }

data class Span(val start: Int, val end: Int, val token: Token)

class Highlighted(val text: String, val spans: List<Span>)

object Highlighter {
    private val rawTextElement = Regex("""<(style|script)(?=[\s/>])""", RegexOption.IGNORE_CASE)

    /** The at-rules whose block holds rules where they stand among rules; every other block holds declarations. */
    private val ruleAtRules = setOf("media", "supports", "container", "layer", "scope", "starting-style", "keyframes")

    private val jsKeywords = setOf(
        "async", "await", "break", "case", "catch", "class", "const", "continue", "default", "delete", "do", "else",
        "export", "extends", "false", "finally", "for", "from", "function", "if", "import", "in", "instanceof", "let",
        "new", "null", "of", "return", "static", "switch", "this", "throw", "true", "try", "typeof", "undefined", "var",
        "void", "while", "yield",
    )

    fun spans(kind: BlockKind, text: String): List<Span> = when (kind) {
        BlockKind.MODULE -> html(text)
        BlockKind.STYLE -> css(text, 0, text.length)
        BlockKind.SCRIPT -> js(text, 0, text.length)
    }

    /** Hands [add] the look of the [spans] and [problems] of [text] that reach into [sight]. */
    fun styles(text: CharSequence, spans: List<Span>, problems: List<Diagnostic>, palette: Palette, sight: IntRange, add: (SpanStyle, Int, Int) -> Unit) {
        for (span in spans) {
            if (span.end <= sight.first || span.start > sight.last) continue
            val style = when (span.token) {
                Token.TAG, Token.KEYWORD -> SpanStyle(fontWeight = FontWeight.SemiBold)
                Token.ATTRIBUTE -> SpanStyle(color = palette.codeAttribute)
                Token.STRING -> SpanStyle(color = palette.codeString)
                Token.NUMBER -> SpanStyle(color = palette.codeNumber)
                Token.COMMENT -> SpanStyle(color = palette.codeComment)
                Token.PLACEHOLDER -> SpanStyle(color = palette.ink, background = if (whole(text, span)) palette.accentSoft else Color.Unspecified)
            }
            add(style, span.start, span.end)
        }
        for (problem in problems) {
            val range = problem.range ?: continue
            // A problem without length, such as a missing value, underlines the character after it.
            val end = if (range.collapsed) range.end + 1 else range.end
            if (end > text.length || end <= sight.first || range.start > sight.last) continue
            val color = if (problem.severity == Severity.ERROR) palette.danger else palette.warning
            add(SpanStyle(textDecoration = TextDecoration.Underline, color = color), range.start, end)
        }
    }

    /** A placeholder lies on its tone once it is closed and holds no brace; `ha` in a script always does. */
    private fun whole(text: CharSequence, span: Span): Boolean {
        if (!text.startsWith("{{", span.start)) return true
        return span.end - span.start >= 4 && text.startsWith("}}", span.end - 2) && (span.start + 2 until span.end - 2).none { text[it] in "{}" }
    }

    private fun html(text: String): List<Span> {
        val spans = mutableListOf<Span>()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("<!--", i) -> {
                    val end = text.indexOf("-->", i + 4).let { if (it < 0) text.length else it + 3 }
                    spans += Span(i, end, Token.COMMENT)
                    i = end
                }
                text.startsWith("{{", i) -> i = placeholder(text, i, spans)
                text[i] == '<' && i + 1 < text.length && (text[i + 1].isLetter() || text[i + 1] == '/') -> {
                    val raw = rawTextElement.matchAt(text, i)?.groupValues?.get(1)?.lowercase()
                    i = tag(text, i, spans)
                    if (raw != null) i = rawText(text, raw, i, spans)
                }
                else -> i++
            }
        }
        return spans
    }

    /** The text of a style or script element runs from [from] to its end tag and is code, not markup. */
    private fun rawText(text: String, name: String, from: Int, spans: MutableList<Span>): Int {
        val end = text.indexOf("</$name", from, ignoreCase = true).let { if (it < 0) text.length else it }
        placeholders(text, from, end, spans)
        spans += if (name == "style") css(text, from, end) else js(text, from, end)
        return end
    }

    private fun tag(text: String, from: Int, spans: MutableList<Span>): Int {
        var i = from + 1
        if (i < text.length && text[i] == '/') i++
        val nameStart = i
        while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '-')) i++
        spans += Span(from, i, Token.TAG)
        if (nameStart == i) return i
        while (i < text.length && text[i] != '>') {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c == '/' -> {
                    spans += Span(i, i + 1, Token.TAG)
                    i++
                }
                c == '=' -> i++
                c == '"' || c == '\'' -> {
                    val end = text.indexOf(c, i + 1).let { if (it < 0) text.length else it + 1 }
                    spans += Span(i, end, Token.STRING)
                    placeholders(text, i, end, spans)
                    i = end
                }
                c == '{' && text.startsWith("{{", i) -> i = placeholder(text, i, spans)
                c == '<' -> return i
                else -> {
                    val start = i
                    while (i < text.length && !text[i].isWhitespace() && text[i] != '=' && text[i] != '>' && text[i] != '/') i++
                    spans += Span(start, i, Token.ATTRIBUTE)
                }
            }
        }
        if (i < text.length) {
            spans += Span(i, i + 1, Token.TAG)
            i++
        }
        return i
    }

    private fun placeholder(text: String, from: Int, spans: MutableList<Span>, limit: Int = text.length): Int {
        val close = text.indexOf("}}", from + 2)
        val end = if (close < 0 || close >= limit) limit else close + 2
        spans += Span(from, end, Token.PLACEHOLDER)
        return end
    }

    private fun placeholders(text: String, from: Int, to: Int, spans: MutableList<Span>) {
        var i = from
        while (true) {
            val open = text.indexOf("{{", i)
            if (open < 0 || open >= to) return
            i = placeholder(text, open, spans, to)
        }
    }

    private fun css(text: String, from: Int, to: Int): List<Span> {
        val spans = mutableListOf<Span>()
        val holdsRules = ArrayDeque<Boolean>()
        var atRule: String? = null
        var i = from
        while (i < to) {
            val quote = Syntax.quoteAt(text, i, script = false, from, to)
            if (quote != null) {
                spans += quote.span(i)
                i = quote.end
                continue
            }
            val c = text[i]
            val declarations = holdsRules.lastOrNull() == false
            when {
                c == '{' -> {
                    holdsRules.addLast(!declarations && atRule in ruleAtRules)
                    atRule = null
                    i++
                }
                c == '}' || c == ';' -> {
                    if (c == '}') holdsRules.removeLastOrNull()
                    atRule = null
                    i++
                }
                c == '@' -> {
                    val start = i
                    i++
                    while (i < to && (text[i].isLetter() || text[i] == '-')) i++
                    atRule = text.substring(start + 1, i).lowercase()
                    spans += Span(start, i, Token.KEYWORD)
                }
                c == '#' && declarations -> {
                    val start = i
                    i++
                    while (i < to && text[i].isLetterOrDigit()) i++
                    spans += Span(start, i, Token.NUMBER)
                }
                c.isDigit() || (c == '.' && i + 1 < to && text[i + 1].isDigit() && declarations) -> {
                    val start = i
                    while (i < to && (text[i].isLetterOrDigit() || text[i] == '.' || text[i] == '%')) i++
                    spans += Span(start, i, Token.NUMBER)
                }
                c.isLetter() || c == '-' || c == '_' -> {
                    val start = i
                    while (i < to && (text[i].isLetterOrDigit() || text[i] == '-' || text[i] == '_')) i++
                    var j = i
                    while (j < to && text[j] == ' ') j++
                    when {
                        atRule != null -> Unit
                        !declarations -> spans += Span(start, i, Token.TAG)
                        j < to && text[j] == ':' -> spans += Span(start, i, Token.ATTRIBUTE)
                    }
                }
                else -> i++
            }
        }
        return spans
    }

    private fun js(text: String, from: Int, to: Int): List<Span> {
        val spans = mutableListOf<Span>()
        var i = from
        while (i < to) {
            val quote = Syntax.quoteAt(text, i, script = true, from, to)
            if (quote != null) {
                spans += quote.span(i)
                i = quote.end
                continue
            }
            val c = text[i]
            when {
                c.isDigit() -> {
                    val start = i
                    while (i < to && (text[i].isLetterOrDigit() || text[i] == '.' || text[i] == '_')) i++
                    spans += Span(start, i, Token.NUMBER)
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    val start = i
                    while (i < to && (text[i].isLetterOrDigit() || text[i] == '_' || text[i] == '$')) i++
                    val word = text.substring(start, i)
                    if (word in jsKeywords) spans += Span(start, i, Token.KEYWORD)
                    else if (word == "ha") spans += Span(start, i, Token.PLACEHOLDER)
                }
                else -> i++
            }
        }
        return spans
    }

    private fun Quote.span(start: Int) = Span(start, end, if (kind == Quote.Kind.STRING) Token.STRING else Token.COMMENT)
}
