package io.github.hazymorning.malu

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.util.sha256
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StartTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun theFirstDashboardAfterAnUpdateHasTheNewParts() = runBlocking {
        val part = MaluStyle.Part.CORE
        val earlier = "// Malu script: core. An earlier one."
        val kept = Block(kind = BlockKind.SCRIPT, name = "Malu", content = earlier, part = part.key, base = earlier.sha256())
        File(app.filesDir, LegacyData.OWN).apply { mkdirs() }.resolve("library.json")
            .writeText(HaJson.encodeToString(Library.serializer(), Library(listOf(kept))))
        val graph = AppGraph(app)
        // Unconfined, this looks at the parts in the very moment the dashboard may be built.
        val first = async(Dispatchers.Unconfined) {
            graph.ready.first { it }
            graph.library.library.value.blocks.single().content
        }
        graph.load()
        assertEquals(part.content, withTimeout(20_000) { first.await() })
        graph.end()
    }
}
