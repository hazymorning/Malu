package io.github.hazymorning.malu

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.EntityState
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

    private fun AppGraph.loaded(): StartNotice {
        onboarding.loadExamples()
        waitUntil("the dashboard") { onboarding.startNotice.value != null }
        return onboarding.startNotice.value!!
    }

    @Test
    fun loadingTheMaluDashboardNeedsNoScreenThatWaits() {
        val graph = signedIn(app, Catalog(entities = listOf(EntityState("light.desk", "on"))))
        val mine = graph.library.add(BlockKind.MODULE, "Mine", "<section></section>")
        waitUntil("the catalog") { graph.catalog.catalog.value != null }

        val notice = graph.loaded() as StartNotice.Replaced
        assertEquals("the undo has what was there", listOf(mine.id), notice.former.map(Block::id))
        val library = graph.library.library.value
        assertTrue("what was there is kept, switched off", library[mine.id]?.enabled == false)
        assertTrue(library.blocks.any { it.enabled && "light.desk" in it.content })
    }

    @Test
    fun withoutAnyKnownDeviceItSaysSo() {
        assertEquals(StartNotice.NotBuilt, signedIn(app).loaded())
    }
}
