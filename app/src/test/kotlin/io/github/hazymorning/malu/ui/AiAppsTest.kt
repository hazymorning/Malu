package io.github.hazymorning.malu.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.waitUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

internal fun aiApp(id: String, name: String = id) = AiApp(id, name, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap())

/** An app that is called [name] on the home screen and, as long as it [takesText], takes that in its chat and for a note. */
internal fun installAi(context: Context, id: String, name: String, takesText: Boolean = true) {
    val packages = shadowOf(context.packageManager)
    fun activity(part: String, title: String, action: String, category: String) {
        val component = ComponentName(id, "$id.$part")
        packages.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = id
                this.name = component.className
                nonLocalizedLabel = title
                exported = true
                applicationInfo = context.packageManager.getApplicationInfo(id, 0)
            },
        )
        val filter = IntentFilter(action).apply { addCategory(category) }
        if (action == Intent.ACTION_SEND) filter.addDataType("text/plain")
        packages.addIntentFilterForActivity(component, filter)
    }
    packages.installPackage(PackageInfo().apply { packageName = id; applicationInfo = ApplicationInfo().apply { packageName = id; this.name = id } })
    activity("Home", name, Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER)
    if (!takesText) return
    activity("Note", "New note", Intent.ACTION_SEND, Intent.CATEGORY_DEFAULT)
    activity("Chat", name, Intent.ACTION_SEND, Intent.CATEGORY_DEFAULT)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AiAppsTest {
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val ai by lazy { AiApps(app, SettingsStore(File(folder.root, "settings.json"), scope), scope) }

    @Test
    fun theOnlyAppIsTakenAndAmongSeveralTheUserHasTheChoice() {
        val (one, two) = aiApp("one") to aiApp("two")
        assertNull(AiChoice(emptyList(), null).app)
        assertEquals("without any, it is up to the share sheet", AiApps.OTHER, AiChoice(emptyList(), null).id)
        assertEquals(one, AiChoice(listOf(one), null).app)
        assertNull("of two, nobody has said which", AiChoice(listOf(one, two), null).id)
        assertEquals(two, AiChoice(listOf(one, two), "two").app)
        assertNull(AiChoice(listOf(one), AiApps.OTHER).app)
        assertEquals("an app that is gone leaves the choice to the rest", one, AiChoice(listOf(one), "two").app)
    }

    private fun installed(count: Int): List<AiApp> {
        ai.look()
        waitUntil("the apps") { ai.installed.value.size == count }
        return ai.installed.value
    }

    @Test
    fun anAppIsCalledAsOnTheHomeScreenAndGetsTheTextInItsChat() {
        installAi(app, "some.other.app", "Other")
        installAi(app, AiApps.KNOWN[1], "Talk")
        val talk = installed(1).single()
        assertEquals("Talk", talk.name)
        assertTrue(ai.share(talk, "Show the tea"))
        val sent = shadowOf(app).nextStartedActivity
        assertEquals("of several places for a text, the chat", ComponentName(talk.id, "${talk.id}.Chat"), sent.component)
        assertEquals("Show the tea", sent.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(ai.open(talk))
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertEquals("as the home screen does, which leaves the chat open", FRONT_DOOR, opened.flags and FRONT_DOOR)
    }

    @Test
    fun anAppThatTakesNoTextOrIsGoneSaysSo() {
        installAi(app, AiApps.KNOWN[0], "Quiet", takesText = false)
        val quiet = installed(1).single()
        assertFalse(ai.share(quiet, "Show the tea"))
        assertTrue(ai.open(quiet))
        shadowOf(app.packageManager).deletePackage(quiet.id)
        assertFalse(ai.open(quiet))
        installed(0)
    }

    @Test
    fun androidShowsMaluEveryAppThatItKnows() {
        val named = Regex("""<package android:name="([^"]+)"""").findAll(File("src/main/AndroidManifest.xml").readText()).map { it.groupValues[1] }.toList()
        assertEquals(AiApps.KNOWN, named)
    }

    private companion object {
        const val FRONT_DOOR = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
    }
}
