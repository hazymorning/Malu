package io.github.hazymorning.malu.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class StoredTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aChangeIsThereAtOnceAndAtTheNextStart() = runTest {
        val file = File(folder.root, ServerStore.FILE)
        val servers = ServerStore(file, this).apply { load() }
        assertNull(servers.server.value)
        servers.update { Server(url = "https://ha.example.org/") }
        servers.update { it?.copy(name = "Home") }
        assertEquals("Home", servers.server.value?.name)
        advanceUntilIdle()
        assertEquals(servers.server.value, ServerStore(file, this).apply { load() }.server.value)
        servers.update { null }
        advanceUntilIdle()
        assertFalse(file.exists())
    }
}
