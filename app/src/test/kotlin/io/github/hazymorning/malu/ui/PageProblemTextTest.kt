package io.github.hazymorning.malu.ui

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.web.PageProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PageProblemTextTest {
    private val words = mapOf(
        R.string.problem_from_page to "Dashboard: %1\$s",
        R.string.problem_failed to "%1\$s didn’t work: %2\$s",
        R.string.problem_script to "Script error: %1\$s",
        R.string.problem_entity to "%1\$s doesn’t exist in Home Assistant.",
        R.string.problem_no_answer to "Home Assistant didn’t answer.",
    )

    private fun text(problem: PageProblem) =
        problemText(problem) { id, arguments -> String.format(Locale.ROOT, words.getValue(id), *arguments) }

    @Test
    fun whatAPageReportsIsMarkedAsTheDashboards() {
        assertEquals("Dashboard: Script error: boom is not defined", text(PageProblem("script", "boom is not defined")))
        assertEquals(
            "Dashboard: Sign in didn’t work: Your session has ended",
            text(PageProblem("failed", "Sign in", "Your session has ended")),
        )
        assertEquals("Dashboard: light.hall didn’t work: Home Assistant didn’t answer.", text(PageProblem("failed", "light.hall")))
    }

    @Test
    fun onOneShortLine() {
        val shown = text(PageProblem("entity", "Your login has expired.\n\n\n\nOpen Settings " + "and sign in again ".repeat(200)))
        assertTrue(shown, shown.startsWith("Dashboard: Your login has expired. Open Settings and sign in again"))
        assertFalse(shown.contains('\n'))
        assertTrue(shown.length.toString(), shown.length < 160)
        assertTrue(shown.endsWith("… doesn’t exist in Home Assistant."))
    }

    @Test
    fun everyBreakAndControlIsASpaceTheSameOnThePhoneAsHere() {
        assertEquals("Dashboard: Script error: a b c d e f", text(PageProblem("script", "a\u0085b\u2028c\u2029d\u000Be\u0007f")))
        assertEquals("Dashboard: Script error: sign in", text(PageProblem("script", "\u3000sign\u00A0\u0000in\u0085")))
    }

    @Test
    fun noTextOfAPageTurnsTheAppsWordsAround() {
        assertEquals("Dashboard: Script error: niaga ni ngis", text(PageProblem("script", "\u202Eniaga ni ngis\u202C")))
        assertEquals("Dashboard: Script error: a b", text(PageProblem("script", "a \u2067\u2066\u2068 b\u2069")))
    }
}
