package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.data.FontAdded
import io.github.hazymorning.malu.data.FontInfo
import io.github.hazymorning.malu.data.FontStore
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun installFonts(fonts: FontStore, backup: Imported.Everything): Int = withContext(Dispatchers.IO) {
    backup.fonts.size - Transfer.unpack(backup.fonts).count { (font, bytes) ->
        val face = FontInfo.Face(font.family, font.weight, font.italic, font.format)
        val added = attempt { fonts.add(bytes, "${font.family}.${font.format}", face) }.getOrNull()
        added is FontAdded.New || added is FontAdded.Known
    }
}
