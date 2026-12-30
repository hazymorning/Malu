package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatesMessageTest {
    private val on = EntityState("light.kitchen", "on")
    private val warm = EntityState("sensor.temperature", "21.5")
    private val sent = EntitySnapshot(entities = mapOf("light.kitchen" to on, "sensor.temperature" to warm))

    @Test
    fun onlyWhatChangedIsSent() {
        val snapshot = EntitySnapshot(entities = mapOf("light.kitchen" to on.copy(state = "off")), missing = setOf("switch.fan"))
        val message = HaJson.parseToJsonElement(statesMessage(snapshot, sent)!!).jsonObject
        assertEquals("states", message.getValue("t").jsonPrimitive.content)
        assertEquals(setOf("light.kitchen"), message.getValue("changed").jsonObject.keys)
        assertEquals("off", message.getValue("changed").jsonObject.getValue("light.kitchen").jsonObject.getValue("state").jsonPrimitive.content)
        assertEquals(listOf("sensor.temperature"), message.getValue("removed").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("switch.fan"), message.getValue("missing").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun whatStaysTheSameIsLeftOut() {
        val known = sent.copy(missing = setOf("switch.fan"))
        assertNull(statesMessage(known.copy(entities = known.entities.toMap()), known))
        val snapshot = known.copy(entities = known.entities + ("light.kitchen" to on.copy(state = "off")))
        assertEquals(setOf("t", "changed"), HaJson.parseToJsonElement(statesMessage(snapshot, known)!!).jsonObject.keys)
        assertEquals("""{"t":"states","live":true}""", statesMessage(known.copy(live = true), known))
    }
}
