package io.github.hazymorning.malu.ui.theme

import android.app.Activity
import android.app.Application
import android.app.UiModeManager
import android.content.res.Resources
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.data.Settings
import io.github.hazymorning.malu.data.ThemeChoice
import io.github.hazymorning.malu.signedIn
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboSplashScreen

/** From Android 12 on the system starts the app in the night mode it keeps for it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "notnight", application = Application::class)
class AppearanceTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val kept get() = shadowOf(activity.getSystemService(UiModeManager::class.java)).applicationNightMode

    @Test
    fun theSystemKeepsTheChosenMode() {
        val settings = signedIn(activity.application).settings
        Appearance.setTheme(activity, settings, ThemeChoice.DARK)
        assertEquals(UiModeManager.MODE_NIGHT_YES, kept)
        assertEquals(ThemeChoice.DARK, settings.settings.value.theme)
        Appearance.setTheme(activity, settings, ThemeChoice.SYSTEM)
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, kept)
    }

    @Test
    fun aChoiceFromBeforeIsHandedOverOnce() {
        Appearance.handOver(activity, Settings(theme = ThemeChoice.DARK))
        assertEquals(UiModeManager.MODE_NIGHT_YES, kept)
    }

    @Test
    fun whatTheSystemKnowsIsNotToldAgain() {
        val before = kept
        Appearance.handOver(activity, Settings(theme = ThemeChoice.LIGHT))
        assertEquals(before, kept)
    }

    @Test
    fun theNextSplashIsDarkForADashboardThatIsSoByDayAsWell() {
        val (light, dark) = 0xFFF7F5F1.toInt() to 0xFF1A1918.toInt()
        fun splash(byDay: Int?, atNight: Int?): Int {
            fun Settings.with(page: Int?, dark: Boolean) = withDashboardLook(page?.let { DashboardLook(it) }, dark)
            Appearance.keepSplash(activity, Settings().with(byDay, dark = false).with(atNight, dark = true))
            val theme = (activity.splashScreen as RoboSplashScreen).splashScreenTheme.takeUnless { it == Resources.ID_NULL }
            return activity.obtainStyledAttributes(theme ?: R.style.Theme_Malu, intArrayOf(android.R.attr.windowSplashScreenBackground)).run {
                getColor(0, 0).also { recycle() }
            }
        }
        assertEquals("the phone shows its light mode", light, splash(null, null))
        assertEquals(light, splash(light, dark))
        assertEquals(dark, splash(0xFF000000.toInt(), null))
        assertEquals(dark, splash(dark, dark))
        assertEquals(light, splash(null, light))
    }
}
