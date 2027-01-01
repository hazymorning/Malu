package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.HaJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.concurrent.thread

class LibraryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aFileIsWrittenWholeAndReadBack() {
        val file = File(folder.root, "deep/inside/numbers.json")
        val json = JsonFile(file, Int.serializer())
        assertNull(json.read())
        assertFalse(json.exists())
        assertTrue(json.tryWrite(42))
        assertEquals(42, json.read())
        assertEquals(listOf("numbers.json"), file.parentFile?.list()?.toList())
        json.delete()
        assertFalse(file.exists())
    }

    @Test
    fun aReadBesideTheWritesLosesNoneOfThem() {
        val file = File(folder.root, "numbers.json")
        val json = JsonFile(file, Int.serializer())
        val reader = thread { while (!Thread.interrupted()) json.read() }
        val lost = (1..60).filterNot { json.tryWrite(it) && file.readText() == "$it" }
        reader.interrupt()
        reader.join()
        assertEquals(emptyList<Int>(), lost)
    }

    @Test
    fun aFileThatCannotBeReadReadsAsNothing() {
        val file = folder.newFile("numbers.json").apply { writeText("{ not json") }
        val json = JsonFile(file, Int.serializer())
        assertNull(json.read())
        assertTrue(json.exists())
    }

    @Test
    fun theLibraryComesBackAsItWasSaved() = runTest {
        val file = File(folder.root, "library.json")
        val library = LibraryStore(file, this).apply { load() }
        val card = library.add(BlockKind.MODULE, "Lights", "<p></p>")
        library.add(BlockKind.STYLE, "Look", "p { color: red }")
        library.setEnabled(card.id, false)
        library.flush()
        val again = LibraryStore(file, this).apply { load() }
        assertEquals(library.library.value, again.library.value)
        assertFalse(again.loadFailed.value)
        assertFalse(again.library.value[card.id]!!.enabled)
    }

    @Test
    fun anUndoTakesBackItsOwnChangeAndLeavesWhatCameSince() = runTest {
        val library = LibraryStore(File(folder.root, "library.json"), this).apply { load() }
        val (basics, whole, parts, mine) = listOf("Basics", "Whole", "Parts", "Mine").map { library.add(BlockKind.STYLE, it, "former") }
        val undo = library.change { now ->
            val renewed = now.blocks.map { if (it.id == mine.id) it else it.copy(content = "renewed", part = "renewed", base = "renewed") }
            // The change takes the place of a block with one of its own, as the parts of the Malu style do.
            now.copy(blocks = renewed.map { if (it.id == whole.id) Block(id = "views", kind = BlockKind.STYLE, name = "Views", content = "new") else it })
        }
        val renewedParts = library.library.value.blocks.single { it.id == parts.id }
        library.rename(basics.id, "Colors")
        library.setContent(parts.id, "renewed, then mine")
        library.setContent(mine.id, "mine")
        library.setFavorites(listOf("light.desk"))
        undo()
        assertEquals(
            listOf(basics.copy(name = "Colors"), whole, renewedParts.copy(content = "renewed, then mine"), mine.copy(content = "mine")),
            library.library.value.blocks,
        )
        assertEquals(listOf("light.desk"), library.library.value.favorites)
    }

    @Test
    fun anUndoneChangeGivesBackNamesAndWhatItSwitchedOff() {
        val card = Block(id = "a", kind = BlockKind.MODULE, name = "Lights", content = "<p></p>")
        val before = Library(listOf(card, card.copy(id = "b", name = "Heating")))
        val after = Library(listOf(card.copy(name = "Lamps", enabled = false), before.blocks[1].copy(enabled = false), card.copy(id = "new", content = "<b></b>")))
        assertEquals(before, after.undone(before, after))
        val since = after.copy(blocks = after.blocks.map { if (it.id == "b") it.copy(name = "Warmth", enabled = true) else it })
        assertEquals(listOf("Lights" to true, "Warmth" to true), since.undone(before, after).blocks.map { it.name to it.enabled })
    }

    @Test
    fun whatChangedBeforeTheLibraryWasReadIsKeptOnTopOfIt() = runTest {
        val file = File(folder.root, "library.json")
        val stored = Library(listOf(Block(id = "a", kind = BlockKind.MODULE, name = "Lights", content = "<p></p>")))
        file.writeText(HaJson.encodeToString(Library.serializer(), stored))
        val library = LibraryStore(file, this)
        library.update { it.copy(blocks = it.blocks.map { block -> block.copy(name = block.name.uppercase()) }) }
        library.load()
        assertEquals(listOf("LIGHTS"), library.library.value.blocks.map { it.name })
        library.flush()
        assertEquals(library.library.value, HaJson.decodeFromString(Library.serializer(), file.readText()))
    }

    @Test
    fun anUnreadableLibraryStartsEmptySaysSoAndIsKept() = runTest {
        val file = folder.newFile("library.json").apply { writeText("{ broken") }
        val library = LibraryStore(file, this).apply { load() }
        assertTrue(library.loadFailed.value)
        assertTrue(library.library.value.blocks.isEmpty())
        assertTrue(library.flush())
        assertEquals("the file stays until something new is saved", "{ broken", file.readText())
        library.add(BlockKind.MODULE, "Lights", "<p></p>")
        library.flush()
        assertEquals(listOf("Lights"), HaJson.decodeFromString(Library.serializer(), file.readText()).blocks.map { it.name })
        LibraryStore(file, this).load()
        assertEquals("{ broken", File(folder.root, "library.unreadable.json").readText())
    }
}
