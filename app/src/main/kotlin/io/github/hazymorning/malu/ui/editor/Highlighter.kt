package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.Palette

enum class Token { TAG, ATTRIBUTE, STRING, NUMBER, COMMENT, PLACEHOLDER, KEYWORD }

data class Span(val start: Int, val end: Int, val token: Token)

class Highlighted(val text: String, val spans: List<Span>)

object Highlighter {
    fun spans(kind: BlockKind, text: String): List<Span> {
        val tokenizer = Tokenizer(text)
        when (kind) {
            BlockKind.MODULE -> tokenizer.html()
            BlockKind.STYLE -> tokenizer.css(text.length)
            BlockKind.SCRIPT -> tokenizer.js(text.length)
        }
        return tokenizer.spans
    }

    fun tokens(text: CharSequence, spans: List<Span>, palette: Palette, sight: IntRange, add: (SpanStyle, Int, Int) -> Unit) {
        val plain = SpanStyle(color = palette.ink)
        val styles = Token.entries.associateWith { token ->
            when (token) {
                Token.TAG, Token.KEYWORD -> SpanStyle(fontWeight = FontWeight.SemiBold)
                Token.ATTRIBUTE -> SpanStyle(color = palette.codeAttribute)
                Token.STRING -> SpanStyle(color = palette.codeString)
                Token.NUMBER -> SpanStyle(color = palette.codeNumber)
                Token.COMMENT -> SpanStyle(color = palette.codeComment)
                Token.PLACEHOLDER -> plain.copy(background = palette.accentSoft)
            }
        }
        for (span in spans) {
            if (span.end <= sight.first || span.start > sight.last) continue
            add(if (span.token == Token.PLACEHOLDER && !whole(text, span)) plain else styles.getValue(span.token), span.start, span.end)
        }
    }

    fun problems(text: CharSequence, problems: List<Diagnostic>, palette: Palette, sight: IntRange, add: (SpanStyle, Int, Int) -> Unit) {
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
}

private class Tokenizer(private val text: String) {
    val spans = mutableListOf<Span>()
    private var at = 0

    private fun mark(end: Int, token: Token) {
        spans += Span(at, end, token)
        at = end
    }

    fun html() {
        while (at < text.length) {
            when {
                text.startsWith("<!--", at) -> mark(text.indexAfterOrEnd("-->", at + 4), Token.COMMENT)
                text.startsWith("{{", at) -> mark(text.indexAfterOrEnd("}}", at + 2), Token.PLACEHOLDER)
                text[at] == '<' && at + 1 < text.length && (text[at + 1].isLetter() || text[at + 1] == '/') -> {
                    val raw = rawTextElement.matchAt(text, at)?.groupValues?.get(1)?.lowercase()
                    tag()
                    if (raw != null) rawText(raw)
                }
                else -> at++
            }
        }
    }

    /** The text of a style or script element runs to its end tag and is code, not markup. */
    private fun rawText(name: String) {
        val end = text.indexOfOrEnd("</$name", at, ignoreCase = true)
        placeholders(at, end)
        if (name == "style") css(end) else js(end)
    }

    private fun tag() {
        val name = if (text.startsWith("</", at)) at + 2 else at + 1
        mark(text.skipWhile(name) { it.isLetterOrDigit() || it == '-' }, Token.TAG)
        if (at == name) return
        while (at < text.length && text[at] != '>') {
            val c = text[at]
            when {
                c.isWhitespace() || c == '=' -> at++
                c == '/' -> mark(at + 1, Token.TAG)
                c == '"' || c == '\'' -> {
                    val start = at
                    mark(text.indexAfterOrEnd(c.toString(), at + 1), Token.STRING)
                    placeholders(start, at)
                }
                c == '{' && text.startsWith("{{", at) -> mark(text.indexAfterOrEnd("}}", at + 2), Token.PLACEHOLDER)
                c == '<' -> return
                else -> mark(text.skipWhile(at) { !it.isWhitespace() && it !in "=>/" }, Token.ATTRIBUTE)
            }
        }
        if (at < text.length) mark(at + 1, Token.TAG)
    }

    private fun placeholders(from: Int, to: Int) {
        var open = text.indexOf("{{", from)
        while (open in 0 until to) {
            val end = text.indexAfterOrEnd("}}", open + 2).coerceAtMost(to)
            spans += Span(open, end, Token.PLACEHOLDER)
            open = text.indexOf("{{", end)
        }
    }

    fun css(to: Int) {
        val from = at
        val holdsRules = ArrayDeque<Boolean>()
        var atRule: String? = null
        while (at < to) {
            if (quote(script = false, from, to)) continue
            val c = text[at]
            val declarations = holdsRules.lastOrNull() == false
            when {
                c == '{' -> {
                    holdsRules.addLast(!declarations && atRule in ruleAtRules)
                    atRule = null
                    at++
                }
                c == '}' || c == ';' -> {
                    if (c == '}') holdsRules.removeLastOrNull()
                    atRule = null
                    at++
                }
                c == '@' -> {
                    val end = text.skipWhile(at + 1, to) { it.isLetter() || it == '-' }
                    atRule = text.substring(at + 1, end).lowercase()
                    mark(end, Token.KEYWORD)
                }
                c == '#' && declarations -> mark(text.skipWhile(at + 1, to, Char::isLetterOrDigit), Token.NUMBER)
                c.isDigit() || (c == '.' && at + 1 < to && text[at + 1].isDigit() && declarations) ->
                    mark(text.skipWhile(at, to) { it.isLetterOrDigit() || it == '.' || it == '%' }, Token.NUMBER)
                c.isLetter() || c == '-' || c == '_' -> {
                    val end = text.skipWhile(at, to) { it.isLetterOrDigit() || it == '-' || it == '_' }
                    val next = text.skipWhile(end, to) { it == ' ' }
                    when {
                        atRule != null -> at = end
                        !declarations -> mark(end, Token.TAG)
                        next < to && text[next] == ':' -> mark(end, Token.ATTRIBUTE)
                        else -> at = end
                    }
                }
                else -> at++
            }
        }
    }

    fun js(to: Int) {
        val from = at
        while (at < to) {
            if (quote(script = true, from, to)) continue
            val c = text[at]
            when {
                c.isDigit() -> mark(text.skipWhile(at, to) { it.isLetterOrDigit() || it == '.' || it == '_' }, Token.NUMBER)
                c.isLetter() || c == '_' || c == '$' -> {
                    val end = text.skipWhile(at, to) { it.isLetterOrDigit() || it == '_' || it == '$' }
                    when (text.substring(at, end)) {
                        in jsKeywords -> mark(end, Token.KEYWORD)
                        "ha" -> mark(end, Token.PLACEHOLDER)
                        else -> at = end
                    }
                }
                else -> at++
            }
        }
    }

    private fun quote(script: Boolean, from: Int, to: Int): Boolean {
        val quote = Syntax.quoteAt(text, at, script, from, to) ?: return false
        mark(quote.end, if (quote.kind == Quote.Kind.STRING) Token.STRING else Token.COMMENT)
        return true
    }
}

private val rawTextElement = Regex("""<(style|script)(?=[\s/>])""", RegexOption.IGNORE_CASE)

/** The at-rules whose block holds rules where they stand among rules; every other block holds declarations. */
private val ruleAtRules = setOf("media", "supports", "container", "layer", "scope", "starting-style", "keyframes")

private val jsKeywords = setOf(
    "async", "await", "break", "case", "catch", "class", "const", "continue", "default", "delete", "do", "else",
    "export", "extends", "false", "finally", "for", "from", "function", "if", "import", "in", "instanceof", "let",
    "new", "null", "of", "return", "static", "switch", "this", "throw", "true", "try", "typeof", "undefined", "var",
    "void", "while", "yield",
)
