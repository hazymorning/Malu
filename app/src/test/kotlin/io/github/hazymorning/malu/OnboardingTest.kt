package io.github.hazymorning.malu

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ui.signedIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OnboardingTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lamp = EntityState(entityId = "light.desk", state = "on")

    @Test
    fun loadingTheMaluDashboardNeedsNoScreenThatWaits() = runBlocking {
        val graph = signedIn(app, Catalog(entities = listOf(lamp)))
        withTimeout(WAIT) { graph.ready.first { it } }
        val mine = graph.library.add(BlockKind.MODULE, "Mine", "<section></section>")
        withTimeout(WAIT) { graph.catalog.catalog.first { it != null } }

        graph.onboarding.loadExamples()
        val notice = withTimeout(WAIT) { graph.onboarding.startNotice.first { it != null } } as StartNotice.Replaced
        assertEquals("the undo has what was there", listOf(mine.id), notice.former.map(Block::id))
        val library = graph.library.library.value
        assertTrue("what was there is kept, switched off", library[mine.id]?.enabled == false)
        assertTrue(library.blocks.any { it.enabled && "light.desk" in it.content })
    }

    @Test
    fun withoutAnyKnownDeviceItSaysSo() = runBlocking {
        val graph = signedIn(app)
        withTimeout(WAIT) { graph.ready.first { it } }
        graph.onboarding.loadExamples()
        assertEquals(StartNotice.NotBuilt, withTimeout(WAIT) { graph.onboarding.startNotice.first { it != null } })
    }

    private companion object {
        const val WAIT = 20_000L
    }
}
