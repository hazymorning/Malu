package io.github.hazymorning.malu.web

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputGateTest {
    private var now = 1_000_000L
    private val gate = InputGate { now }

    @Test
    fun inputCountsForFiveSecondsOnly() {
        gate.note(starts = true)
        now += InputGate.WINDOW
        assertTrue(gate.recent())
        now += 1
        assertFalse(gate.recent())
    }

    @Test
    fun aTouchBeforeTheDeviceSleptDoesNotCountOnceItWakes() {
        gate.note(starts = true)
        now += 3_600_000
        assertFalse(gate.recent())
        assertTrue(gate.untouchedFor(3_600_000))
    }

    @Test
    fun noInputYetRightAfterTheDeviceStarts() {
        val early = InputGate { 2_000L }
        assertFalse(early.recent())
        assertTrue(early.untouchedFor(60_000))
        assertEquals(0L, early.inputs)
    }

    @Test
    fun aTouchIsOneInputHoweverLongTheFingerMoves() {
        gate.note(startsInput(MotionEvent.ACTION_DOWN))
        repeat(1_200) {
            now += 8
            gate.note(startsInput(MotionEvent.ACTION_MOVE))
        }
        gate.note(startsInput(MotionEvent.ACTION_UP))
        assertEquals(1L, gate.inputs)
        assertTrue("a long drag still counts as it ends", gate.recent())
        gate.note(startsInput(MotionEvent.ACTION_POINTER_DOWN))
        assertEquals(2L, gate.inputs)
    }

    @Test
    fun theSettledStartWaitsForTheFingerToRest() {
        gate.note(starts = true)
        now += 1_000
        assertFalse(gate.untouchedFor(2_000))
        now += 1_000
        assertTrue(gate.untouchedFor(2_000))
    }
}
