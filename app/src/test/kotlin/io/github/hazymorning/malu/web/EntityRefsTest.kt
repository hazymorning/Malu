package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.CatalogAction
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
        assertEquals("without knowing the home, only what is bound", setOf("light.desk", "sensor.hall", "cover.roof"), EntityRefs.inModule(card, null))
    }

    @Test
    fun theShortFormBindsInItsOwnAttributes() {
        val short = """
            <card title="Desk" when="person.anna=home">
              <tile entity="light.desk" info="sensor.power switch.plug" alert="sensor.smoke!=off binary_sensor.leak">Desk</tile>
              <box on="climate.hall.hvac_action=heating" class="on" title="no.entity">{{ sensor.hall | round(1) }}</box>
            </card>
        """
        val bound = setOf("person.anna", "light.desk", "sensor.power", "switch.plug", "sensor.smoke", "binary_sensor.leak", "climate.hall", "sensor.hall")
        assertEquals(bound, EntityRefs.inModule(short, null))
    }

    @Test
    fun whatTheHomeDoesNotHaveIsNamedOnlyWhereACardStandsOnIt() {
        val home = Catalog(entities = listOf(EntityState("light.desk", "on")), actions = listOf(CatalogAction("light.turn_on")))
        val code = """
            <card><tile entity="light.desk"></tile><tile entity="light.dekc" tap="light.turn_onn" when="on"></tile>
            <button entity="light.desk" tap="none">x</button><p>{{ now | time }} {{ states.light.desk.state }}
            {{ states('sensor.milk') }} see example.com and card.style</p></card>
            <script>ha.call("light.turn_on"); ha.call("tea.brew"); ha.state("sensor.tea"); console.log("event.target")</script>
        """
        assertEquals(setOf("light.dekc", "sensor.milk", "sensor.tea"), EntityRefs.unknownEntities(code, home))
        assertEquals(setOf("light.turn_onn", "tea.brew"), EntityRefs.unknownActions(code, home))
        assertEquals("a list that has not come yet says nothing", emptySet<String>(), EntityRefs.unknownEntities(code, Catalog()))
    }
}
