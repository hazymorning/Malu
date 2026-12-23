package io.github.hazymorning.malu.util

private val INVISIBLE = Regex("\\p{Cf}")
private val WHITESPACE = Regex("[\\p{Z}\\p{Cc}]+")

/** Text from elsewhere on one line, without the characters that do not show, such as those that turn the reading direction. */
fun String.onOneLine(): String = replace(INVISIBLE, "").replace(WHITESPACE, " ").trim()

fun String.shortened(max: Int): String {
    if (length <= max) return this
    val cut = if (this[max - 2].isHighSurrogate()) max - 2 else max - 1
    return take(cut).trimEnd() + "…"
}
