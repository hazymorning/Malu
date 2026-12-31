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

    @Test
    fun aWishWaitsForItsAnswerEvenThroughARestart() = runTest {
        val file = File(folder.root, "wish.json")
        for (about in listOf(Wish.About.Card("a"), Wish.About.NewCard("b"), Wish.About.NewCard(), Wish.About.Dashboard(), Wish.About.Dashboard("c"))) {
            val wish = Wish("Show the tea", about, view = "kitchen", asked = 5, answer = "<card></card>", editing = true)
            WishStore(file, this).make(wish)
            advanceUntilIdle()
            assertEquals(wish, WishStore(file, this).apply { load() }.wish.value)
        }
        WishStore(file, this).apply { load() }.drop()
        advanceUntilIdle()
        assertFalse(file.exists())
    }
}
