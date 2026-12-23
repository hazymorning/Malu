package io.github.hazymorning.malu

import android.os.Looper
import org.robolectric.Shadows.shadowOf

internal fun waitUntil(what: String, done: () -> Boolean) {
    val end = System.nanoTime() + 20_000_000_000
    while (!done()) {
        shadowOf(Looper.getMainLooper()).idle()
        check(System.nanoTime() < end) { "waited for $what" }
        Thread.sleep(5)
    }
}
