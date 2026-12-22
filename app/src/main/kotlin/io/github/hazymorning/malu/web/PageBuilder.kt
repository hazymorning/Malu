package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.serialization.Serializable
import java.security.MessageDigest

data class Insets(
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val room: Int = 0,
    val edgeLeft: Int = 0,
    val edgeRight: Int = 0,
    /** Whether the keyboard is up; the page then has the class keyboard on its root. */
    val keyboard: Boolean = false,
)

class PageFonts(val faces: List<FontFile> = emptyList(), val chosen: String? = null)

class Page internal constructor(
    private val start: String,
    private val middle: String,
    private val end: String,
    /** The scripts by the path each is served at. */
    internal val scripts: Map<String, Block>,
    /** The favorites it was built with; the user may choose others on it. */
    internal val favorites: List<String>?,
    internal val snapshot: EntitySnapshot,
    internal val insets: Insets,
    private val source: PageSource,
    /** A draft's preview in the editor, which runs only the actions that read. */
    val preview: Boolean,
) {
    /** Names what the page shows, the same across starts while its blocks, language and fonts stay. */
    val key: String by lazy { address(HaJson.encodeToString(PageSource.serializer(), source)) }

    /** The IDs of the cards with their names, in their order. */
    internal val cards: List<Pair<String, String>> get() = source.modules.map { it.id to it.name }

    /** Whether all this page shows is on [shown], which so becomes it by moving, renaming or taking away cards alone. */
    internal fun isWithin(shown: Page): Boolean {
        val there = shown.source.modules.associate { it.id to it.content }
        return source.copy(modules = emptyList()) == shown.source.copy(modules = emptyList()) && source.modules.all { there[it.id] == it.content }
    }

    /** The page for its [load], which its messages carry, with the app's [runtime] and [base] stylesheet. */
    internal fun html(load: Int, opening: Boolean, runtime: String, base: String): String =
        buildString(start.length + middle.length + end.length + 256) {
            append(start)
            append("<meta name=\"malu-load\" content=\"").append(load).append('"')
            if (opening) append(" data-opening")
            if (preview) append(" data-preview")
            append(">\n")
            append("<link rel=\"stylesheet\" href=\"").append(base).append("\">\n")
            append(middle)
            append("<script src=\"").append(runtime).append("\"></script>\n")
            append(end)
        }
}

/** What a page shows; the states it starts with aside. */
@Serializable
internal data class PageSource(
    val styles: List<Shown>,
    val modules: List<Shown>,
    val scripts: List<Shown>,
    val language: String,
    val fonts: String,
) {
    @Serializable
    data class Shown(val id: String, val name: String, val content: String)
}

/** The first 16 hex digits of the SHA-256 of [text], which a file is served under so that its address changes with it. */
internal fun address(text: String): String = address(text.encodeToByteArray())

internal fun address(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString().take(16)

object PageBuilder {
    const val HOST = "malu.localhost"
    const val ORIGIN = "https://$HOST"
    const val SCRIPT_PATH = "/_malu/script/"
    const val FONT_PATH = "/_malu/font/"
    const val CABIN_PATH = "/_malu/cabin.woff2"

    /** The Malu style's font, which comes with the app. */
    const val CABIN = "Cabin"

    fun dashboard(
        library: Library,
        snapshot: EntitySnapshot,
        insets: Insets,
        language: String,
        fonts: PageFonts = PageFonts(),
    ): Page = build(
        styles = library.enabled(BlockKind.STYLE),
        modules = library.enabled(BlockKind.MODULE),
        scripts = library.enabled(BlockKind.SCRIPT),
        favorites = library.favorites,
        snapshot = snapshot,
        insets = insets,
        language = language,
        preview = false,
        fonts = fonts,
    )

    /** The dashboard with [draft] in its block's place; the preview of a card shows it alone in its view. */
    fun preview(library: Library, draft: Block, snapshot: EntitySnapshot, language: String, fonts: PageFonts = PageFonts()): Page {
        fun list(kind: BlockKind): List<Block> =
            if (draft.kind != kind) {
                library.enabled(kind)
            } else {
                library.of(kind).filter { it.enabled || it.id == draft.id }.map { if (it.id == draft.id) draft else it }
            }
        val modules = list(BlockKind.MODULE)
        val focus = modules.indexOfFirst { it.id == draft.id }.takeIf { draft.kind == BlockKind.MODULE && it >= 0 }
        return build(list(BlockKind.STYLE), modules, list(BlockKind.SCRIPT), library.favorites, snapshot, Insets(), language, true, fonts, focus)
    }

    private fun build(
        styles: List<Block>,
        modules: List<Block>,
        scripts: List<Block>,
        favorites: List<String>?,
        snapshot: EntitySnapshot,
        insets: Insets,
        language: String,
        preview: Boolean,
        fonts: PageFonts,
        focus: Int? = null,
    ): Page {
        val fontsCss = fontsCss(fonts)
        val served = scripts.map { SCRIPT_PATH + address(it.content) + ".js" to it }
        val boot = HaJson.encodeToString(
            Boot.serializer(),
            Boot(snapshot.entities, snapshot.missing.sorted(), modules.map { it.content }, favorites, focus),
        ).replace("<", "\\u003c")
        val start = buildString {
            append("<!doctype html>\n<html lang=\"").append(escape(language))
                .append(if (insets.keyboard) "\" class=\"keyboard\">\n<head>\n" else "\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">\n")
            append("<style id=\"malu-insets\">").append(insetsCss(insets)).append("</style>\n")
            if (fontsCss.isNotEmpty()) append("<style id=\"malu-fonts\">").append(fontsCss).append("</style>\n")
            for (font in preloads(styles, fonts)) {
                append("<link rel=\"preload\" href=\"").append(escape(font)).append("\" as=\"font\" crossorigin>\n")
            }
        }
        val middle = buildString {
            for (style in styles) {
                append("<style data-stylesheet=\"").append(escape(style.name)).append("\">\n")
                    .append(styleEnd.replace(style.content) { "<\\/" + it.value.substring(2) }).append("\n</style>\n")
            }
            append("<script id=\"malu-boot\" type=\"application/json\">").append(boot).append("</script>\n")
        }
        val end = buildString {
            // Nobody sees the page before its scripts ran, so the engine need not draw it before.
            for ((path, script) in served) {
                append("<script defer blocking=\"render\" src=\"").append(path).append("\" data-script=\"").append(escape(script.name))
                    .append("\"></script>\n")
            }
            append("</head>\n<body>\n<main class=\"board\" data-malu-root>\n")
            for (module in modules) {
                append("<section class=\"module\" id=\"module-").append(escape(module.id)).append("\" data-module=\"")
                    .append(escape(module.name)).append("\"></section>\n")
            }
            append("</main>\n</body>\n</html>\n")
        }
        fun shown(blocks: List<Block>) = blocks.map { PageSource.Shown(it.id, it.name, it.content) }
        return Page(
            start = start,
            middle = middle,
            end = end,
            scripts = served.toMap(),
            favorites = favorites,
            snapshot = snapshot,
            insets = insets,
            source = PageSource(shown(styles), shown(modules), shown(scripts), language, fontsCss),
            preview = preview,
        )
    }

    /** The address a page loads [font] from. */
    fun fontPath(font: FontFile): String = FONT_PATH + font.id + '.' + font.hash.take(16) + '.' + font.format

    /** The user's fonts under their own names; the chosen one is the page's font and var(--malu-font). */
    private fun fontsCss(fonts: PageFonts): String = buildString {
        if (fonts.chosen == CABIN && fonts.faces.none { it.family == CABIN }) {
            append("@font-face{font-family:\"").append(CABIN).append("\";src:url(\"").append(CABIN_PATH)
                .append("\") format(\"woff2\");font-weight:400 700;font-display:block}")
        }
        for (face in fonts.faces) {
            append("@font-face{font-family:").append(cssString(face.family))
                .append(";src:url(\"").append(fontPath(face))
                .append("\") format(\"").append(FORMATS[face.format] ?: face.format).append("\");font-weight:").append(if (face.variable) "1 1000" else face.weight)
                .append(";font-style:").append(if (face.italic) "italic" else "normal").append(";font-display:block}")
        }
        fonts.chosen?.let { family ->
            append(":root{--malu-font:").append(cssString(family)).append(";font-family:").append(cssString(family))
                .append(",system-ui,sans-serif}")
        }
    }

    private fun preloads(styles: List<Block>, fonts: PageFonts): List<String> = when (val family = fonts.chosen) {
        null -> if (styles.any { CABIN_PATH in it.content }) listOf(CABIN_PATH) else emptyList()
        CABIN if fonts.faces.none { it.family == CABIN } -> listOf(CABIN_PATH)
        else -> fonts.faces.filter { it.family == family && !it.italic }.map(::fontPath)
    }

    private fun cssString(text: String) = buildString {
        append('"')
        for (char in text) {
            when {
                char == '"' || char == '\\' || char == '<' || char.code < 0x20 || char.code == 0x7f ||
                    char == '\u2028' || char == '\u2029' -> append('\\').append(char.code.toString(16)).append(' ')
                else -> append(char)
            }
        }
        append('"')
    }

    private val FORMATS = mapOf("ttf" to "truetype", "otf" to "opentype", "woff" to "woff", "woff2" to "woff2")

    // Popups keep no room for the settings button, which steps aside while one is open.
    fun insetsCss(insets: Insets) =
        ":root{--malu-inset-top:${insets.top}px;--malu-inset-right:${insets.right}px;" +
            "--malu-inset-bottom:${insets.bottom}px;--malu-inset-left:${insets.left}px;" +
            "--malu-edge-left:${insets.edgeLeft}px;--malu-edge-right:${insets.edgeRight}px}" +
            "[popover]{--malu-inset-bottom:${insets.bottom - insets.room}px}"

    private fun escape(text: String) = text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")

    private val styleEnd = Regex("</style", RegexOption.IGNORE_CASE)

    @Serializable
    private class Boot(
        val states: Map<String, EntityState>,
        val missing: List<String>,
        val modules: List<String>,
        val favorites: List<String>?,
        /** The index of the card a preview is of. */
        val focus: Int? = null,
    )
}
