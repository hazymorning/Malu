package io.github.hazymorning.malu.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class LineBreaksTest {
    private var text = "one\ntwo\n\nfour\nfive"
    private val breaks = LineBreaks(text.count { it == '\n' }) { text }

    private fun edit(at: Int, removed: String, added: String) {
        text = text.replaceRange(at, at + removed.length, added)
        breaks.follow(Edit(at, removed, added))
    }

    private fun check() {
        assertEquals(text.count { it == '\n' }, breaks.all)
        for (place in listOf(text.length, 0, text.length / 2, minOf(3, text.length), text.length / 3)) {
            assertEquals("before $place in $text", text.substring(0, place).count { it == '\n' }, breaks.before(place))
        }
    }

    @Test
    fun countsForwardsAndBackwards() = check()

    @Test
    fun followsEditsBeforeAfterAndAcrossTheLastPlace() {
        breaks.before(9)
        edit(0, "", "zero\n")
        check()
        breaks.before(6)
        edit(12, "", "\n\n")
        check()
        breaks.before(8)
        edit(4, text.substring(4, 12), "x\ny")
        check()
        breaks.before(text.length)
        edit(0, text, "")
        check()
    }
}
