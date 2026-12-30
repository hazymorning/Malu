package io.github.hazymorning.malu

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.HaJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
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

    @Test
    fun thePicturesOfTheDashboardGoAndAllElseStays() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val local = File(app.noBackupFilesDir, LegacyData.OWN)
        val pictures = File(local, "start").apply { mkdirs() }.also { File(it, "day.png").writeText("picture") }
        File(local, "version.json").writeText("1")
        val other = File(app.filesDir, "other").apply { writeText("other") }
        Migration.run(app)
        assertFalse(pictures.exists())
        assertTrue(other.exists())
        assertEquals("2", File(local, "version.json").readText())
    }
}
