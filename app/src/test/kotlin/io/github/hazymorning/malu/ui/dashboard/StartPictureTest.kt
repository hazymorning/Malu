package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.set
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class StartPictureTest {
    private val night = PictureKey(night = true, width = 1080, height = 2400, density = 420, fontScale = 1f, language = "de-DE")
    private val day = night.copy(night = false)

    @Test
    fun aPictureShowsWhereCardsLieButNothingAsFineAsText() {
        // Two dp a pixel: strokes 5 dp wide like those of the largest letters, over a card that is on.
        val copy = createBitmap(180, 400)
        for (x in 0 until copy.width) for (y in 0 until copy.height) {
            copy[x, y] = if (y < 200 && x * 2 / 5 % 2 == 0) Color.BLACK else Color.WHITE
        }
        val shown = smoothed(blurred(copy))
        val strokes = (20 until shown.width - 20).map { Color.red(shown[it, shown.height / 4]) }
        assertTrue("a trace of them is left: $strokes", strokes.max() - strokes.min() < 50)
        assertEquals(Color.WHITE, shown[shown.width / 2, shown.height * 3 / 4])
    }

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
}
