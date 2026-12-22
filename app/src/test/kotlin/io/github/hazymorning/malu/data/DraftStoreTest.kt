package io.github.hazymorning.malu.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DraftStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "drafts.json") }

    private fun onDisk() = JsonFile(file, MapSerializer(String.serializer(), String.serializer())).read()

    private fun TestScope.store() = DraftStore(file, this).apply { load() }

    @Test
    fun aDraftReachesTheNextReaderAtOnceAndTheDiskAMomentLater() = runTest {
        val drafts = store()
        drafts.put("a", "typed")
        drafts.put("b", "more")
        assertEquals("typed", drafts.get("a"))
        assertFalse(file.exists())
        advanceUntilIdle()
        assertEquals(mapOf("a" to "typed", "b" to "more"), onDisk())
        drafts.remove("a")
        assertNull(drafts.get("a"))
        advanceUntilIdle()
        assertEquals(mapOf("b" to "more"), onDisk())
    }

    @Test
    fun aDraftIsThereAtTheNextStart() = runTest {
        store().apply { put("a", "kept") }.flush()
        assertEquals("kept", store().get("a"))
    }

    @Test
    fun typingWritesTheDiskOnlyEveryOtherSecond() = runTest {
        val drafts = store()
        val written = (1..100).map {
            delay(100)
            drafts.put("a", "typed $it")
            onDisk()
        }.distinct()
        assertEquals("the disk in ten seconds: $written", 5, written.size)
    }

    @Test
    fun leavingTheAppWithoutADraftWritesNothing() = runTest {
        val drafts = store()
        drafts.flush()
        assertFalse(file.exists())
        drafts.put("a", "typed")
        drafts.flush()
        drafts.remove("a")
        drafts.flush()
        assertFalse(file.exists())
    }
}
