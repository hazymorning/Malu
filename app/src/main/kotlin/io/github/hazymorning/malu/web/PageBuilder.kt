package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.Pieces
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.util.sha256
import kotlinx.serialization.Serializable

data class Insets(
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val room: Int = 0,
    val edgeLeft: Int = 0,
    val edgeRight: Int = 0,
    val keyboard: Boolean = false,
)

class PageFonts(val faces: List<FontFile> = emptyList(), val chosen: String? = null)

class Page internal constructor(
    private val start: String,
    private val middle: String,
    private val end: String,
    internal val scripts: Map<String, ScriptFile>,
    internal val favorites: List<String>?,
    internal val snapshot: EntitySnapshot,
    internal val insets: Insets,
    private val source: PageSource,
    /** The preview of a draft or of an answer, which runs only the actions that read. */
    val preview: Boolean,
) {
    /** Names what the page shows, the same across starts while its blocks, language and fonts stay. */
    val key: String by lazy { address(HaJson.encodeToString(PageSource.serializer(), source)) }

    internal val cards: List<Pair<String, String>> get() = source.modules.map { it.id to it.name }

    /** Whether all this page shows is on [shown], which so becomes it by moving, renaming or taking away cards alone. */
    internal fun isWithin(shown: Page): Boolean {
        val there = shown.source.modules.associate { it.id to it.content }
        return preview == shown.preview && source.copy(modules = emptyList()) == shown.source.copy(modules = emptyList()) &&
            source.modules.all { there[it.id] == it.content }
    }

    internal fun html(load: Int, opening: Boolean, runtime: String, base: String): String =
        buildString(start.length + middle.length + end.length + 256) {
            append(start)
            append("<meta name=\"malu-load\" content=\"").append(load).append('"')
            if (opening) append(" data-opening")
            if (preview) append(" data-preview")
            append(">\n")
            append("<link rel=\"preload\" href=\"").append(runtime).append("\" as=\"script\">\n")
            append("<link rel=\"stylesheet\" href=\"").append(base).append("\">\n")
            append(middle)
            append("<script src=\"").append(runtime).append("\"></script>\n")
            append(end)
        }
}

@Serializable
internal data class PageSource(
    val styles: List<PageBlock>,
    val modules: List<PageBlock>,
    val scripts: List<PageBlock>,
    val language: String,
    val fonts: String,
) {
    @Serializable
    data class PageBlock(val id: String, val name: String, val content: String)
}

/**
 * A script file of the page: a script of the user's own, which may fail alone, or Malu's scripts that follow each other as
 * the app gave them, which share a request.
 */
internal class ScriptFile(private val scripts: List<Block>) {
    val name = scripts.joinToString { it.name }
    val content = scripts.joinToString("\n", COMPILE_WHOLE) { if (CARD_SCRIPT in it.content) FINDS.replace(it.content, "ha.page().") else it.content }
    val path = "${PageBuilder.SCRIPT_PATH}${address(content)}.js"

    /** The script that [line] of the file is in, and the line there. */
    fun locate(line: Int): Pair<Block, Int> {
        var before = 1
        for (script in scripts) {
            val lines = script.content.count { it == '\n' } + 1
            if (line <= before + lines) return script to (line - before).coerceAtLeast(0)
            before += lines
        }
        return scripts.last() to 0
    }

    companion object {
        private const val CARD_SCRIPT = "ha.script("

        /** What such a script looks for in the document may be on a page that is still to come, or be named as a symbol is. */
        private val FINDS = Regex("""\bdocument\.(?=(?:getElementById|querySelector(?:All)?)\b)""")

        fun of(scripts: List<Block>): List<ScriptFile> {
            val files = mutableListOf<MutableList<Block>>()
            var open = false
            for (script in scripts) {
                val given = script.unchanged
                if (given && open) files.last() += script else files += mutableListOf(script)
                open = given
            }
            return files.map(::ScriptFile)
        }
    }
}

/**
 * The first line of a script that the page runs nearly whole as it starts: the engine compiles all of it while it loads, off
 * the main thread. A WebView keeps no compiled code from one start of the app to the next.
 */
internal const val COMPILE_WHOLE = "//# allFunctionsCalledOnLoad\n"

internal fun address(text: String): String = address(text.encodeToByteArray())

internal fun address(bytes: ByteArray): String = bytes.sha256().take(16)

object PageBuilder {
    const val HOST = "malu.localhost"
    const val ORIGIN = "https://$HOST"
    const val SCRIPT_PATH = "/_malu/script/"
    const val FONT_PATH = "/_malu/font/"
    const val CABIN_PATH = "/_malu/cabin.woff2"

    const val CABIN = "Cabin"

    /** The preview of a changed dashboard opens at the card it [shows]. */
    fun dashboard(
        library: Library,
        snapshot: EntitySnapshot,
        insets: Insets,
        language: String,
        fonts: PageFonts = PageFonts(),
        preview: Boolean = false,
        shows: String? = null,
    ): Page {
        val modules = library.enabled(BlockKind.MODULE)
        return build(
            styles = library.enabled(BlockKind.STYLE),
            modules = modules,
            scripts = library.enabled(BlockKind.SCRIPT),
            favorites = library.favorites,
            snapshot = snapshot,
            insets = insets,
            language = language,
            preview = preview,
            fonts = fonts,
            shows = modules.indexOfFirst { it.id == shows }.takeIf { it >= 0 },
        )
    }

    fun preview(library: Library, draft: Block, snapshot: EntitySnapshot, language: String, fonts: PageFonts = PageFonts()): Page {
        fun list(kind: BlockKind): List<Block> =
            if (draft.kind != kind) {
                library.enabled(kind)
            } else {
                library.of(kind).filter { it.enabled || it.id == draft.id }.map { if (it.id == draft.id) draft else it }
            }
        val modules = list(BlockKind.MODULE)
        val focus = modules.indexOfFirst { it.id == draft.id }.takeIf { draft.kind == BlockKind.MODULE && it >= 0 }
        return build(list(BlockKind.STYLE), modules, list(BlockKind.SCRIPT), library.favorites, snapshot, Insets(), language, true, fonts, focus = focus)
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
        shows: Int? = null,
    ): Page {
        val fontsCss = fontsCss(fonts)
        val files = ScriptFile.of(scripts)
        val boot = HaJson.encodeToString(
            Boot.serializer(),
            Boot(snapshot.entities, snapshot.missing.sorted(), modules.map { it.content }, favorites, focus, shows),
        ).replace("<", "\\u003c")
        val start = buildString {
            append("<!doctype html>\n<html lang=\"").append(escape(language))
                .append(if (insets.keyboard) "\" class=\"keyboard\">\n<head>\n" else "\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">\n")
            for (font in preloads(styles, fonts)) {
                append("<link rel=\"preload\" href=\"").append(escape(font)).append("\" as=\"font\" crossorigin>\n")
            }
            // Ahead of the styles and the states, so that the scripts load while those are read.
            for (file in files) {
                append("<script defer blocking=\"render\" src=\"").append(file.path).append("\" data-script=\"").append(escape(file.name))
                    .append("\"></script>\n")
            }
        }
        val middle = buildString {
            append("<style id=\"malu-insets\">").append(insetsCss(insets)).append("</style>\n")
            if (fontsCss.isNotEmpty()) append("<style id=\"malu-fonts\">").append(fontsCss).append("</style>\n")
            for (style in styles) {
                val css = styleEnd.replace(style.content) { "<\\/" + it.value.substring(2) }
                append("<style data-stylesheet=\"").append(escape(style.name)).append(if (MaluStyle.isMalu(style)) "\" data-malu>\n" else "\">\n")
                    .append(layered(css)).append("\n</style>\n")
            }
            append("<script id=\"malu-boot\" type=\"application/json\">").append(boot).append("</script>\n")
        }
        val end = buildString {
            append("</head>\n<body>\n<main class=\"board\" data-malu-root>\n")
            for (module in modules) {
                append("<section class=\"module\" id=\"module-").append(escape(module.id)).append("\" data-module=\"")
                    .append(escape(module.name)).append("\"></section>\n")
            }
            append("</main>\n</body>\n</html>\n")
        }
        fun pageBlocks(blocks: List<Block>) = blocks.map { PageSource.PageBlock(it.id, it.name, it.content) }
        return Page(
            start = start,
            middle = middle,
            end = end,
            scripts = files.associateBy { it.path },
            favorites = favorites,
            snapshot = snapshot,
            insets = insets,
            source = PageSource(pageBlocks(styles), pageBlocks(modules), pageBlocks(scripts), language, fontsCss),
            preview = preview,
        )
    }

    fun fontPath(font: FontFile): String = FONT_PATH + font.id + '.' + font.hash.take(16) + '.' + font.format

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
            append(layered(":root{--malu-font:${cssString(family)};font-family:${cssString(family)},system-ui,sans-serif}"))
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
    fun insetsCss(insets: Insets) = layered(
        ":root{--malu-inset-top:${insets.top}px;--malu-inset-right:${insets.right}px;" +
            "--malu-inset-bottom:${insets.bottom}px;--malu-inset-left:${insets.left}px;" +
            "--malu-edge-left:${insets.edgeLeft}px;--malu-edge-right:${insets.edgeRight}px}" +
            "[popover]{--malu-inset-bottom:${insets.bottom - insets.room}px}",
    )

    /**
     * [css] in the layer of the dashboard, which base.css puts below that of a style that came with an answer. Such a style
     * names its layer itself. What has to stand first in a stylesheet stays there.
     */
    private fun layered(css: String): String {
        if (Pieces.OWN_LAYER in css) return css
        val rules = FIRST.find(css)?.value?.length ?: 0
        return css.take(rules) + "@layer malu {\n" + css.drop(rules) + "\n}"
    }

    private val FIRST = Regex("""^(?:\s+|/\*[\s\S]*?\*/|@(?:charset|import|namespace)\b(?:[^;"']++|"[^"]*"|'[^']*')*;)+""", RegexOption.IGNORE_CASE)

    private fun escape(text: String) = text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")

    private val styleEnd = Regex("</style", RegexOption.IGNORE_CASE)

    @Serializable
    private class Boot(
        val states: Map<String, EntityState>,
        val missing: List<String>,
        val modules: List<String>,
        val favorites: List<String>?,
        val focus: Int?,
        val shows: Int?,
    )
}
