package io.github.hazymorning.malu.data

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** The app's name before Malu and the names it gave styles, events and paths; the only place the former name appears. */
object FormerName {
    internal const val NAME = "balm"
    private val TITLE = NAME.replaceFirstChar(Char::uppercaseChar)
    private const val FOLDER = "${NAME}2"

    const val BACKUP_FORMAT = "$NAME-backup"

    private val CODE = Regex("""(?<![\w$])$NAME(?=[-.A-Z])|(?<=/_)$NAME(?=/)|(?<=\.)$NAME(?![\w$])""")
    private val WORD = Regex("""\b$TITLE(?=s?\b)""")

    /**
     * Moves an install under the former name into the app's folders, renamed in its dashboard and drafts. The login stays
     * behind, as its key went with the name, and so does what it cached of the home.
     */
    fun moveIn(files: File, noBackup: File, cache: File) {
        val oldShared = File(files, FOLDER)
        val oldLocal = File(noBackup, FOLDER)
        if (!oldShared.exists() && !oldLocal.exists()) return
        for (name in listOf(TokenStore.FILE, "states.json", "catalog.json")) File(oldLocal, name).delete()
        val library = JsonFile(File(oldShared, "library.json"), Library.serializer())
        library.read()?.let { library.tryWrite(it.copy(blocks = it.blocks.map(::rename))) }
        val drafts = JsonFile(File(oldLocal, "drafts.json"), MapSerializer(String.serializer(), String.serializer()))
        drafts.read()?.let { read -> drafts.tryWrite(read.mapValues { (_, text) -> rename(text) }) }
        // Homes under the former name were taken without the user's word, wherever an address answered like the server.
        val server = JsonFile(File(oldLocal, ServerStore.FILE), Server.serializer())
        server.read()?.let { server.tryWrite(it.copy(homeNetworks = emptyList())) }
        move(oldShared, File(files, LegacyData.OWN))
        move(oldLocal, File(noBackup, LegacyData.OWN))
        for (name in listOf("$FOLDER-http", "$FOLDER-share")) File(cache, name).deleteRecursively()
    }

    fun rename(text: String): String {
        if (!text.contains(NAME, ignoreCase = true)) return text
        return text.replace(CODE, "malu").replace(WORD, "Malu")
    }

    fun rename(block: Block): Block {
        val content = rename(block.content)
        val name = rename(block.name)
        return if (content == block.content && name == block.name) block else block.copy(name = name, content = content)
    }

    private fun move(from: File, to: File) {
        if (!from.exists()) return
        if (!to.exists() && from.renameTo(to)) return
        to.mkdirs()
        from.listFiles()?.forEach { child ->
            val target = File(to, child.name)
            if (!target.exists() && !child.renameTo(target)) child.copyRecursively(target)
        }
        from.deleteRecursively()
    }
}
