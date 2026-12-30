package io.github.hazymorning.malu

import android.os.Process
import android.os.SystemClock
import android.util.Log

object StartLog {
    fun mark(what: String) {
        Log.i("MaluStart", "${SystemClock.uptimeMillis() - Process.getStartUptimeMillis()} $what")
    }
}
