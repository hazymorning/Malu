package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.EntityStore
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class StateCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "states.json") }
    private val lamp = EntityState("light.desk", "on")

    @Test
    fun theLastStatesAreThereAtTheNextStart() {
        val before = EntityStore()
        val cache = StateCache(file, before).apply { load() }
        before.seed(mapOf(lamp.entityId to lamp), setOf("sensor.gone"))
        cache.flush()

        val after = EntityStore()
        val next = StateCache(file, after)
        next.flush()
        next.load()
        assertEquals("a flush before the load leaves them", before.snapshot.value, after.snapshot.value)
    }

    @Test
    fun statesStillBeingWrittenAtTheSignOutAreGoneAfterIt() {
        val writing = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val slow = JsonObject(object : AbstractMap<String, JsonElement>() {
            override val entries: Set<Map.Entry<String, JsonElement>>
                get() = emptySet<Map.Entry<String, JsonElement>>().also {
                    writing.countDown()
                    goOn.await()
                }
        })
        val entities = EntityStore()
        val cache = StateCache(file, entities).apply { load() }
        entities.seed(mapOf(lamp.entityId to lamp.copy(attributes = slow)), emptySet())
        val leaving = thread { cache.flush() }
        writing.await()
        val signingOut = thread {
            entities.clear()
            cache.clear()
        }
        signingOut.join(200)
        goOn.countDown()
        leaving.join()
        signingOut.join()
        assertFalse(file.exists())
    }
}
