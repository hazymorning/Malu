package io.github.hazymorning.malu

import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.HaJson
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MigrationTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun checked(server: Server): Server {
        val file = File(folder.root, ServerStore.FILE)
        file.writeText(HaJson.encodeToString(Server.serializer(), server))
        Migration.checkNamedAddresses(folder.root)
        return HaJson.decodeFromString(Server.serializer(), file.readText())
    }

    @Test
    fun anAddressTheServerNamedStaysWhereItsNameIsLocalOrItUsesHttps() {
        val named = Server(url = "http://192.168.1.20:8123/", internalUrl = "http://ha.example.org:8123/", externalUrl = "https://ha.example.org/")
        assertEquals(named.copy(internalUrl = null), checked(named))
        val local = named.copy(internalUrl = "http://homeassistant.local:8123/", externalUrl = "http://[fd00::20]:8123/")
        assertEquals(local, checked(local))
    }

    @Test
    fun addressesTheUserSetStayAsTheyAre() {
        val set = Server(url = "http://ha.example.org:8123/", internalUrl = "http://ha.example.org:8123/", addressesSet = true)
        assertEquals(set, checked(set))
    }
}
