package io.github.hazymorning.malu.data

import androidx.core.util.AtomicFile
import io.github.hazymorning.malu.util.sha256
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

@Serializable
data class FontFile(
    val id: String,
    val family: String,
    val weight: Int = 400,
    val italic: Boolean = false,
    val format: String,
    val hash: String,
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

    val fonts: StateFlow<List<FontFile>>
        field = MutableStateFlow(emptyList())

    /** Every other file goes: those kept for an undo, and those a write left unfinished. */
    @Synchronized
    fun load() {
        val stored = index.read().orEmpty().filter { file(it).exists() }
        val known = stored.mapTo(HashSet()) { file(it).name } + INDEX
        dir.listFiles()?.forEach { if (it.name !in known) it.delete() }
        fonts.value = stored
    }

    fun file(font: FontFile): File = File(dir, "${font.id}.${font.format}")

    @Synchronized
    fun add(bytes: ByteArray, fileName: String?, known: FontInfo.Face? = null): FontAdded {
        if (bytes.size > MAX_SIZE) return FontAdded.TooLarge
        val face = FontInfo.read(bytes, fileName, known) ?: return FontAdded.Unreadable
        val hash = bytes.sha256()
        fonts.value.firstOrNull { it.hash == hash }?.let { return FontAdded.Known(it) }
        val font = FontFile(UUID.randomUUID().toString(), face.family, face.weight, face.italic, face.format, hash, face.variable)
        AtomicFile(file(font)).write(bytes)
        save(fonts.value + font)
        return FontAdded.New(font)
    }

    /** Takes the font out; its file waits for [restore] until the next start. */
    @Synchronized
    fun delete(id: String): FontFile? {
        val font = fonts.value.firstOrNull { it.id == id } ?: return null
        if (!file(font).renameTo(deleted(font))) return null
        save(fonts.value - font)
        return font
    }

    @Synchronized
    fun restore(font: FontFile) {
        if (fonts.value.any { it.hash == font.hash } || !deleted(font).renameTo(file(font))) return
        save(fonts.value + font)
    }

    private fun deleted(font: FontFile) = File(dir, "${file(font).name}.deleted")

    private fun save(next: List<FontFile>) {
        fonts.value = next.sortedWith(compareBy({ it.family.lowercase() }, { it.weight }, { it.italic }))
        index.tryWrite(fonts.value)
    }

    companion object {
        /** Large enough for the fonts of whole scripts, such as Chinese. */
        const val MAX_SIZE = 32 * 1024 * 1024

        private const val INDEX = "fonts.json"
    }
}
