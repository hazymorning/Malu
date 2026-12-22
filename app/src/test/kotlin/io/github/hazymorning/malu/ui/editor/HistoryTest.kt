package io.github.hazymorning.malu.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private val history = History()
    private var text = ""

    private fun edit(at: Int, removed: String, added: String) {
        apply(Edit(at, removed, added).also(history::record))
    }

    private fun apply(edit: Edit) {
        assertEquals(edit.removed, text.substring(edit.at, edit.at + edit.removed.length))
        text = text.replaceRange(edit.at, edit.at + edit.removed.length, edit.added)
    }

    private fun type(word: String) = word.forEach { edit(text.length, "", it.toString()) }

    @Test
    fun aWordTypedInOneGoIsOneStep() {
        type("const a")
        history.undo()?.let(::apply)
        assertEquals("", text)
        assertFalse(history.canUndo)
        history.redo()?.let(::apply)
        assertEquals("const a", text)
    }

    @Test
    fun aNewLineStartsAStepOfItsOwn() {
        type("if {")
        edit(4, "", "\n  ")
        type("on")
        history.undo()?.let(::apply)
        assertEquals("if {\n  ", text)
        history.undo()?.let(::apply)
        assertEquals("if {", text)
        history.undo()?.let(::apply)
        assertEquals("", text)
    }

    @Test
    fun aKeyboardThatSendsTheWholeWordAgainTypesOn() {
        edit(0, "", "h")
        edit(0, "h", "he")
        edit(0, "he", "hey")
        history.undo()?.let(::apply)
        assertEquals("", text)
    }

    @Test
    fun deletingLetterByLetterIsOneStep() {
        type("light")
        edit(4, "t", "")
        edit(3, "h", "")
        history.undo()?.let(::apply)
        assertEquals("light", text)
        history.undo()?.let(::apply)
        assertEquals("", text)
    }

    @Test
    fun aNewEditEndsWhatCouldBeMadeAgain() {
        type("a")
        history.undo()?.let(::apply)
        assertTrue(history.canRedo)
        type("b")
        assertFalse(history.canRedo)
        assertNull(history.redo())
    }

    @Test
    fun anEditThatChangesNothingIsNoStep() {
        history.record(Edit(3, "same", "same"))
        assertFalse(history.canUndo)
    }
}
