package io.github.hazymorning.malu.web

import android.view.MotionEvent
import java.util.concurrent.atomic.AtomicLong

/** The user's input on a page, which no code of the page can make. */
internal class InputGate(private val clock: () -> Long) {
    private val count = AtomicLong()
    @Volatile private var last: Long? = null

    /** How many inputs began: a touch counts once as the finger goes down, a key press or an edit once each. */
    val inputs: Long get() = count.get()

    fun note(starts: Boolean) {
        if (starts) count.incrementAndGet()
        last = clock()
    }

    fun recent(): Boolean {
        val at = last ?: return false
        return clock() - at <= WINDOW
    }

    fun untouchedFor(time: Long): Boolean {
        val at = last ?: return true
        return clock() - at >= time
    }

    companion object {
        const val WINDOW = 5_000L
    }
}

/** Allows something once for each recent input, so that a page cannot repeat it by itself. */
internal class OncePerInput(private val gate: InputGate) {
    private var used = 0L

    fun allow(): Boolean {
        val input = gate.inputs
        if (!gate.recent() || input == used) return false
        used = input
        return true
    }
}

internal fun startsInput(action: Int): Boolean = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
