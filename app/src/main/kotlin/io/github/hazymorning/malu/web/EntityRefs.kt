package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityIdPattern

/** Finds the entities that a card uses, for the app to list: those it binds, and any other of the home's that it mentions. */
object EntityRefs {
    private val placeholder = Regex("""\{\{\s*([a-z0-9_]+\.[a-z0-9_]+)""")
    private val entityAttribute = Regex("""data-entity\s*=\s*["']?\s*([a-z0-9_]+\.[a-z0-9_]+)""")
    private val mention = Regex("""(?<![\w.$])[a-z0-9_]+\.[a-z0-9_]+(?![\w(])""")

    fun inModule(html: String, catalog: Catalog?): Set<String> = buildSet {
        for (bound in listOf(placeholder, entityAttribute)) {
            bound.findAll(html).map { it.groupValues[1] }.filterTo(this) { EntityIdPattern.matches(it) }
        }
        mention.findAll(html).map { it.value }.filterTo(this) { catalog?.entity(it) != null }
    }
}
