package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.web.Passing
import io.github.hazymorning.malu.web.readPassing
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartPictureTest {
    private val night = PictureKey(night = true, width = 1080, height = 2400, density = 420, fontScale = 1f, language = "de-DE")
    private val day = night.copy(night = false)

    @Test
    fun aPictureFitsOnlyTheWindowAndConfigurationItWasTakenWith() {
        val names = listOf(night.name(page = "2a"))
        assertEquals(night.name("2a"), matching(names, night))
        assertNull(matching(names, day))
        assertNull(matching(names, night.copy(width = 1440)))
        assertNull(matching(names, night.copy(density = 480)))
        assertNull(matching(names, night.copy(fontScale = 1.15f)))
        assertNull(matching(names, night.copy(language = "en-US")))
    }

    @Test
    fun aPictureFitsWhicheverPageItShows() {
        assertEquals(night.name("f00d"), matching(listOf(night.name("f00d")), night))
    }

    @Test
    fun anotherPageLeavesNoPictureOfTheFormer() {
        val names = listOf(night.name("1"), day.name("1"), day.name("2"), night.name("2") + ".part", night.name("12"))
        assertEquals(listOf(night.name("1"), day.name("1"), night.name("2") + ".part", night.name("12")), otherPages(names, "2"))
        assertEquals(emptyList<String>(), otherPages(listOf(night.name("e1"), day.name("e1")), "e1"))
    }

    @Test
    fun aNewPictureReplacesOnlyTheOthersOfItsNightMode() {
        val kept = night.name("3")
        val names = listOf(kept, night.copy(width = 1440).name("3"), day.name("3"), "$kept.part")
        assertEquals(listOf(night.copy(width = 1440).name("3"), "$kept.part"), superseded(names, kept))
    }

    @Test
    fun whatIsOverByTheNextStartIsLeftOut() {
        val file = File.createTempFile("start", null)
        val now = System.currentTimeMillis()
        val areas = listOf(
            Passing(RectF(0f, 0f, 20f, 20f), color = Color.BLUE, until = now - 1),
            Passing(RectF(20f, 0f, 40f, 20f), color = Color.BLUE, until = now + 60_000),
        )
        writePicture(file, createBitmap(60, 20).apply { eraseColor(Color.RED) }, areas)
        val picture = readPicture(file)!!
        assertEquals(listOf(true, false, false), listOf(10, 30, 50).map { x -> Color.blue(picture[x, 10]) > 200 })
        assertEquals(listOf(false, true, true), listOf(10, 30, 50).map { x -> Color.red(picture[x, 10]) > 200 })
    }

    @Test
    fun aPageTellsUntilWhenPartsOfItHoldInPixelsOfItsOwn() {
        val told = """{"boxes":[{"left":10,"top":20.5,"right":30,"bottom":40,"color":"#336699","until":1700000000000.5},
            {"left":10,"top":20,"right":30,"bottom":40,"color":null,"until":1},{"left":"wide"},7]}"""
        val read = readPassing(HaJson.parseToJsonElement(told).jsonObject, density = 2f, left = 100, top = 0)
        assertEquals(listOf(Passing(RectF(120f, 41f, 160f, 80f), 0xFF336699.toInt(), 1_700_000_000_000)), read)
    }
}
