package io.github.hazymorning.malu

import android.annotation.SuppressLint
import android.os.Process
import android.os.SystemClock
import android.util.Log

object StartLog {
    @SuppressLint("PrivateApi")
    val variant: String = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.malu.start") as String

    fun mark(what: String) {
        Log.i("MaluStart", "${SystemClock.uptimeMillis() - Process.getStartUptimeMillis()} $what")
    }
}
