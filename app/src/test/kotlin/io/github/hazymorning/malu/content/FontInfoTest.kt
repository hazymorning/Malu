package io.github.hazymorning.malu.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class FontInfoTest {
    /** The head of a WOFF2 file, with no tables after it. */
    private val woff2 = byteArrayOf(0x77, 0x4F, 0x46, 0x32) + ByteArray(44)

    private fun face(fileName: String) = FontInfo.read(woff2, fileName)?.let { "${it.family} ${it.weight}${if (it.italic) " italic" else ""}" }

    @Test
    fun aWoff2FileGoesByItsNameUpToTheVersionTheScriptOrTheStyle() {
        val faces = mapOf(
            "open-sans-v40-latin-regular.woff2" to "Open Sans 400",
            "open-sans-v40-latin-700.woff2" to "Open Sans 700",
            "open-sans-v40-latin-700italic.woff2" to "Open Sans 700 italic",
            "source-sans-3-v15-latin-600.woff2" to "Source Sans 3 600",
            "source-code-pro-latin-ext-400-normal.woff2" to "Source Code Pro 400",
            "noto-sans-jp-v53-latin_japanese-500.woff2" to "Noto Sans Jp 500",
            "black-ops-one-v20-latin-regular.woff2" to "Black Ops One 400",
            "OpenSans-SemiBoldItalic.woff2" to "Open Sans 600 italic",
            "OpenSans-ExtraLight.woff2" to "Open Sans 200",
            "Roboto_Condensed-Bold.woff2" to "Roboto Condensed 700",
            "Inter-roman.var.woff2" to "Inter 400",
            "InterVariable-Italic.woff2" to "Inter 400 italic",
            "Cabin.woff2" to "Cabin 400",
        )
        assertEquals(faces, faces.keys.associateWith(::face))
        assertNull(face(".woff2"))
    }

    /** A font of nothing but a name and, with [axis], one axis of that name. */
    private fun font(axis: String?): ByteArray {
        val name = ByteArrayOutputStream().also { DataOutputStream(it).run { listOf(0, 1, 18, 3, 1, 0x409, 1, 10, 0).forEach(::writeShort); write("Inter".toByteArray(Charsets.UTF_16BE)) } }.toByteArray()
        val fvar = axis?.let { tag -> ByteArrayOutputStream().also { DataOutputStream(it).run { listOf(1, 0, 16, 2, 1, 20, 0, 0).forEach(::writeShort); writeBytes(tag); write(ByteArray(16)) } }.toByteArray() }
        val tables = listOfNotNull("name" to name, fvar?.let { "fvar" to it })
        return ByteArrayOutputStream().also { out ->
            DataOutputStream(out).run {
                writeInt(0x00010000)
                listOf(tables.size, 0, 0, 0).forEach(::writeShort)
                var at = 12 + 16 * tables.size
                for ((tag, bytes) in tables) {
                    writeBytes(tag)
                    listOf(0, at, bytes.size).forEach(::writeInt)
                    at += bytes.size
                }
                tables.forEach { (_, bytes) -> write(bytes) }
            }
        }.toByteArray()
    }

    @Test
    fun aFontWithAnAxisForItsWeightDrawsEveryWeight() {
        assertEquals(listOf(true, false, false), listOf("wght", "opsz", null).map { FontInfo.read(font(it), "a.ttf")!!.variable })
        assertEquals("Inter", FontInfo.read(font("wght"), "a.ttf")!!.family)
        val cabin = File("src/main/assets/web/cabin.woff2").readBytes()
        assertTrue("a WOFF2 file lists its tables uncompressed", FontInfo.read(cabin, "cabin-variable.woff2")!!.variable)
    }
}
