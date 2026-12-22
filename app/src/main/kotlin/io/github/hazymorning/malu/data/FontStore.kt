package io.github.hazymorning.malu.data

import androidx.core.util.AtomicFile
import io.github.hazymorning.malu.content.FontInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@Serializable
data class FontFile(
    val id: String,
    val family: String,
    val weight: Int = 400,
    val italic: Boolean = false,
    val format: String,
    /** The file's SHA-256, so that the same font is not added twice. */
    val hash: String,
    /** Whether it draws every weight itself, not only [weight]. */
    val variable: Boolean = false,
)

sealed interface FontAdded {
    data class New(val font: FontFile) : FontAdded
    data class Known(val font: FontFile) : FontAdded
    data object TooLarge : FontAdded
    data object Unreadable : FontAdded
}

/** Fonts on the phone only: the dashboard's pages load them from here, never from the internet. */
class FontStore(private val dir: File) {
    private val index = JsonFile(File(dir, INDEX), ListSerializer(FontFile.serializer()))
    private val state = MutableStateFlow<List<FontFile>>(emptyList())

    val fonts: StateFlow<List<FontFile>> = state.asStateFlow()

    /** Reads the fonts and clears away every other file: those kept for an undo and those a write left unfinished. */
    @Synchronized
    fun load() {
        val fonts = index.read().orEmpty().filter { file(it).exists() }
        val known = fonts.mapTo(HashSet()) { file(it).name } + INDEX
        dir.listFiles()?.forEach { if (it.name !in known) it.delete() }
        state.value = fonts
    }

    fun file(font: FontFile): File = File(dir, "${font.id}.${font.format}")

    @Synchronized
    fun add(bytes: ByteArray, fileName: String?, known: FontInfo.Face? = null): FontAdded {
        if (bytes.size > MAX_SIZE) return FontAdded.TooLarge
        val face = FontInfo.read(bytes, fileName, known) ?: return FontAdded.Unreadable
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        state.value.firstOrNull { it.hash == hash }?.let { return FontAdded.Known(it) }
        val font = FontFile(UUID.randomUUID().toString(), face.family, face.weight, face.italic, face.format, hash, face.variable)
        AtomicFile(file(font)).write(bytes)
        save(state.value + font)
        return FontAdded.New(font)
    }

    /** Takes the font out; its file waits for [restore] until the next start. */
    @Synchronized
    fun delete(id: String): FontFile? {
        val font = state.value.firstOrNull { it.id == id } ?: return null
        if (!file(font).renameTo(deleted(font))) return null
        save(state.value - font)
        return font
    }

    @Synchronized
    fun restore(font: FontFile) {
        if (state.value.any { it.hash == font.hash } || !deleted(font).renameTo(file(font))) return
        save(state.value + font)
    }

    private fun deleted(font: FontFile) = File(dir, "${file(font).name}.deleted")

    private fun save(fonts: List<FontFile>) {
        state.value = fonts.sortedWith(compareBy({ it.family.lowercase() }, { it.weight }, { it.italic }))
        index.tryWrite(state.value)
    }

    companion object {
        /** Large enough for the fonts of whole scripts, such as Chinese. */
        const val MAX_SIZE = 32 * 1024 * 1024

        private const val INDEX = "fonts.json"
    }
}
