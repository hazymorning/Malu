package io.github.hazymorning.malu.ui.settings

import io.github.hazymorning.malu.content.BackupFont
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.data.FontStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64

class InstallFontsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun font(family: String, format: String, bytes: ByteArray) =
        BackupFont(family, format = format, data = Base64.getEncoder().encodeToString(bytes))

    @Test
    fun theFontsThatCannotComeInAreCounted() = runTest {
        val fonts = FontStore(folder.newFolder("fonts")).apply { load() }
        val woff2 = "wOF2".encodeToByteArray() + ByteArray(44)
        val backup = Imported.Everything(
            blocks = emptyList(),
            fonts = listOf(
                font("Cabin", "woff2", woff2),
                font("Cabin", "woff2", woff2),
                font("Plain", "ttf", byteArrayOf(1, 2, 3, 4)),
                BackupFont("Broken", format = "woff2", data = "not base64"),
            ),
        )
        assertEquals(2, installFonts(fonts, backup))
        assertEquals(listOf("Cabin"), fonts.fonts.value.map { it.family })
    }
}
