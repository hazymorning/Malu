package io.github.hazymorning.malu.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.ui.theme.Palette

/** Where in [text] what is looked for stands, [length] long each time, and which of the [places] is selected, or -1. */
internal data class Found(val text: String, val places: List<Int>, val length: Int, val current: Int) {
    fun styles(palette: Palette, sight: IntRange, add: (SpanStyle, Int, Int) -> Unit) {
        val other = SpanStyle(color = palette.ink, background = palette.accentSoft)
        val selected = SpanStyle(color = palette.onAccent, background = palette.accent)
        places.forEachIndexed { index, place -> if (place + length > sight.first && place <= sight.last) add(if (index == current) selected else other, place, place + length) }
    }
}

/** Looks for something in the code of [field] and puts something else in its place. The place it stands at is what is selected. */
@Stable
internal class Search(private val field: CodeField, val query: TextFieldState, val with: TextFieldState, exact: MutableState<Boolean>, open: MutableState<Boolean>) {
    var exact by exact
    var open by open
        private set

    /** Whether the keyboard comes up for it: not for what was typed on another screen. */
    var typing = !open.value
        private set

    val found: Found? by derivedStateOf {
        val query = query.text.toString()
        if (!this.open || query.isEmpty()) return@derivedStateOf null
        val places = places
        Found(field.code, places, query.length, if (field.selected.length == query.length) places.binarySearch(field.selected.min).coerceAtLeast(-1) else -1)
    }

    private val places by derivedStateOf { placesOf(query.text.toString(), field.code, this.exact) }

    /** Starts with what is selected, unless that runs over a line. */
    fun open() {
        val selected = field.code.substring(field.selected.min, field.selected.max)
        if (selected.isNotEmpty() && '\n' !in selected) query.edit { replace(0, length, selected) }
        query.edit { selection = TextRange(0, length) }
        typing = true
        open = true
    }

    fun close() {
        open = false
    }

    /** To the first place from the caret on, which the place found so far stays as more letters come. */
    fun follow() = go { places -> places.firstOrNull { it >= field.selected.min } ?: places.first() }

    fun next() = go { places -> places.firstOrNull { it >= field.selected.max } ?: places.first() }

    fun previous() = go { places -> places.lastOrNull { it < field.selected.min } ?: places.last() }

    /** Replaces the place it stands at and goes on to the next; without one it goes there first. */
    fun replace() {
        val found = found ?: return
        if (found.current >= 0) {
            val place = found.places[found.current]
            field.replace(place, place + found.length, with.text.toString())
        }
        next()
    }

    /** Returns how many there were. */
    fun replaceAll(): Int {
        val found = found?.takeIf { it.places.isNotEmpty() } ?: return 0
        field.apply(replaceAll(found.text, found.places, found.length, with.text.toString(), caret = field.selected.max))
        return found.places.size
    }

    private fun go(to: (List<Int>) -> Int) {
        val found = found ?: return
        if (found.places.isNotEmpty()) to(found.places).let { field.reveal(TextRange(it, it + found.length)) }
    }
}

@Composable
internal fun rememberSearch(field: CodeField, find: String?): Search {
    val query = rememberTextFieldState(find.orEmpty())
    val with = rememberTextFieldState()
    val exact = rememberSaveable { mutableStateOf(false) }
    val open = rememberSaveable { mutableStateOf(find != null) }
    return remember(field) { Search(field, query, with, exact, open) }
}
