package io.github.hazymorning.malu.content

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import io.github.hazymorning.malu.FormerName
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.CappedStream
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.FontStore
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.data.withSafeIds
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

@Serializable
data class BackupFont(val family: String, val weight: Int = 400, val italic: Boolean = false, val format: String, val data: String)

@Serializable
data class Backup(
    val format: String = Transfer.FORMAT,
    val blocks: List<Block>,
    val fonts: List<BackupFont> = emptyList(),
    /** The family the dashboard is set in, empty for the page's own. */
    val font: String? = null,
    val favorites: List<String>? = null,
)

sealed interface Imported {
    /** A backup; one made before 0.2.3 names neither [font] nor [favorites]. */
    data class Everything(
        val blocks: List<Block>,
        val fonts: List<BackupFont> = emptyList(),
        val font: String? = null,
        val favorites: List<String>? = null,
    ) : Imported {
        /** Takes the place of the dashboard, of which what the backup does not name stays. */
        fun replace(library: LibraryStore, settings: SettingsStore) {
            library.update { Library(blocks, favorites ?: it.favorites) }
            if (font != null) settings.update { it.copy(dashboardFont = font.ifEmpty { null }) }
        }
    }

    data class Single(val block: Block) : Imported

    data object TooLarge : Imported
}

/** Import and export of single stylesheets, modules and scripts, and of whole-library backups. */
object Transfer {
    /** Earlier releases take no backup of this one, as they lack the parts of the Malu style and what those ask of the app. */
    const val FORMAT = "malu-backup-2"

    /** What the releases before 0.2.3 write. */
    internal const val EARLIER_FORMAT = "malu-backup"
    const val BACKUP_MIME = "application/json"
    private const val MAX_SIZE = 64L * 1024 * 1024

    internal const val MAX_BLOCK_TEXT = 2 * 1024 * 1024
    internal const val MAX_BLOCKS = 2_000
    internal const val MAX_BACKUP_TEXT = 16 * 1024 * 1024
    internal const val MAX_NAME = 200

    // Base64 takes four characters for every three bytes.
    private const val MAX_FONT_DATA = (FontStore.MAX_SIZE + 2) / 3 * 4

    // A backup nests three deep, and each of its blocks takes about twenty values.
    private const val MAX_DEPTH = 8
    private const val MAX_VALUES = 100_000

    /** Writes a backup of [library] and [fonts], of which [font] is chosen, to [out], reading each file only as it is written. */
    @OptIn(ExperimentalSerializationApi::class)
    fun backup(out: OutputStream, library: Library, fonts: Map<FontFile, File> = emptyMap(), font: String? = null) {
        val files = fonts.entries.toList()
        val packed = object : AbstractList<BackupFont>() {
            override val size get() = files.size

            override fun get(index: Int): BackupFont {
                val (font, file) = files[index]
                val data = Base64.getEncoder().encodeToString(file.readBytes())
                return BackupFont(font.family, font.weight, font.italic, font.format, data)
            }
        }
        HaJson.encodeToStream(Backup.serializer(), Backup(blocks = library.blocks, fonts = packed, font = font.orEmpty(), favorites = library.favorites), out)
    }

    /** The fonts of a backup, each decoded only as it is taken; one larger than the app keeps is left out. */
    fun unpack(fonts: List<BackupFont>): Sequence<Pair<BackupFont, ByteArray>> =
        fonts.asSequence().filter { it.data.length <= MAX_FONT_DATA }.mapNotNull { font ->
            try {
                font to Base64.getDecoder().decode(font.data)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

    fun backupName(): String = "malu-backup-${LocalDate.now()}.json"

    fun fileName(block: Block): String {
        val base = block.name.replace(Regex("""[\\/:*?"<>|\s]+"""), "-").trim('-').take(60)
        return "${base.ifEmpty { block.kind.name.lowercase() }}.${block.kind.extension}"
    }

    /** The file at [uri] as a block or a backup; null when it is neither or cannot be read. */
    suspend fun read(context: Context, uri: Uri): Imported? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        try {
            resolver.openInputStream(uri)?.use { parse(resolver.displayName(uri), resolver.getType(uri), it, Cards.Texts(context)) }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            // A backup that waits across a restart of the app can have lost the permission to read it.
            null
        }
    }

    internal fun parse(name: String?, mime: String?, input: InputStream, texts: Cards.Texts): Imported? {
        val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val kind = when {
            extension == "css" || mime == "text/css" -> BlockKind.STYLE
            extension in setOf("html", "htm") || mime == "text/html" -> BlockKind.MODULE
            extension in setOf("js", "mjs") || mime == "text/javascript" || mime == "application/javascript" -> BlockKind.SCRIPT
            else -> return readBackup(input, texts)
        }
        // UTF-8 takes at most three bytes for each character of the text.
        val text = try {
            CappedStream(input, MAX_BLOCK_TEXT * 3L).readBytes().decodeToString()
        } catch (e: CappedStream.TooLong) {
            return Imported.TooLarge
        }
        if (text.length > MAX_BLOCK_TEXT) return Imported.TooLarge
        val blockName = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: kind.name.lowercase()
        return Imported.Single(Block(kind = kind, name = blockName, content = text))
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun readBackup(input: InputStream, texts: Cards.Texts): Imported? {
        val backup = try {
            val limited = JsonLimits(CappedStream(input, MAX_SIZE), MAX_DEPTH, MAX_VALUES, MAX_FONT_DATA.toLong())
            HaJson.decodeFromStream(Backup.serializer(), limited)
        } catch (e: CappedStream.TooLong) {
            return Imported.TooLarge
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (backup.format !in setOf(FORMAT, EARLIER_FORMAT, FormerName.BACKUP_FORMAT)) return null
        val blocks = backup.blocks.ifEmpty { return null }
        if (blocks.size > MAX_BLOCKS || blocks.any { it.content.length > MAX_BLOCK_TEXT || it.name.length > MAX_NAME }) {
            return Imported.TooLarge
        }
        if (blocks.sumOf { it.content.length.toLong() + it.name.length } > MAX_BACKUP_TEXT) return Imported.TooLarge
        // A backup in the former format uses the app's former names for its styles, events and paths.
        val named = blocks.withSafeIds().map { if (backup.format == FormerName.BACKUP_FORMAT) FormerName.rename(it) else it }
        return Imported.Everything(MaluStyle.renewed(Library(named), texts).blocks, backup.fonts, backup.font, backup.favorites)
    }

    fun fresh(blocks: List<Block>): List<Block> = blocks.map { it.copy(id = UUID.randomUUID().toString()) }

    suspend fun write(context: Context, uri: Uri, content: (OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use(content) ?: throw IOException("unwritable")
    }

    fun forgetShared(cacheDir: File) {
        shareFolder(cacheDir).deleteRecursively()
    }

    private fun shareFolder(cacheDir: File) = File(cacheDir, "${LegacyData.OWN}-share")

    suspend fun shareIntent(context: Context, fileName: String, mime: String, content: (OutputStream) -> Unit): Intent =
        withContext(Dispatchers.IO) {
            val folder = shareFolder(context.cacheDir).apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            val file = File(folder, fileName)
            file.outputStream().use(content)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType(mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Intent.createChooser(send, fileName)
        }
}

/**
 * Passes JSON text on while it nests at most [depth] deep, holds at most [values] values and no string longer than
 * [string] bytes, so that a decoder builds no more from it than the largest file allowed needs.
 */
internal class JsonLimits(input: InputStream, private val depth: Int, private val values: Int, private val string: Long) :
    FilterInputStream(input) {
    private var level = 0
    private var count = 0
    private var inString = false
    private var escaped = false
    private var stringBytes = 0L

    override fun read(): Int = super.read().also { if (it >= 0) check(it) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { read -> for (i in offset until offset + read) check(buffer[i].toInt()) }

    private fun check(byte: Int) {
        if (inString) {
            when {
                escaped -> escaped = false
                byte == '\\'.code -> escaped = true
                byte == '"'.code -> inString = false
            }
            if (inString && ++stringBytes > string) throw CappedStream.TooLong()
            return
        }
        when (byte) {
            '"'.code -> {
                inString = true
                stringBytes = 0
                counted()
            }
            '{'.code, '['.code -> {
                if (++level > depth) throw IOException("Nested deeper than $depth")
                counted()
            }
            '}'.code, ']'.code -> level--
            ','.code -> counted()
        }
    }

    private fun counted() {
        if (++count > values) throw CappedStream.TooLong()
    }
}

/** The file's name as the app that holds it gives it. */
internal fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
