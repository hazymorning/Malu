package io.github.hazymorning.malu.data

import androidx.core.util.AtomicFile
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class JsonFile<T>(file: File, private val serializer: KSerializer<T>) {
    private val atomic = AtomicFile(file)

    /** The stored value; null when there is none or it cannot be read. */
    @Synchronized
    fun read(): T? = try {
        HaJson.decodeFromString(serializer, atomic.readFully().decodeToString())
    } catch (e: Exception) {
        null
    }

    @Synchronized
    fun tryWrite(value: T): Boolean = try {
        atomic.write(HaJson.encodeToString(serializer, value).encodeToByteArray())
        true
    } catch (e: IOException) {
        false
    }

    /** Writes what [latest] gives, or deletes the file for null; asked under the lock, so the last writer wins. */
    @Synchronized
    fun writeLatest(latest: () -> T?) {
        val value = latest()
        if (value == null) delete() else tryWrite(value)
    }

    fun exists(): Boolean = atomic.baseFile.exists()

    @Synchronized
    fun delete() = atomic.delete()
}

/** Writes the file whole: whatever ends the process meanwhile leaves the content before or this one. */
internal fun AtomicFile.write(bytes: ByteArray) {
    val stream = startWrite()
    try {
        stream.write(bytes)
        finishWrite(stream)
    } catch (e: Exception) {
        failWrite(stream)
        throw e
    }
}

/** Runs a job in [scope] after a delay; calls that come before it starts share that run. */
internal class Coalesced(private val scope: CoroutineScope) {
    private val waiting = AtomicBoolean(false)

    fun launch(delayMillis: Long = 0, job: () -> Unit) {
        if (!waiting.compareAndSet(false, true)) return
        scope.launch {
            delay(delayMillis)
            waiting.set(false)
            job()
        }
    }
}
