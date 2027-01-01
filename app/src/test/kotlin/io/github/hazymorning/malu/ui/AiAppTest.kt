package io.github.hazymorning.malu.ui

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.MaluApp
import io.github.hazymorning.malu.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.File

/** Installs an app that takes text for its chat. */
internal fun installAi(context: Context, id: String = "some.ai"): ComponentName {
    val packages = shadowOf(context.packageManager)
    fun activity(part: String, action: String, category: String) = ComponentName(id, "$id.$part").also { component ->
        packages.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = id
                name = component.className
                exported = true
                applicationInfo = context.packageManager.getApplicationInfo(id, 0)
            },
        )
        val filter = IntentFilter(action).apply { addCategory(category) }
        if (action == Intent.ACTION_SEND) filter.addDataType("text/plain")
        packages.addIntentFilterForActivity(component, filter)
    }
    packages.installPackage(PackageInfo().apply { packageName = id; applicationInfo = ApplicationInfo().apply { packageName = id; name = id } })
    activity("Home", Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER)
    return activity("Chat", Intent.ACTION_SEND, Intent.CATEGORY_DEFAULT)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MaluApp::class)
class AiAppTest {
    private val app = ApplicationProvider.getApplicationContext<MaluApp>()
    private val ai get() = app.graph.ai

    private fun started(): Intent? = shadowOf(app as Application).nextStartedActivity

    @Test
    fun theUserPicksTheirAppInTheShareSheetOnceAndFromThenOnTextGoesRightToItsChat() {
        val chat = installAi(app)
        assertFalse("none is known", ai.send("Show the tea"))
        ai.pick(Robolectric.buildActivity(Activity::class.java).get(), "Show the tea")
        val sheet = checkNotNull(started())
        assertEquals(Intent.ACTION_CHOOSER, sheet.action)
        assertEquals("Show the tea", sheet.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TEXT))

        checkNotNull(sheet.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER, IntentSender::class.java))
            .sendIntent(app, 0, Intent().putExtra(Intent.EXTRA_CHOSEN_COMPONENT, chat), null, null)
        shadowOf(app.mainLooper).idle()
        assertEquals("with a word on what to do there", app.getString(R.string.wish_sent), ShadowToast.getTextOfLatestToast())
        assertTrue(ai.send("Show the coffee"))
        val sent = checkNotNull(started())
        assertEquals(chat, sent.component)
        assertEquals("Show the coffee", sent.getStringExtra(Intent.EXTRA_TEXT))

        assertTrue(ai.open(there = null))
        val opened = checkNotNull(started())
        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertEquals("as the home screen does, which leaves the chat open", FRONT_DOOR, opened.flags and FRONT_DOOR)
    }

    @Test
    fun anAppThatIsGoneLeavesTheUserToPickAnother() {
        ai.picked(installAi(app))
        shadowOf(app.packageManager).deletePackage("some.ai")
        shadowOf(app as Application).checkActivities(true)
        assertFalse(ai.open(there = null))
        assertFalse(ai.send("Show the tea"))
        assertNull(app.graph.settings.settings.value.wishTarget)
    }

    @Test
    fun noAppIsNamedAnywhere() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertFalse("<package " in manifest)
    }

    private companion object {
        const val FRONT_DOOR = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
    }
}
