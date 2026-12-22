package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.content.MaluStyle.Part
import io.github.hazymorning.malu.content.MaluStyle.State
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MaluStyleTest {
    private val texts = Cards.Texts { "name $it" }

    // The actions the style's script calls by name.
    private val actions = setOf(
        "toggle", "turn_on", "volume_set", "set_percentage", "set_cover_position", "set_temperature", "oscillate", "get_forecasts",
        "get_events", "trigger", "set_preset_mode", "set_hvac_mode", "media_previous_track", "media_play_pause", "media_next_track",
        "select_source", "open_cover", "stop_cover", "close_cover", "lock", "unlock", "open", "start", "pause", "return_to_base",
        "decrement", "increment", "reset", "cancel", "get_items", "update_item", "add_item", "shuffle_set", "repeat_set", "volume_mute",
        "join", "unjoin", "media_stop", "set_fan_speed",
    )

    private fun before(name: String) = checkNotNull(javaClass.classLoader?.getResourceAsStream("malu-before-parts/$name")).use { it.readBytes().decodeToString() }

    private val scripts = listOf("script-core", "script-touch", "script-details", "script-charts", "script-dials", "script-lists", "script-players", "script-views")

    private fun part(part: Part, content: String = part.content, base: String? = MaluStyle.sha256(content)) =
        Block(kind = part.kind, name = "mine", content = content, part = part.key, base = base)

    @Test
    fun theStyleComesInPartsWithTheUsersOwnStylesheetAfterThem() {
        val blocks = MaluStyle.blocks(texts)
        assertEquals(
            listOf("style-basics", "style-parts", "style-views", MaluStyle.OWN) + scripts + "icons",
            blocks.map { it.part },
        )
        for (block in blocks.filter { it.part != MaluStyle.OWN }) {
            assertTrue(block.part, MaluStyle.isMalu(block))
            assertEquals(MaluStyle.sha256(block.content), block.base)
            assertEquals(State.CURRENT, MaluStyle.stateOf(block))
        }
        val own = blocks.single { it.part == MaluStyle.OWN }
        assertFalse("the user's own stylesheet is not the Malu style", MaluStyle.isMalu(own))
        assertNull("nor is it ever updated", own.base)
    }

    @Test
    fun theMusicPartsComeOnlyWithPlayers() {
        assertEquals(
            listOf("style-basics", "style-parts", "style-views", "style-music", MaluStyle.OWN) + scripts + "script-music" + "icons",
            MaluStyle.blocks(texts, music = true).map { it.part },
        )
        for (block in MaluStyle.blocks(texts, music = true).filter { it.part in setOf("style-music", "script-music") }) {
            assertTrue(block.part, MaluStyle.isMalu(block))
            assertEquals(block.part, MaluStyle.partOf(block)?.key)
        }
        val earlier = part(Part.SCRIPT_MUSIC, content = "// Malu script: music. An earlier one.")
        assertEquals(Part.SCRIPT_MUSIC.content, MaluStyle.renewed(Library(listOf(earlier)), texts).blocks.single().content)
    }

    @Test
    fun theStylesEveryDashboardGetsLeaveTheMiniAndThePlayerToTheMusicPart() {
        val music = Regex("""\.(?:mini|player|pick|popup|option|join)(?![\w-])|\.mini-""")
        for (part in Part.entries.filter { it.kind == BlockKind.STYLE && !it.music }) {
            assertNull(part.key, music.find(part.content)?.value)
        }
    }

    /** The rules of the stylesheets, also those within a media query: a selector and what it declares. */
    private fun rules(): List<Pair<String, String>> = Part.entries.filter { it.kind == BlockKind.STYLE }.flatMap { part ->
        val text = part.content.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        Regex("""([^{};]+)\{([^{}]*)\}""").findAll(text).map { it.groupValues[1].trim().replace(Regex("""\s+"""), " ") to it.groupValues[2] }
    }

    // Numbers that are no distance but the build of one thing: how a picture sits in the room of a smaller one, or a unit
    // beside its number.
    private val geometry = setOf(
        ".status", ".tile > .thumb", ".popup .option > .thumb", ".badge", ".icon.tick, .todo-item .check .icon", ".dial", ".dial.vacuum",
        ".dial-value .unit", ".dial.vacuum .dial-value .unit, .dimmer .dial-value .unit", ".dial.heat .dial-keys", ".dimmer-scale",
    )

    @Test
    fun everyDistanceInTheStyleIsARole() {
        val number = Regex("""(?<![\w-])(?:padding|margin|gap|row-gap|column-gap)[\w-]*:[^;]*[1-9][\d.]*px""")
        assertEquals(geometry, rules().filter { (_, declared) -> number.containsMatchIn(declared) }.map { it.first }.toSet())
    }

    @Test
    fun everyCornerFollowsTheCardsOrIsRound() {
        val number = Regex("""border(?:-[\w-]+)?-radius:[^;]*(?<![\d.])(?!999px)[\d.]*[1-9][\d.]*px""")
        assertEquals(emptyList<String>(), rules().filter { (_, declared) -> number.containsMatchIn(declared) }.map { it.first })
    }

    @Test
    fun everyTextHasATypeOfTheStyle() {
        // One of a kind: the numbers of a dial, the letter of a portrait and the greeting, which shrinks to its line. The two
        // words that unfold more are lines as high as a glyph, so that a finger finds them.
        val special = setOf(
            ".dial-value", ".dial-value .unit", ".dial.vacuum .dial-value .unit, .dimmer .dial-value .unit", ".portrait",
            ".greeting h1.climate", ".more > summary", ".todo-more",
        )
        assertEquals(special, rules().filter { (_, declared) -> Regex("""(?:font-size|line-height):""").containsMatchIn(declared) }.map { it.first }.toSet())
    }

    @Test
    fun everythingThatMovesTakesTheStylesOwnTimesAndCurves() {
        val number = Regex("""(?:transition|animation)[\w-]*:[^;]*(?:cubic-bezier|(?<![\w.-])(?!0s)[\d.]+m?s\b)""")
        // The ticks a heater has yet to reach pulse for as long as it heats: no way from here to there.
        assertEquals(listOf(".dial.warming .dial-ticks line.due"), rules().filter { (_, declared) -> number.containsMatchIn(declared) }.map { it.first })
    }

    /** A selector cut at each of [marks] that stands outside of brackets. */
    private fun cut(selector: String, marks: String): List<String> {
        var depth = 0
        val parts = mutableListOf(StringBuilder())
        for (char in selector) {
            if (char == '(') depth++ else if (char == ')') depth--
            if (depth == 0 && char in marks) parts += StringBuilder() else parts.last().append(char)
        }
        return parts.map { it.trim().toString() }.filter { it.isNotEmpty() }
    }

    @Test
    fun noRuleWithHasIsAboutElementsOfEveryKind() {
        // Whatever changes in the page, the browser looks up the style of the subjects of such a rule anew: of the whole page
        // for one that names no kind, as in `[popover]:has(…) > :not(.ask)`.
        val without = Regex(""":(?:not|has)\([^()]*(?:\([^()]*\)[^()]*)*\)""")
        val selectors = rules().flatMap { (selector, _) -> cut(selector, ",") }.filter { ":has(" in it }
        assertTrue(selectors.isNotEmpty())
        assertEquals(emptyList<String>(), selectors.filterNot { Regex("""^\w|[.#\[]""").containsMatchIn(cut(it, " >+~").last().replace(without, "")) })
    }

    @Test
    fun theMusicPartsAreOfferedForAPlayerAndGoInBeforeTheUsersOwn() {
        val player = Block(kind = BlockKind.MODULE, name = "Player", content = "<section class=\"player\" data-speakers=\"media_player.den\"></section>")
        val without = Library(MaluStyle.blocks(texts))
        assertTrue("nothing to offer without a player", MaluStyle.missingMusic(without).isEmpty())
        val library = Library(without.blocks + player)
        assertEquals(listOf(Part.MUSIC, Part.SCRIPT_MUSIC), MaluStyle.missingMusic(library))
        assertSame("nothing comes unasked", library, MaluStyle.renewed(library, texts))
        val added = MaluStyle.added(library, MaluStyle.missingMusic(library), texts)
        assertEquals(
            listOf("style-basics", "style-parts", "style-views", "style-music", MaluStyle.OWN) + scripts + "script-music" + "icons" + null,
            added.blocks.map { it.part },
        )
        assertTrue(MaluStyle.missingMusic(added).isEmpty())
        assertSame(added, MaluStyle.added(added, listOf(Part.MUSIC), texts))
    }

    @Test
    fun theCurrentStyleStaysAsItIs() {
        val library = Library(MaluStyle.blocks(texts))
        assertSame(library, MaluStyle.renewed(library, texts))
    }

    @Test
    fun aPartTheUserLeftAsItWasGetsTheCurrentRelease() {
        val earlier = part(Part.PARTS, content = ".tile { color: red }")
        val renewed = MaluStyle.renewed(Library(listOf(earlier)), texts).blocks.single()
        assertEquals(earlier.id, renewed.id)
        assertEquals(Part.PARTS.content, renewed.content)
        assertEquals(Part.PARTS.hash, renewed.base)
        assertEquals("mine", renewed.name)
    }

    @Test
    fun aPartTheUserChangedStaysTheirsAndSaysThatANewerOneIsThere() {
        val changed = part(Part.BASICS, content = ":root { --page: #FFFFFF; }", base = MaluStyle.sha256(":root { --page: #F7F5F1; }"))
        val library = Library(listOf(changed))
        assertSame(library, MaluStyle.renewed(library, texts))
        assertEquals(State.OUTDATED, MaluStyle.stateOf(changed))

        val taken = MaluStyle.taken(library, changed, texts).blocks.single()
        assertEquals(changed.id, taken.id)
        assertEquals(Part.BASICS.content, taken.content)
        assertEquals(State.CURRENT, MaluStyle.stateOf(taken))

        val kept = MaluStyle.kept(changed)
        assertEquals(changed.content, kept.content)
        assertEquals("kept, the notice goes until the next release", State.CHANGED, MaluStyle.stateOf(kept))
        assertSame(Library(listOf(kept)).let { MaluStyle.renewed(it, texts) }.blocks.single().content, kept.content)
    }

    @Test
    fun aChangeOnTopOfTheCurrentReleaseAsksNothing() {
        val changed = part(Part.CORE, content = Part.CORE.content + "\n// mine", base = Part.CORE.hash)
        assertEquals(State.CHANGED, MaluStyle.stateOf(changed))
    }

    @Test
    fun aPartThatSaysTheSameAsTheReleaseGetsTheNextOnesAgain() {
        val brought = part(Part.CORE, content = Part.CORE.content, base = MaluStyle.sha256("// Malu script: core. An earlier one."))
        assertEquals(State.CURRENT, MaluStyle.stateOf(brought))
        assertEquals(Part.CORE.hash, MaluStyle.renewed(Library(listOf(brought)), texts).blocks.single().base)
    }

    /** The scripts of 0.2, whose core held more, with a script of the user's before and one after them. */
    private fun ofFormerRelease(): Library {
        val core = "// Malu script: core.\nconst BUILDERS = {};"
        return Library(
            listOf(
                part(Part.PARTS, content = ".tile {}"),
                Block(kind = BlockKind.SCRIPT, name = "First", content = "first()"),
                part(Part.CORE, content = core).copy(enabled = false),
                part(Part.SCRIPT_VIEWS, content = "// Malu script: views."),
                part(Part.SCRIPT_MUSIC, content = "// Malu script: music."),
                Block(kind = BlockKind.SCRIPT, name = "Last", content = "last()"),
            ),
        )
    }

    private fun Library.changed(part: Part) = copy(blocks = blocks.map { if (it.part == part.key) it.copy(content = it.content + "\n// mine") else it })

    @Test
    fun aCoreThatHeldMoreBecomesThePartsInItsPlace() {
        val library = ofFormerRelease()
        val renewed = MaluStyle.renewed(library, texts)
        assertEquals(listOf(null) + scripts + "script-music" + null, renewed.of(BlockKind.SCRIPT).map { it.part })
        assertTrue(renewed.blocks.filter { it.part != null }.all { MaluStyle.stateOf(it) == State.CURRENT && it.content == MaluStyle.partOf(it)?.content })
        assertEquals("the core keeps its block", library.of(BlockKind.SCRIPT)[1].id, renewed.of(BlockKind.SCRIPT)[1].id)
        assertEquals("what was off is off in parts too", listOf("script-views", "script-music"), renewed.of(BlockKind.SCRIPT).filter { it.part != null && it.enabled }.map { it.part })
        assertSame(renewed, MaluStyle.renewed(renewed, texts))
    }

    @Test
    fun theScriptsThatCameWithSuchACoreStayTogetherUntilTheUserTakesTheCurrentRelease() {
        for (part in listOf(Part.CORE, Part.SCRIPT_VIEWS, Part.SCRIPT_MUSIC)) {
            val library = ofFormerRelease().changed(part)
            assertSame(part.key, library, MaluStyle.renewed(library, texts))
            val changed = library.blocks.single { it.part == part.key }
            assertEquals(State.OUTDATED, MaluStyle.stateOf(changed))

            val taken = MaluStyle.taken(library, changed, texts)
            assertEquals(part.key, listOf(null) + scripts + "script-music" + null, taken.of(BlockKind.SCRIPT).map { it.part })
            assertTrue(taken.blocks.filter { it.part != null }.all { MaluStyle.stateOf(it) == State.CURRENT })
        }
        val both = ofFormerRelease().changed(Part.CORE).changed(Part.SCRIPT_VIEWS)
        val one = MaluStyle.taken(both, both.blocks.single { it.part == "script-core" }, texts)
        assertEquals("the changes to the other are not lost with it", both.blocks.map { it.content }, one.blocks.map { it.content })
        val none = MaluStyle.taken(one, one.blocks.single { it.part == "script-views" }, texts)
        assertEquals(listOf(null) + scripts + "script-music" + null, none.of(BlockKind.SCRIPT).map { it.part })
    }

    @Test
    fun nothingIsAddedBesideAChangedCoreThatHeldMore() {
        val player = Block(kind = BlockKind.MODULE, name = "Player", content = "<section class=\"player\" data-speakers=\"media_player.den\"></section>")
        val former = ofFormerRelease().changed(Part.CORE)
        val library = Library(former.blocks.filter { it.part != "script-music" } + player)
        assertTrue(MaluStyle.missingMusic(library).isEmpty())
        val whole = library.withMaluStyle(texts)
        assertEquals(library.of(BlockKind.SCRIPT).map { it.id }, whole.of(BlockKind.SCRIPT).map { it.id })
        assertTrue("but it goes on", whole.of(BlockKind.SCRIPT).all { it.enabled })
    }

    @Test
    fun theStyleFromBeforeThePartsBecomesThemInItsPlace() {
        val mine = Block(kind = BlockKind.MODULE, name = "Card", content = "<div class=\"card\"></div>")
        val style = Block(kind = BlockKind.STYLE, name = "Malu style", content = before("style.css"))
        val script = Block(kind = BlockKind.SCRIPT, name = "Malu script", content = before("script.js"), enabled = false)
        val icons = Block(kind = BlockKind.MODULE, name = "Malu icons", content = before("icons.html"))
        val renewed = MaluStyle.renewed(Library(listOf(style, mine, script, icons)), texts).blocks
        assertEquals(
            listOf("style-basics", "style-parts", "style-views", MaluStyle.OWN, null) + scripts + "icons",
            renewed.map { it.part },
        )
        assertEquals(
            "the parts of a dashboard from before them, without those of the music view, which it does not have",
            Part.entries.filter { !it.music }.map { it.content },
            renewed.filter { it.part != null && it.part != MaluStyle.OWN }.map { it.content },
        )
        assertTrue("a script that was off is off in parts too", renewed.filter { it.kind == BlockKind.SCRIPT }.none { it.enabled })
        assertEquals("the icons keep their block", icons.id, renewed.last().id)
        assertSame(mine, renewed[4])
    }

    @Test
    fun aChangedStyleFromBeforeThePartsIsTheUsersOwn() {
        val style = Block(kind = BlockKind.STYLE, name = "Malu style", content = before("style.css").replace("#F7F5F1", "#FFFFFF"))
        val script = Block(kind = BlockKind.SCRIPT, name = "Malu script", content = before("script.js") + "\n// mine")
        val library = Library(listOf(style, script))
        assertSame(library, MaluStyle.renewed(library, texts))
        assertTrue(MaluStyle.isMalu(style) && MaluStyle.isMalu(script))
    }

    @Test
    fun theUsersOwnBlocksAreNotTheStyle() {
        assertFalse(MaluStyle.isMalu(Block(kind = BlockKind.STYLE, name = "Mine", content = "body { margin: 0 }")))
        assertFalse(MaluStyle.isMalu(Block(kind = BlockKind.SCRIPT, name = "Mine", content = "console.log(1)")))
        assertFalse(MaluStyle.isMalu(Block(kind = BlockKind.MODULE, name = "Card", content = "<div class=\"card\"></div>")))
        assertNull(MaluStyle.stateOf(Block(kind = BlockKind.STYLE, name = "Mine", content = "body { margin: 0 }")))
    }

    @Test
    fun theStyleComesWholeIntoAnEmptyLibrary() {
        val library = Library().withMaluStyle(texts)
        assertEquals(MaluStyle.blocks(texts).map { it.part }, library.blocks.map { it.part })
        assertTrue(library.blocks.all { it.enabled })
        assertTrue(MaluStyle.isOn(library))
    }

    @Test
    fun theMusicPartsComeWithTheStyleForAPlayer() {
        val player = Block(kind = BlockKind.MODULE, name = "Player", content = "<section class=\"player\" data-speakers=\"media_player.den\"></section>")
        val library = Library(listOf(player)).withMaluStyle(texts)
        val whole = MaluStyle.blocks(texts, music = true) + player
        for (kind in BlockKind.entries) {
            assertEquals("$kind", whole.filter { it.kind == kind }.map { it.part }, library.of(kind).map { it.part })
        }
        assertSame(player, library.of(BlockKind.MODULE).last())
    }

    @Test
    fun theStyleComesBackBeforeTheUsersOwnStylesheetsSoThatTheirRulesWin() {
        val mine = Block(kind = BlockKind.STYLE, name = "Mine", content = "body { margin: 0 }")
        for (own in listOf(MaluStyle.own(texts), mine)) {
            val library = Library(listOf(own)).withMaluStyle(texts)
            assertEquals(listOf("style-basics", "style-parts", "style-views"), library.of(BlockKind.STYLE).take(3).map { it.part })
            assertTrue(own.name, library.of(BlockKind.STYLE).drop(3).any { it.id == own.id })
        }
        // A part that is missing between others comes back in its place.
        val without = Library(MaluStyle.blocks(texts).filter { it.part != "style-basics" && it.part != "script-views" })
        assertEquals(MaluStyle.blocks(texts).map { it.part }, without.withMaluStyle(texts).blocks.map { it.part })
    }

    @Test
    fun theStyleIsOnOnlyWhileAMaluStylesheetIsOn() {
        val off = Library(MaluStyle.blocks(texts).map { it.copy(enabled = false) })
        assertFalse(MaluStyle.isOn(off))
        assertTrue(MaluStyle.isIn(off))
        val mine = Library(listOf(Block(kind = BlockKind.STYLE, name = "Mine", content = "body { margin: 0 }")))
        assertFalse(MaluStyle.isOn(mine))
        assertFalse(MaluStyle.isIn(mine))
        val whole = Library(MaluStyle.blocks(texts))
        assertSame("a library with the whole style stays as it is", whole, whole.withMaluStyle(texts))
    }

    @Test
    fun aPartThatIsThereIsNeverAddedTwice() {
        val parts = MaluStyle.blocks(texts)
        val core = parts.single { it.part == "script-core" }
        val library = Library(listOf(core)).withMaluStyle(texts)
        assertEquals(listOf(core.id), library.blocks.filter { it.part == "script-core" }.map { it.id })
        assertEquals(parts.size, library.blocks.size)
    }

    @Test
    fun aPartThatIsOffGoesOnInsteadOfAgain() {
        val off = Library(MaluStyle.blocks(texts).map { it.copy(enabled = false) })
        val library = off.withMaluStyle(texts)
        assertEquals(off.blocks.map { it.id }, library.blocks.map { it.id })
        assertTrue(library.blocks.all { it.enabled })
    }

    @Test
    fun theStyleFromBeforeThePartsStandsInForThem() {
        val style = Block(kind = BlockKind.STYLE, name = "Malu style", content = before("style.css").replace("#F7F5F1", "#FFFFFF"))
        val library = Library(listOf(style)).withMaluStyle(texts)
        assertEquals("no parts and no own stylesheet beside it", listOf(style.id), library.of(BlockKind.STYLE).map { it.id })
        assertEquals(scripts, library.of(BlockKind.SCRIPT).map { it.part })
    }

    @Test
    fun theUsersOwnScriptDoesNotStandInForTheStyles() {
        val mine = Block(kind = BlockKind.SCRIPT, name = "Mine", content = "console.log(1)")
        val library = Library(listOf(mine)).withMaluStyle(texts)
        assertEquals(scripts + null, library.of(BlockKind.SCRIPT).map { it.part })
    }

    @Test
    fun onlyVisibleModulesCountAsCards() {
        val card = Block(kind = BlockKind.MODULE, name = "Card", content = "<div class=\"card\"></div>")
        val hidden = Block(kind = BlockKind.MODULE, name = "Hidden", content = "<p>off</p>", enabled = false)
        val library = Library(MaluStyle.blocks(texts) + hidden)
        assertTrue(MaluStyle.isSprite(Part.ICONS.content))
        assertFalse(MaluStyle.isSprite(card.content))
        assertEquals(emptyList<Block>(), library.cards())
        assertEquals(listOf(card), Library(library.blocks + card).cards())
    }

    @Test
    fun theStyleAndItsScriptNameNoEntityOfTheirOwn() {
        // Only actions, the script's own malu.* storage keys and the Android packages it names apps by may look like entity IDs.
        val text = Part.entries.joinToString("\n") { it.content }
        val named = Regex(""""([a-z_]+)\.([a-z0-9_]+)"""").findAll(text).map { it.groupValues }.toList()
        assertTrue(named.isNotEmpty())
        val strays = named.filter { (_, domain, name) -> domain !in setOf("malu", "com", "de", "tv", "org") && name !in actions }.map { it[0] }
        assertTrue("entities named by the style itself: $strays", strays.isEmpty())
        for (part in Part.entries) {
            when (part.kind) {
                BlockKind.STYLE -> assertTrue(part.key, part.content.startsWith("/*\n * ${MaluStyle.MARK}"))
                BlockKind.SCRIPT -> assertTrue(part.key, part.content.startsWith("// ${MaluStyle.SCRIPT_MARK}"))
                BlockKind.MODULE -> assertTrue(part.key, MaluStyle.isSprite(part.content))
            }
        }
    }
}
