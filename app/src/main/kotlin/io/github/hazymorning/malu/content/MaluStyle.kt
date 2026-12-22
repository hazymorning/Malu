package io.github.hazymorning.malu.content

import androidx.annotation.StringRes
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import java.security.MessageDigest

/**
 * The default dashboard style, one block for each part. A part the user left unchanged gets each new release; a
 * changed one is theirs, and the app only offers the new release.
 */
object MaluStyle {
    /** The parts in their order within their kind; the music parts come only with a dashboard that has players. */
    enum class Part(val key: String, val kind: BlockKind, private val file: String, @StringRes val title: Int, val music: Boolean = false) {
        BASICS("style-basics", BlockKind.STYLE, "style-basics.css", R.string.style_part_basics),
        PARTS("style-parts", BlockKind.STYLE, "style-parts.css", R.string.style_part_parts),
        VIEWS("style-views", BlockKind.STYLE, "style-views.css", R.string.style_part_views),
        MUSIC("style-music", BlockKind.STYLE, "style-music.css", R.string.style_part_music, music = true),
        CORE("script-core", BlockKind.SCRIPT, "script-core.js", R.string.script_part_core),
        TOUCH("script-touch", BlockKind.SCRIPT, "script-touch.js", R.string.script_part_touch),
        DETAILS("script-details", BlockKind.SCRIPT, "script-details.js", R.string.script_part_details),
        CHARTS("script-charts", BlockKind.SCRIPT, "script-charts.js", R.string.script_part_charts),
        DIALS("script-dials", BlockKind.SCRIPT, "script-dials.js", R.string.script_part_dials),
        LISTS("script-lists", BlockKind.SCRIPT, "script-lists.js", R.string.script_part_lists),
        PLAYERS("script-players", BlockKind.SCRIPT, "script-players.js", R.string.script_part_players),
        SCRIPT_VIEWS("script-views", BlockKind.SCRIPT, "script-views.js", R.string.script_part_views),
        SCRIPT_MUSIC("script-music", BlockKind.SCRIPT, "script-music.js", R.string.script_part_music, music = true),
        ICONS("icons", BlockKind.MODULE, "icons.html", R.string.example_icons),
        ;

        val content: String by lazy { read(file) }
        val hash: String by lazy { sha256(content) }

        fun block(texts: Cards.Texts, enabled: Boolean = true) =
            Block(kind = kind, name = texts.string(title), content = content, enabled = enabled, part = key, base = hash)
    }

    /** The user's own stylesheet: made empty with the style, after its parts so that its rules win, and never updated. */
    const val OWN = "style-own"

    fun own(texts: Cards.Texts, enabled: Boolean = true) = Block(
        kind = BlockKind.STYLE,
        name = texts.string(R.string.style_own),
        content = "/*\n * ${texts.string(R.string.style_own_hint)}\n * :root { --page: #FFFFFF; }\n */\n",
        enabled = enabled,
        part = OWN,
    )

    /** Tells the Malu stylesheet apart from the user's own. */
    const val MARK = "Malu style:"

    /** Tells the Malu script apart from the user's own. */
    const val SCRIPT_MARK = "Malu script:"

    private const val PLAYER = "data-speakers="

    fun blocks(texts: Cards.Texts, music: Boolean = false): List<Block> = parts(BlockKind.STYLE, texts, music = music) + own(texts) +
        parts(BlockKind.SCRIPT, texts, music = music) + Part.ICONS.block(texts)

    private fun parts(kind: BlockKind, texts: Cards.Texts, enabled: Boolean = true, music: Boolean = false) =
        Part.entries.filter { it.kind == kind && (music || !it.music) }.map { it.block(texts, enabled) }

    fun isMalu(block: Block): Boolean = when (block.kind) {
        BlockKind.STYLE -> MARK in block.content
        BlockKind.SCRIPT -> SCRIPT_MARK in block.content
        BlockKind.MODULE -> isSprite(block.content)
    }

    fun isSprite(content: String): Boolean = content.trimStart().startsWith("<svg class=\"sprite\"")

    /** Whether [library] has a Malu stylesheet that is on. */
    fun isOn(library: Library): Boolean = library.blocks.any { it.kind == BlockKind.STYLE && it.enabled && isMalu(it) }

    /** Whether [library] has a Malu stylesheet, on or off. */
    fun isIn(library: Library): Boolean = library.blocks.any { it.kind == BlockKind.STYLE && isMalu(it) }

    /** Whether [library] has a module that shows the player, which needs the music parts. */
    fun needsMusic(library: Library): Boolean = library.blocks.any { it.kind == BlockKind.MODULE && it.enabled && PLAYER in it.content }

    /** The music parts a library in parts lacks while a module shows the player: offered, and added only when asked. */
    fun missingMusic(library: Library): List<Part> =
        if (!needsMusic(library) || library.blocks.none { partOf(it) != null } || library.blocks.any(::isWhole)) emptyList()
        else Part.entries.filter { part -> part.music && library.blocks.none { it.part == part.key } }

    /** [library] with those of [parts] that it lacks. */
    fun added(library: Library, parts: List<Part>, texts: Cards.Texts): Library {
        val blocks = parts.fold(library.blocks) { blocks, part -> if (blocks.any { it.part == part.key }) blocks else placed(blocks, part.block(texts)) }
        return if (blocks == library.blocks) library else library.copy(blocks = blocks)
    }

    /** [blocks] with [part] right after the parts that come before it, else before all of its kind, so that the user's own rules win. */
    internal fun placed(blocks: List<Block>, part: Block): List<Block> {
        val earlier = Part.entries.filter { it.kind == part.kind }.map { it.key }.takeWhile { it != part.part }
        val after = blocks.indexOfLast { it.part in earlier }
        val at = if (after >= 0) after + 1 else blocks.indexOfFirst { it.kind == part.kind }.takeIf { it >= 0 } ?: blocks.size
        return blocks.take(at) + part + blocks.drop(at)
    }

    fun partOf(block: Block): Part? = Part.entries.firstOrNull { it.key == block.part && it.kind == block.kind }

    /** How a part stands to the app's release of it: unchanged, changed by the user, or changed from an earlier release. */
    enum class State { CURRENT, CHANGED, OUTDATED }

    /** Null for a block that is no part of the Malu style. */
    fun stateOf(block: Block): State? {
        val part = partOf(block) ?: return null
        return if (!isChanged(block)) State.CURRENT else if (block.base == part.hash) State.CHANGED else State.OUTDATED
    }

    /** Whether [block] is a part that says neither what the release it came from says nor what the current one does. */
    private fun isChanged(block: Block): Boolean {
        val part = partOf(block) ?: return false
        val hash = sha256(block.content)
        return hash != block.base && hash != part.hash
    }

    /** [library] with the current release in place of what the user changed in [block], which gets each new release again. */
    fun taken(library: Library, block: Block, texts: Cards.Texts): Library =
        renewed(library.copy(blocks = library.blocks.map { if (it.id == block.id) it.copy(base = sha256(it.content)) else it }), texts)

    /** [block] as the user changed it; the notice of the current release goes until the next one. */
    fun kept(block: Block): Block = partOf(block)?.let { block.copy(base = it.hash) } ?: block

    // The single stylesheet, script and icons of 0.1.0 and 0.1.1; those of 0.1.0 as FormerName.rename, which runs first, leaves them.
    private val EARLIER_STYLESHEETS = setOf(
        "8a346d1b98f3f5057fec1e22f659bb38a1216652fe3338cd96dba19afc2078d0", // 0.1.0
        "4812b24a7feca8874be92796fdd4eb9118e634703ceac4127fec73f9cbcb3ad2", // 0.1.1
    )
    private val EARLIER_SCRIPTS = setOf(
        "00f172b011f9946f68bd7b033dba41f8feb4f5ae63b03a4eaf5e90346ab556e9", // 0.1.0
        "09b8d829fe36da0dcfab274a716109d4298a9899e1f1b0befb7c40f8717167e6", // 0.1.1
    )
    private val EARLIER_ICONS = setOf(
        "9429957bc0bb7407c5bfe1e1c610ddbfa7c25f361a31794e437920c0d0f03d9c", // 0.1.0 and 0.1.1
    )

    // The core of 0.2.0 to 0.2.2 held what these parts hold now, the table of more-info views among it.
    private val FROM_CORE = listOf(Part.TOUCH, Part.DETAILS, Part.CHARTS, Part.DIALS, Part.LISTS, Part.PLAYERS)

    /** Whether [block] is such a core, as it came or changed by the user. */
    internal fun isWhole(block: Block): Boolean = partOf(block) == Part.CORE && "const BUILDERS" in block.content

    /**
     * A part the user left unchanged gets the current release, and one that says the same as it counts as unchanged from
     * then on. An unchanged stylesheet, script or icons of 0.1.x become the parts, and so does an unchanged whole core of
     * 0.2. Whatever the user changed stays; such a core and the scripts that came with it only work with each other, so a
     * change to one of them keeps their whole release until the user takes the current one.
     */
    fun renewed(library: Library, texts: Cards.Texts): Library {
        if (library.blocks.any(::isWhole) && library.blocks.any { it.kind == BlockKind.SCRIPT && isChanged(it) }) return library
        val blocks = library.blocks.flatMap { block ->
            val part = partOf(block)
            val hash = sha256(block.content)
            when {
                part != null && isChanged(block) -> listOf(block)
                part != null -> listOf(block.copy(content = part.content, base = part.hash)) +
                    if (isWhole(block)) FROM_CORE.map { it.block(texts, block.enabled) } else emptyList()
                block.part != null -> listOf(block)
                block.kind == BlockKind.STYLE && hash in EARLIER_STYLESHEETS -> parts(BlockKind.STYLE, texts, block.enabled) + own(texts, block.enabled)
                block.kind == BlockKind.SCRIPT && hash in EARLIER_SCRIPTS -> parts(BlockKind.SCRIPT, texts, block.enabled)
                block.kind == BlockKind.MODULE && hash in EARLIER_ICONS ->
                    listOf(block.copy(content = Part.ICONS.content, part = Part.ICONS.key, base = Part.ICONS.hash))
                else -> listOf(block)
            }
        }
        return if (blocks == library.blocks) library else library.copy(blocks = blocks)
    }

    private fun read(name: String): String {
        val stream = checkNotNull(MaluStyle::class.java.classLoader?.getResourceAsStream("malu/$name")) { "malu/$name is missing" }
        return stream.use { it.readBytes().decodeToString() }
    }

    internal fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).toHexString()
}

fun Library.cards(): List<Block> = enabled(BlockKind.MODULE).filterNot { MaluStyle.isSprite(it.content) }

/**
 * This library with the whole Malu style on, the music parts with a player: a part that is off goes on and a missing
 * one is added. A Malu stylesheet or script without a part key, or a core that held more, stands in for the parts of its
 * kind that are missing.
 */
fun Library.withMaluStyle(texts: Cards.Texts): Library {
    var blocks = blocks
    val whole = { kind: BlockKind -> blocks.filter { it.kind == kind && (it.part == null && MaluStyle.isMalu(it) || MaluStyle.isWhole(it)) } }
    for (part in MaluStyle.blocks(texts, music = MaluStyle.needsMusic(this))) {
        val present = when {
            part.part == MaluStyle.OWN -> if (whole(BlockKind.STYLE).isNotEmpty()) continue else blocks.filter { it.part == MaluStyle.OWN }
            else -> blocks.filter { it.kind == part.kind && it.part == part.part }.ifEmpty { whole(part.kind) }
        }
        blocks = when {
            present.any { it.enabled } -> blocks
            present.isNotEmpty() -> blocks.map { if (it.id == present.first().id) it.copy(enabled = true) else it }
            else -> MaluStyle.placed(blocks, part)
        }
    }
    return if (blocks == this.blocks) this else copy(blocks = blocks)
}
