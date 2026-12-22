package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.data.FontStore
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater

object FontInfo {
    /** A [variable] face draws every weight itself; [weight] is the one it shows by default. */
    class Face(val family: String, val weight: Int, val italic: Boolean, val format: String, val variable: Boolean = false)

    fun read(bytes: ByteArray, fileName: String?, known: Face? = null): Face? = try {
        when (int(bytes, 0)) {
            TRUETYPE, TRUE -> sfnt(bytes, "ttf")
            OPENTYPE -> sfnt(bytes, "otf")
            WOFF -> woff(bytes)
            WOFF2 -> variesPacked(bytes).let { variable -> known?.let { woff2(it, variable) } ?: fromName(fileName, variable) }
            else -> null
        }
    } catch (e: RuntimeException) {
        null
    } catch (e: DataFormatException) {
        null
    }

    private fun sfnt(bytes: ByteArray, format: String): Face? {
        val count = short(bytes, 4)
        val tables = (0 until count).associate { index ->
            val record = 12 + index * 16
            String(bytes, record, 4, Charsets.ISO_8859_1) to (int(bytes, record + 8) to int(bytes, record + 12))
        }
        fun table(tag: String) = tables[tag]?.let { (offset, length) -> bytes.copyOfRange(offset, offset + length) }
        return face(table("name") ?: return null, table("OS/2"), table("fvar"), format)
    }

    private fun woff(bytes: ByteArray): Face? {
        val count = short(bytes, 12)
        val tables = (0 until count).associate { index ->
            val record = 44 + index * 20
            val tag = String(bytes, record, 4, Charsets.ISO_8859_1)
            val offset = int(bytes, record + 4)
            val packed = int(bytes, record + 8)
            val length = int(bytes, record + 12)
            tag to {
                when {
                    packed < 0 || length !in 0..FontStore.MAX_SIZE -> null
                    packed >= length -> bytes.copyOfRange(offset, offset + length)
                    else -> {
                        val inflater = Inflater()
                        try {
                            inflater.setInput(bytes, offset, packed)
                            ByteArray(length).also { inflater.inflate(it) }
                        } finally {
                            inflater.end()
                        }
                    }
                }
            }
        }
        val name = tables["name"]?.invoke() ?: return null
        return face(name, tables["OS/2"]?.invoke(), tables["fvar"]?.invoke(), "woff")
    }

    fun family(name: String): String? = name.replace(INVISIBLE, "").replace(CONTROLS, " ").replace(SPACES, " ").trim()
        .take(MAX_FAMILY).trim().takeIf { it.isNotEmpty() }

    private fun face(name: ByteArray, os2: ByteArray?, axes: ByteArray?, format: String): Face? {
        val family = listOfNotNull(nameOf(name, TYPOGRAPHIC_FAMILY), nameOf(name, FAMILY)).firstNotNullOfOrNull(::family)
            ?: return null
        val weight = os2?.takeIf { it.size >= 6 }?.let { short(it, 4) }?.takeIf { it in 1..1000 } ?: 400
        val selection = os2?.takeIf { it.size >= 64 }?.let { short(it, 62) } ?: 0
        val italic = selection and ITALIC != 0 || selection and OBLIQUE != 0
        return Face(family, weight, italic, format, varies(axes))
    }

    /** Whether one of a font's [axes] is its weight. */
    private fun varies(axes: ByteArray?): Boolean =
        axes != null && (0 until short(axes, 8)).any { int(axes, short(axes, 4) + it * short(axes, 10)) == WEIGHT_AXIS }

    /** The same for a WOFF2 file, of whose tables only the list is not compressed: whether it has axes at all. */
    private fun variesPacked(bytes: ByteArray): Boolean {
        var at = 48
        // Of a length each byte but the last has its highest bit set.
        fun afterLength(from: Int) = (from until bytes.size).first { bytes[it] >= 0 } + 1
        repeat(short(bytes, 12)) {
            val flags = bytes[at].toInt()
            val tag = flags and 0x3f
            if (tag == PACKED_AXES) return true
            at = afterLength(if (tag == PACKED_OTHER) at + 5 else at + 1)
            // A table that is stored in another shape has a second length.
            val asItIs = if (tag == PACKED_GLYPHS || tag == PACKED_GLYPHS + 1) 3 else 0
            if (flags shr 6 and 3 != asItIs) at = afterLength(at)
        }
        return false
    }

    private fun nameOf(table: ByteArray, id: Int): String? {
        val count = short(table, 2)
        val strings = short(table, 4)
        val found = (0 until count).map { index ->
            val record = 6 + index * 12
            NameRecord(short(table, record), short(table, record + 4), short(table, record + 6), short(table, record + 8),
                short(table, record + 10))
        }.filter { it.name == id }
        val best = found.minByOrNull { record ->
            when {
                record.platform == WINDOWS && record.language == ENGLISH -> 0
                record.platform == WINDOWS || record.platform == UNICODE -> 1
                else -> 2
            }
        } ?: return null
        val start = strings + best.offset
        val text = if (best.platform == WINDOWS || best.platform == UNICODE) {
            String(table, start, best.length, Charsets.UTF_16BE)
        } else {
            String(table, start, best.length, Charsets.ISO_8859_1)
        }
        return text.takeIf { it.isNotBlank() }
    }

    private fun woff2(known: Face, variable: Boolean): Face? {
        val family = family(known.family) ?: return null
        return Face(family, known.weight.takeIf { it in 1..1000 } ?: 400, known.italic, "woff2", variable)
    }

    /**
     * A WOFF2 file keeps its name compressed in a way that Android cannot read, so its file's name has to do: the family is
     * what stands before the version, the script or the first word on the style, as in `open-sans-v40-latin-700italic`.
     */
    private fun fromName(fileName: String?, variable: Boolean): Face? {
        val words = fileName.orEmpty().substringBeforeLast('.').replace(HUMP, " ").split(' ', '-', '_', '.').filter { it.isNotEmpty() }
        val named = 1 + words.drop(1).takeWhile { !STYLE.matches(it) }.size
        val style = words.drop(named).joinToString("").lowercase()
        val weight = HUNDREDS.find(style)?.value?.toInt() ?: WEIGHTS.entries.firstOrNull { (word, _) -> word in style }?.value ?: 400
        val family = family(words.take(named).joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }) ?: return null
        return Face(family, weight, "italic" in style || "oblique" in style, "woff2", variable)
    }

    private class NameRecord(val platform: Int, val language: Int, val name: Int, val length: Int, val offset: Int)

    private fun int(bytes: ByteArray, at: Int): Int = ByteBuffer.wrap(bytes, at, 4).int

    private fun short(bytes: ByteArray, at: Int): Int = ByteBuffer.wrap(bytes, at, 2).short.toInt() and 0xffff

    private const val TRUETYPE = 0x00010000
    private const val TRUE = 0x74727565
    private const val OPENTYPE = 0x4f54544f
    private const val WOFF = 0x774f4646
    private const val WOFF2 = 0x774f4632
    private const val WEIGHT_AXIS = 0x77676874

    /** How WOFF2 numbers the tables it knows: the axes, one it does not know, and the glyphs with their places. */
    private const val PACKED_AXES = 47
    private const val PACKED_OTHER = 63
    private const val PACKED_GLYPHS = 10
    private const val FAMILY = 1
    private const val TYPOGRAPHIC_FAMILY = 16
    private const val UNICODE = 0
    private const val WINDOWS = 3
    private const val ENGLISH = 0x409
    private const val ITALIC = 1
    private const val OBLIQUE = 1 shl 9
    private const val MAX_FAMILY = 100
    private val INVISIBLE = Regex("\\p{Cf}")
    private val CONTROLS = Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]")
    private val SPACES = Regex("\\s+")

    /** Where a word begins in a name such as `OpenSans`. */
    private val HUMP = Regex("(?<=[a-z])(?=[A-Z])")
    private val HUNDREDS = Regex("[1-9]00")
    private val STYLE = Regex(
        "v\\d+|[1-9]00(?:italic)?|latin|greek|cyrillic|vietnamese|regular|normal|roman|variable|var|vf|wght|webfont|(?:italic|oblique|" +
            "extra|ultra|semi|demi|thin|light|book|medium|bold|black|heavy)+",
        RegexOption.IGNORE_CASE,
    )
    private val WEIGHTS = linkedMapOf(
        "extralight" to 200, "ultralight" to 200, "semibold" to 600, "demibold" to 600, "extrabold" to 800,
        "ultrabold" to 800, "thin" to 100, "light" to 300, "medium" to 500, "bold" to 700, "black" to 900, "heavy" to 900,
    )
}
