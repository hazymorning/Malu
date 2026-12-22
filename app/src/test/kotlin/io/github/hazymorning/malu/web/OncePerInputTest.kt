package io.github.hazymorning.malu.web

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OncePerInputTest {
    private var now = 0L
    private val input = InputGate { now }

    private fun touch(at: Long, action: Int = MotionEvent.ACTION_DOWN) {
        now = at
        input.note(startsInput(action))
    }

    private fun shows(dialogs: OncePerInput, covered: Boolean = false, preview: Boolean = false, length: Int = 12) =
        dialogShows(covered, preview, length, dialogs)

    @Test
    fun aDialogShowsOnceForEachTouch() {
        val dialogs = OncePerInput(input)
        touch(10_000)
        now = 10_200
        assertTrue(shows(dialogs))
        now = 10_700
        assertFalse(shows(dialogs))
        now = 11_200
        assertFalse(shows(dialogs))
        touch(12_000)
        now = 12_100
        assertTrue(shows(dialogs))
    }

    @Test
    fun noneWithoutARecentTouch() {
        now = 10_000
        assertFalse(shows(OncePerInput(input)))
        touch(10_000)
        now = 70_000
        assertFalse(shows(OncePerInput(input)))
    }

    @Test
    fun noneAboveAnotherScreenInThePreviewOrTooLongToLayOut() {
        val dialogs = OncePerInput(input)
        touch(10_000)
        assertFalse(shows(dialogs, covered = true))
        assertFalse(shows(dialogs, preview = true, length = 40))
        assertFalse(shows(dialogs, length = 2_000_000))
        assertTrue("none of these uses the touch up", shows(dialogs, length = 300))
    }

    @Test
    fun aTapThatOpensSettingsOpensNoDialogAboveThem() {
        val dialogs = OncePerInput(input)
        now = 10_000
        assertFalse(opensSettings(input, dialogs))
        touch(10_000)
        now = 10_050
        assertTrue(opensSettings(input, dialogs))
        assertFalse(shows(dialogs))
        touch(15_000)
        now = 15_100
        assertTrue(shows(dialogs))
        now = 17_000
        assertTrue(opensSettings(input, dialogs))
        now = 21_000
        assertFalse(opensSettings(input, dialogs))
    }

    @Test
    fun oneRemovalForEachTouchHoweverLongTheFingerMoves() {
        val removals = OncePerInput(input)
        touch(10_000)
        var removed = 0
        for (move in 1..120) {
            touch(10_000L + 8 * move, MotionEvent.ACTION_MOVE)
            if (removals.allow()) removed++
        }
        touch(11_000, MotionEvent.ACTION_UP)
        assertEquals(1, removed)
        touch(12_000)
        now = 12_400
        assertTrue(removals.allow())
        val drop = OncePerInput(input)
        touch(20_000)
        for (move in 1..1_200) touch(20_000L + 8 * move, MotionEvent.ACTION_MOVE)
        touch(29_700, MotionEvent.ACTION_UP)
        now = 29_710
        assertTrue(drop.allow())
    }
}
