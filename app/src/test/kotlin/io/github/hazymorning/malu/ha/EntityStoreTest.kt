package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EntityStoreTest {
    private fun event(text: String): JsonObject = HaJson.parseToJsonElement(text).jsonObject

    private fun EntityStore.subscribed(vararg ids: String, added: String, first: Boolean = true) =
        announce(ids.toSet(), event("""{"a":{$added}}"""), if (first) ids.toSet() else null)

    @Test
    fun theFirstEventOfASubscriptionTellsWhichOfItsIdsHomeAssistantLacks() {
        val store = EntityStore().apply { settle() }
        store.subscribed("light.a", "light.b", added = """"light.a":{"s":"on","a":{"brightness":120},"lc":1700000000}""")
        val snapshot = store.snapshot.value
        assertTrue(snapshot.live)
        assertEquals("on", snapshot.entities.getValue("light.a").state)
        assertEquals(JsonPrimitive(120), snapshot.entities.getValue("light.a").attributes["brightness"])
        assertEquals("2023-11-14T22:13:20Z", snapshot.entities.getValue("light.a").lastChanged)
        assertEquals(setOf("light.b"), snapshot.missing)
    }

    @Test
    fun aFurtherSubscriptionAddsItsEntitiesToThoseFollowedBefore() {
        val store = EntityStore().apply { settle() }
        store.subscribed("light.a", added = """"light.a":{"s":"on"}""")
        store.subscribed("light.b", "light.c", added = """"light.b":{"s":"off"}""", first = false)
        assertEquals(setOf("light.a", "light.b"), store.snapshot.value.entities.keys)
        assertEquals(setOf("light.c"), store.snapshot.value.missing)
    }

    @Test
    fun aNewSessionLetsGoOfWhatItNoLongerFollows() {
        val store = EntityStore()
        val old = CompactStates.added("light.old", event("""{"s":"on"}"""))
        store.seed(mapOf("light.old" to old), setOf("sensor.gone"))
        assertFalse(store.snapshot.value.live)
        store.subscribed("light.a", added = """"light.a":{"s":"on"}""")
        assertEquals(setOf("light.a"), store.snapshot.value.entities.keys)
        assertEquals(emptySet<String>(), store.snapshot.value.missing)
    }

    @Test
    fun whatHomeAssistantLacksIsMissingOnlyOnceItRunsInEachSession() {
        val store = EntityStore().apply { settle() }
        store.offline()
        store.seed(mapOf("light.a" to CompactStates.added("light.a", event("""{"s":"on"}"""))), emptySet())
        store.subscribed("light.a", "light.b", added = "")
        assertEquals(setOf("light.a"), store.snapshot.value.entities.keys)
        assertEquals(emptySet<String>(), store.snapshot.value.missing)
        store.settle()
        assertEquals(emptySet<String>(), store.snapshot.value.entities.keys)
        assertEquals(setOf("light.a", "light.b"), store.snapshot.value.missing)
    }

    @Test
    fun theChangesOfOneFrameApplyInTheirOrder() {
        val store = EntityStore()
        store.subscribed(
            "light.a", "sensor.t",
            added = """"light.a":{"s":"off","a":{"brightness":10,"effect":"rainbow"},"lc":1700000000},"sensor.t":{"s":"20"}""",
        )
        store.apply(
            listOf(
                event("""{"c":{"light.a":{"+":{"s":"on","lc":1700000100,"a":{"brightness":200}},"-":{"a":["effect"]}}}}"""),
                event("""{"r":["sensor.t"]}"""),
                event("""{"c":{"light.a":{"+":{"lu":1700000200}}}}"""),
            ),
        )
        val light = store.snapshot.value.entities.getValue("light.a")
        assertEquals("on", light.state)
        assertEquals(JsonPrimitive(200), light.attributes["brightness"])
        assertNull(light.attributes["effect"])
        assertEquals("2023-11-14T22:15:00Z", light.lastChanged)
        assertEquals("2023-11-14T22:16:40Z", light.lastUpdated)
        assertEquals(setOf("sensor.t"), store.snapshot.value.missing)
    }

    @Test
    fun aMalformedEventChangesNothing() {
        val store = EntityStore()
        store.subscribed("light.a", added = """"light.a":{"s":"on"}""")
        val before = store.snapshot.value
        store.apply(listOf(event("""{"c":{"light.a":"on"},"a":{"light.b":3},"r":[{"id":"light.a"}]}""")))
        assertEquals(before, store.snapshot.value)
        store.apply(emptyList())
        assertSame(before, store.snapshot.value)
    }

    @Test
    fun offlineTheLastValuesStayAndAClearForgetsThem() {
        val store = EntityStore()
        store.subscribed("light.a", added = """"light.a":{"s":"on"}""")
        store.offline()
        assertFalse(store.snapshot.value.live)
        assertEquals("on", store.snapshot.value.entities.getValue("light.a").state)
        store.clear()
        assertEquals(EntitySnapshot(), store.snapshot.value)
    }
}
