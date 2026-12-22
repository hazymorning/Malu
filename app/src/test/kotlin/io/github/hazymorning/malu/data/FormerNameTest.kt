package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FormerNameTest {
    private val old = FormerName.NAME
    private val title = old.replaceFirstChar(Char::uppercaseChar)

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theNamesPagesUseGetTheNewName() {
        val before = """
            :root { color: var(--$old-ink); padding-bottom: var(--$old-inset-bottom) }
            html.$old-editing [data-$old-root] #$old-settings { }
            addEventListener("$old-back", () => {});
            window.${old}Native.postMessage(""); chart.${old}Points = [];
            fetch("/_$old/font/a.woff2"); location.href = "https://$old.localhost/";
            localStorage.getItem("$old.favorites"); const refused = error && error.$old; error.$old.code;
        """.trimIndent()
        val after = """
            :root { color: var(--malu-ink); padding-bottom: var(--malu-inset-bottom) }
            html.malu-editing [data-malu-root] #malu-settings { }
            addEventListener("malu-back", () => {});
            window.maluNative.postMessage(""); chart.maluPoints = [];
            fetch("/_malu/font/a.woff2"); location.href = "https://malu.localhost/";
            localStorage.getItem("malu.favorites"); const refused = error && error.malu; error.malu.code;
        """.trimIndent()
        assertEquals(after, FormerName.rename(before))
    }

    @Test
    fun theAppsNameInWordsGetsTheNewName() {
        assertEquals("/*\n * Malu style: cards */", FormerName.rename("/*\n * $title style: cards */"))
        assertEquals("Malu-Stil, des Malus", FormerName.rename("$title-Stil, des ${title}s"))
    }

    @Test
    fun entitiesAndOtherWordsStayAsTheyAre() {
        val text = "sensor.${old}_room light.${old}oral ${old}y \"${old}\" ${title}oral"
        assertSame(text, FormerName.rename(text))
        for (part in MaluStyle.Part.entries) assertSame(part.content, FormerName.rename(part.content))
    }

    private fun write(file: File, text: String): File = file.apply {
        parentFile?.mkdirs()
        writeText(text)
    }

    @Test
    fun anInstallUnderTheFormerNameMovesInWithTheNewNames() {
        val files = folder.newFolder("files")
        val noBackup = folder.newFolder("no_backup")
        val cache = folder.newFolder("cache")
        val block = Block(id = "b", kind = BlockKind.STYLE, name = "$title style", content = "a { color: var(--$old-ink) }")
        write(File(files, "${old}2/library.json"), HaJson.encodeToString(Library.serializer(), Library(listOf(block))))
        write(File(files, "${old}2/fonts/f.woff2"), "font")
        val server = Server(url = "http://192.168.1.20:8123/", name = "Home", lastUrl = "http://192.168.1.20:8123/", homeNetworks = listOf("a"))
        write(File(noBackup, "${old}2/server.json"), HaJson.encodeToString(Server.serializer(), server))
        write(File(noBackup, "${old}2/drafts.json"), """{"b":"a { color: var(--$old-ink) }"}""")
        for (name in listOf("login.bin", "states.json", "catalog.json", "settings.json")) write(File(noBackup, "${old}2/$name"), "{}")
        write(File(cache, "${old}2-http/journal"), "")

        FormerName.moveIn(files, noBackup, cache)

        val shared = File(files, LegacyData.OWN)
        val local = File(noBackup, LegacyData.OWN)
        assertEquals(listOf(FormerName.rename(block)), HaJson.decodeFromString(Library.serializer(), File(shared, "library.json").readText()).blocks)
        assertEquals("font", File(shared, "fonts/f.woff2").readText())
        assertEquals(server.copy(homeNetworks = emptyList()), HaJson.decodeFromString(Server.serializer(), File(local, "server.json").readText()))
        val drafts = HaJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), File(local, "drafts.json").readText())
        assertEquals(mapOf("b" to "a { color: var(--malu-ink) }"), drafts)
        assertEquals(listOf("drafts.json", "server.json", "settings.json"), local.list()?.sorted())
        assertFalse(File(files, "${old}2").exists())
        assertFalse(File(noBackup, "${old}2").exists())
        assertFalse(File(cache, "${old}2-http").exists())
    }

    @Test
    fun anInstallWithoutTheFormerFoldersKeepsEveryHomeConfirmedOnIt() {
        val files = folder.newFolder("files")
        val noBackup = folder.newFolder("no_backup")
        val server = Server(url = "http://192.168.1.20:8123/", homeNetworks = listOf("c"))
        val stored = write(File(noBackup, "${LegacyData.OWN}/server.json"), HaJson.encodeToString(Server.serializer(), server))
        FormerName.moveIn(files, noBackup, folder.newFolder("cache"))
        assertEquals(server, HaJson.decodeFromString(Server.serializer(), stored.readText()))
    }

    @Test
    fun theFilesUnderTheCurrentNameStayAsTheyAreBesideAFormerInstall() {
        val files = folder.newFolder("files")
        val noBackup = folder.newFolder("no_backup")
        val block = Block(id = "b", kind = BlockKind.STYLE, name = "Lemon $title", content = "a { color: var(--$old-ink) }")
        val library = write(File(files, "${LegacyData.OWN}/library.json"), HaJson.encodeToString(Library.serializer(), Library(listOf(block))))
        val login = write(File(noBackup, "${LegacyData.OWN}/login.bin"), "login")
        write(File(files, "${old}2/library.json"), HaJson.encodeToString(Library.serializer(), Library()))
        write(File(noBackup, "${old}2/login.bin"), "former login")

        FormerName.moveIn(files, noBackup, folder.newFolder("cache"))

        assertEquals(listOf(block), HaJson.decodeFromString(Library.serializer(), library.readText()).blocks)
        assertEquals("login", login.readText())
        assertFalse(File(files, "${old}2").exists())
        assertFalse(File(noBackup, "${old}2").exists())
    }

    @Test
    fun aBlockGetsTheNewNameInItsNameAndText() {
        val block = Block(kind = BlockKind.STYLE, name = "$title style", content = "a { color: var(--$old-ink) }")
        val renamed = FormerName.rename(block)
        assertEquals("Malu style", renamed.name)
        assertEquals("a { color: var(--malu-ink) }", renamed.content)
        assertEquals(block.id, renamed.id)
        assertSame(renamed, FormerName.rename(renamed))
    }
}
