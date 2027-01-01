package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityIdPattern

object EntityRefs {
    private val places = listOf(
        Regex("""\{\{\s*(?:states\.|(?:states|state_attr)\(\s*["'])?([a-z0-9_]+\.[a-z0-9_]+)"""),
        Regex("""(?<![\w-])(?:data-)?entity\s*=\s*["']?\s*([a-z0-9_]+\.[a-z0-9_]+)"""),
        Regex("""\bha\.(?:state|attr|entity|on|history)\(\s*\[?\s*["']([a-z0-9_]+\.[a-z0-9_]+)["']"""),
    )

    /** What shows, lights up or warns may ask for several, and the details may show more than one. */
    private val lists = Regex("""(?<![\w-])(?:when|on|alert|(?:data-)?info)\s*=\s*"([^"]*)"""")
    private val listed = Regex("""(?<![\w.])[a-z_][a-z0-9_]*\.[a-z0-9_]+""")
    private val actions = listOf(
        Regex("""(?<![\w-])(?:tap|data-action)\s*=\s*["']?\s*([a-z0-9_]+\.[a-z0-9_]+)"""),
        Regex("""\bha\.call\(\s*["']([a-z0-9_]+\.[a-z0-9_]+)["']"""),
    )
    private val mention = Regex("""(?<![\w.$])[a-z0-9_]+\.[a-z0-9_]+(?![\w(])""")

    fun inModule(html: String, catalog: Catalog?): Set<String> = buildSet {
        bound(html).filterTo(this) { EntityIdPattern.matches(it) }
        mention.findAll(html).map { it.value }.filterTo(this) { catalog?.entity(it) != null }
    }

    private fun bound(code: String): Sequence<String> = places.asSequence().flatMap { it.findAll(code) }.map { it.groupValues[1] } +
        lists.findAll(code).flatMap { listedIn(it.groupValues[1]) }.map { it.value }

    /** The entities that a condition such as `sensor.power>60 light.desk=on` asks. */
    fun listedIn(value: String): Sequence<MatchResult> = listed.findAll(value)

    /** The entities that [code] stands on but the home does not have. */
    fun unknownEntities(code: String, catalog: Catalog): Set<String> = bound(code).filterTo(mutableSetOf(), catalog::lacksEntity)

    fun unknownActions(code: String, catalog: Catalog): Set<String> =
        actions.flatMap { it.findAll(code) }.map { it.groupValues[1] }.filterTo(mutableSetOf(), catalog::lacksAction)

    /** What the devices in a module are called, or null if it has none or more than [most], which would say little. */
    fun namesInModule(html: String, catalog: Catalog?, most: Int = Int.MAX_VALUE): String? = inModule(html, catalog)
        .takeIf { it.size in 1..most }?.map { catalog?.entity(it)?.friendlyName ?: it }?.sorted()?.joinToString(", ")
}
