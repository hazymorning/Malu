package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.FormerName
import io.github.hazymorning.malu.content.MaluStyle.Part
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.CappedStream
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.data.SettingsStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class TransferTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val texts = Cards.Texts { "name $it" }

    private fun module(id: String, content: String = "<p>Hello</p>") = Block(id = id, kind = BlockKind.MODULE, name = "Card", content = content)

    private fun parse(name: String, mime: String, text: String) = Transfer.parse(name, mime, text.byteInputStream(), texts)

    private fun backup(library: Library, fonts: Map<FontFile, File> = emptyMap()): String =
        ByteArrayOutputStream().also { Transfer.backup(it, library, fonts) }.toString(Charsets.UTF_8)

    private fun imported(blocks: List<Block>): List<Block>? =
        (parse("backup.json", Transfer.BACKUP_MIME, backup(Library(blocks))) as? Imported.Everything)?.blocks

    @Test
    fun anIdWithAQuoteAndMarkupIsReplacedOnImport() {
        val hostile = "x\"><img src=x onerror=alert(1)>"
        val blocks = imported(listOf(module(hostile), module("kept_1-a"), module("kept_1-a"), module("a".repeat(65))))!!
        assertTrue(blocks.all { Regex("[A-Za-z0-9_-]{1,64}").matches(it.id) })
        assertEquals("kept_1-a", blocks[1].id)
        assertEquals(4, blocks.map { it.id }.toSet().size)
    }

    @Test
    fun codeBeyondTheLimitsIsNotImported() {
        val most = "a".repeat(Transfer.MAX_BLOCK_TEXT)
        assertTrue(parse("look.css", "text/css", most) is Imported.Single)
        assertEquals(Imported.TooLarge, parse("look.css", "text/css", most + "a"))
        assertEquals(Imported.TooLarge, parsed(listOf(module("a", most + "a"))))
        assertEquals(Imported.TooLarge, parsed(List(Transfer.MAX_BLOCKS + 1) { module("m$it") }))
        assertEquals(Imported.TooLarge, parsed(listOf(module("a").copy(name = "n".repeat(Transfer.MAX_NAME + 1)))))
        val full = Transfer.MAX_BACKUP_TEXT / Transfer.MAX_BLOCK_TEXT
        assertEquals(Imported.TooLarge, parsed(List(full) { module("m$it", most) }))
    }

    @Test
    fun codeUpToTheLimitsIsImported() {
        assertEquals(Transfer.MAX_BLOCKS, imported(List(Transfer.MAX_BLOCKS) { module("m$it") })?.size)
        val full = Transfer.MAX_BACKUP_TEXT / Transfer.MAX_BLOCK_TEXT
        val most = "a".repeat(Transfer.MAX_BLOCK_TEXT - "Card".length)
        assertEquals(full, imported(List(full) { module("m$it", most) })?.size)
        assertNull(parse("notes.txt", "text/plain", "Hello"))
        assertNull("a backup without blocks brings nothing", parsed(emptyList()))
    }

    /** Spaces without end after [head]: a file that is never read whole. */
    private fun endless(head: String) = object : InputStream() {
        private val start = head.encodeToByteArray()
        private var at = 0

        override fun read(): Int = if (at < start.size) start[at++].toInt() else ' '.code
    }

    @Test(timeout = 60_000)
    fun aFileBeyondTheLimitsIsNotReadToItsEnd() {
        assertEquals(Imported.TooLarge, Transfer.parse("look.css", "text/css", endless("a"), texts))
        assertEquals(Imported.TooLarge, Transfer.parse("backup.json", Transfer.BACKUP_MIME, endless("""{"format":"malu-backup","blocks":["""), texts))
    }

    private fun readAll(text: String, depth: Int = 8, values: Int = 100, string: Long = 100) =
        JsonLimits(text.byteInputStream(), depth, values, string).readBytes().decodeToString()

    @Test
    fun jsonIsPassedOnOnlyWithinItsLimits() {
        val within = """{"a":[1,{"b":"x\"y"}],"c":"four"}"""
        assertEquals(within, readAll(within, depth = 3, values = 10, string = 4))
        assertThrows(IOException::class.java) { readAll(within, depth = 2) }
        assertThrows(CappedStream.TooLong::class.java) { readAll(within, values = 9) }
        assertThrows(CappedStream.TooLong::class.java) { readAll("""{"a":"fives"}""", string = 4) }
        assertEquals("brackets and commas in a string count for nothing", "[\"[{,\"]", readAll("[\"[{,\"]", depth = 1, values = 2))
    }

    @Test
    fun aBackupNestedDeeperThanAnyIsNotTakenIn() {
        val deep = """{"format":"malu-backup","blocks":[{"kind":"module","name":"Card","content":""}],"later":""" + "[".repeat(8)
        assertThrows(IOException::class.java) { parse("backup.json", Transfer.BACKUP_MIME, deep + "]".repeat(8) + "}") }
    }

    @Test
    fun aBackupComesInWithTheCurrentReleaseOfThePartsItLeftUnchanged() {
        val earlier = Block(id = "p", kind = BlockKind.STYLE, name = "Parts", content = ".tile {}", part = Part.PARTS.key, base = MaluStyle.sha256(".tile {}"))
        val blocks = imported(listOf(earlier))!!
        assertEquals(listOf(Part.PARTS.content), blocks.map { it.content })
        assertEquals("p", blocks.single().id)
    }

    @Test
    fun whatWasSharedIsForgottenAndTheRestOfTheCacheStays() {
        val cache = folder.newFolder("cache")
        val shared = File(cache, "malu-share").apply { mkdirs() }
        File(shared, "malu-backup.json").writeText(backup(Library(listOf(module("a")))))
        val fetched = File(cache, "malu-http").apply { mkdirs() }
        File(fetched, "journal").writeText("libcore.io.DiskLruCache")
        Transfer.forgetShared(cache)
        assertFalse(shared.exists())
        assertTrue(File(fetched, "journal").exists())
        Transfer.forgetShared(cache)
        assertFalse(shared.exists())
    }

    private fun parsed(blocks: List<Block>) = parse("backup.json", Transfer.BACKUP_MIME, backup(Library(blocks)))

    @Test
    fun aBackupCarriesItsFontsAndComesBackAsItWas() {
        val file = folder.newFile("font.woff2").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val font = FontFile(id = "f1", family = "Cabin", weight = 500, italic = true, format = "woff2", hash = "h")
        val read = parse("backup.json", Transfer.BACKUP_MIME, backup(Library(listOf(module("a"))), mapOf(font to file)))
        val everything = read as Imported.Everything
        assertEquals(listOf(module("a")), everything.blocks)
        val (packed, bytes) = Transfer.unpack(everything.fonts).single()
        assertEquals(listOf("Cabin", "woff2"), listOf(packed.family, packed.format))
        assertEquals(500, packed.weight)
        assertTrue(packed.italic)
        assertEquals(listOf<Byte>(1, 2, 3), bytes.toList())
    }

    @Test
    fun aBackupBringsTheChosenFontAndTheFavoritesAndAnEarlierOneLeavesThem() = runTest {
        val library = LibraryStore(File(folder.root, "library.json"), backgroundScope).apply { load() }
        val settings = SettingsStore(File(folder.root, "settings.json"), backgroundScope).apply { load() }
        library.setFavorites(listOf("light.desk"))
        settings.update { it.copy(dashboardFont = "Mine") }
        val text = backup(Library(listOf(module("a")), listOf("fan.attic", "light.desk")))
        fun bring(text: String) = (parse("backup.json", Transfer.BACKUP_MIME, text) as Imported.Everything).replace(library, settings)

        bring(text.replace(""","font":"","favorites":["fan.attic","light.desk"]""", ""))
        assertEquals(Library(listOf(module("a")), listOf("light.desk")), library.library.value)
        assertEquals("Mine", settings.settings.value.dashboardFont)

        bring(text)
        assertEquals(listOf("fan.attic", "light.desk"), library.library.value.favorites)
        assertNull("the page's own font", settings.settings.value.dashboardFont)
        bring(ByteArrayOutputStream().also { Transfer.backup(it, library.library.value, font = "Cabin") }.toString(Charsets.UTF_8))
        assertEquals("Cabin", settings.settings.value.dashboardFont)
    }

    @Test
    fun aBackupOfAnEarlierReleaseComesInAndOneOfALaterReleaseDoesNot() {
        val text = backup(Library(listOf(module("a"))))
        fun of(format: String) = parse("backup.json", Transfer.BACKUP_MIME, text.replace(Transfer.FORMAT, format))
        assertEquals(listOf(module("a")), (of(Transfer.EARLIER_FORMAT) as Imported.Everything).blocks)
        assertNull(of("malu-backup-3"))
    }

    @Test
    fun aSingleFileKeepsItsTextAndOnlyAFormerBackupGetsTheNewNames() {
        val text = "a { color: var(--${FormerName.NAME}-ink) }"
        assertEquals(text, (parse("look.css", "text/css", text) as Imported.Single).block.content)
        assertEquals(text, imported(listOf(module("a", text)))?.single()?.content)
        val former = backup(Library(listOf(module("a", text)))).replace(Transfer.FORMAT, FormerName.BACKUP_FORMAT)
        val renamed = parse("backup.json", Transfer.BACKUP_MIME, former) as Imported.Everything
        assertEquals("a { color: var(--malu-ink) }", renamed.blocks.single().content)
    }
}
