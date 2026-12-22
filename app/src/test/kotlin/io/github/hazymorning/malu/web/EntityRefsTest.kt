package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityState
import org.junit.Assert.assertEquals
import org.junit.Test

class EntityRefsTest {
    private val card = """
        <button data-entity="light.desk" data-action="light.turn_on" data-params='{"entity_id": "light.shelf"}'>{{ sensor.hall }}</button>
        <script>ha.on("cover.roof", (event) => event.target)</script>
    """

    @Test
    fun aCardUsesWhatItBindsAndWhatItMentionsOfTheHome() {
        val home = Catalog(entities = listOf("light.desk", "light.shelf", "cover.roof").map { EntityState(it, "on") })
        assertEquals(setOf("light.desk", "sensor.hall", "light.shelf", "cover.roof"), EntityRefs.inModule(card, home))
        assertEquals("without knowing the home, only what is bound", setOf("light.desk", "sensor.hall"), EntityRefs.inModule(card, null))
    }
}
