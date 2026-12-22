package io.github.hazymorning.malu.web

private val READ_ONLY = setOf("weather.get_forecasts", "calendar.get_events", "todo.get_items")

/** Whether a page may run [action] now: one that only reads at any time, others right after input and never in a preview. */
internal fun mayRun(action: String, preview: Boolean, recentInput: Boolean): Boolean =
    action in READ_ONLY || !preview && recentInput

private const val MAX_DIALOG_TEXT = 1_000

/** Whether a page's dialog may show: once for each input, never above another screen of the app or in a preview. */
internal fun dialogShows(covered: Boolean, preview: Boolean, length: Int, dialogs: OncePerInput): Boolean =
    !covered && !preview && length <= MAX_DIALOG_TEXT && dialogs.allow()

/** Whether a page may open Settings: right after the user's input, which then opens no dialog of the page. */
internal fun opensSettings(input: InputGate, dialogs: OncePerInput): Boolean {
    if (!input.recent()) return false
    dialogs.allow()
    return true
}

/** Whether a dragged card is over the bin: only in the user's own drag while editing, and never at its end. */
internal fun dragOverBin(phase: String, bin: Boolean, editing: Boolean, recentInput: Boolean): Boolean? = when {
    phase == "end" -> false
    editing && recentInput -> bin
    else -> null
}

/** What a page may send in a second, in characters; a message costs [least] at the least. */
internal class MessageBudget(private val perSecond: Int, private val least: Int) {
    private var second = -1L
    private var spent = 0L

    fun take(length: Int, now: Long): Boolean {
        if (now / 1000 != second) {
            second = now / 1000
            spent = 0
        }
        val cost = maxOf(length, least)
        if (spent + cost > perSecond) {
            spent = perSecond.toLong()
            return false
        }
        spent += cost
        return true
    }
}
