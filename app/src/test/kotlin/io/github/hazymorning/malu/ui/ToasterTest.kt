package io.github.hazymorning.malu.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ToasterTest {
    private val Toaster.shown get() = state.currentSnackbarData?.visuals?.message

    @Test
    fun whatTheAppSaysReplacesWhatShows() = runTest {
        val toaster = Toaster(backgroundScope) { _, _ -> "Undo" }
        toaster.say("Lights deleted", undo = {})
        runCurrent()
        toaster.say("Copied")
        runCurrent()
        assertEquals("Copied", toaster.shown)
        assertNull(toaster.state.currentSnackbarData?.visuals?.actionLabel)
    }

    @Test
    fun anUndoTakenIsDoneOnce() = runTest {
        val toaster = Toaster(backgroundScope) { _, _ -> "Undo" }
        var undone = 0
        toaster.say("Lights deleted", undo = { undone++ })
        runCurrent()
        assertEquals("Undo", toaster.state.currentSnackbarData?.visuals?.actionLabel)
        toaster.state.currentSnackbarData?.performAction()
        toaster.state.currentSnackbarData?.performAction()
        runCurrent()
        assertEquals(1, undone)
        assertNull(toaster.shown)
    }

    @Test
    fun aProblemNeverTakesThePlaceOfAnUndo() = runTest {
        val toaster = Toaster(backgroundScope) { _, _ -> "Undo" }
        toaster.say("Lights deleted", undo = {})
        runCurrent()
        toaster.problem("Dashboard: Script error: boom")
        runCurrent()
        assertEquals("Lights deleted", toaster.shown)
        toaster.state.currentSnackbarData?.dismiss()
        runCurrent()
        assertEquals("Dashboard: Script error: boom", toaster.shown)
        toaster.problem("Dashboard: Script error: again")
        runCurrent()
        assertEquals("Dashboard: Script error: again", toaster.shown)
    }

    @Test
    fun aProblemThatShowsIsNotRepeated() = runTest {
        val toaster = Toaster(backgroundScope) { _, _ -> "Undo" }
        toaster.problem("Dashboard: Script error: boom")
        runCurrent()
        val first = toaster.state.currentSnackbarData
        toaster.problem("Dashboard: Script error: boom")
        runCurrent()
        assertSame(first, toaster.state.currentSnackbarData)
        first?.dismiss()
        runCurrent()
        assertNull(toaster.shown)
        toaster.problem("Dashboard: Script error: boom")
        runCurrent()
        assertEquals("Dashboard: Script error: boom", toaster.shown)
    }
}
