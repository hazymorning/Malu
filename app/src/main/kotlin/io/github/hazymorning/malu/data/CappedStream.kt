package io.github.hazymorning.malu.data

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

internal class CappedStream(input: InputStream, private var left: Long) : FilterInputStream(input) {
    class TooLong : IOException("Longer than allowed")

    override fun read(): Int = super.read().also { if (it >= 0) spend(1) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) spend(it.toLong()) }

    override fun skip(count: Long): Long = super.skip(count.coerceAtMost(left + 1)).also(::spend)

    private fun spend(count: Long) {
        left -= count
        if (left < 0) throw TooLong()
    }
}
