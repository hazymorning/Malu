package io.github.hazymorning.malu.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.graph
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.util.attempt

/**
 * The user's own AI app, as Malu has no AI itself and knows none by name. They pick it from the phone's share sheet for their first
 * wish, and from then on each goes right there.
 */
class AiApp(private val app: Context, private val settings: SettingsStore) {
    private val target: ComponentName? get() = settings.settings.value.wishTarget?.let(ComponentName::unflattenFromString)

    @Composable
    fun isPicked(): Boolean {
        val current by settings.settings.collectAsStateWithLifecycle()
        return current.wishTarget != null
    }

    /** Opens the app with [text] in a new chat. False as long as none is picked, or once that one is gone. */
    fun send(text: String): Boolean {
        val sent = target?.let { start(sharing(text).setComponent(it)) } == true
        if (sent) say(R.string.wish_sent) else settings.update { it.copy(wishTarget = null) }
        return sent
    }

    /** Has the user pick the app that [text] goes to, over the screen of [from]. */
    fun pick(from: Context, text: String) {
        val wish = sharing(text).putExtra(Intent.EXTRA_TITLE, from.getString(R.string.wish_label))
        attempt { from.startActivity(Intent.createChooser(wish, null).putExtra(Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER, AiAppPicked.told(app))) }
    }

    internal fun picked(component: ComponentName) {
        settings.update { it.copy(wishTarget = component.flattenToString()) }
        say(R.string.wish_sent)
    }

    /** Brings the app back as its icon on the home screen does, with the chat that is open in it, and says what to do [there]. */
    fun open(@StringRes there: Int?): Boolean {
        val front = target?.let { app.packageManager.getLaunchIntentForPackage(it.packageName) } ?: return false
        return start(front.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)).also { opened -> if (opened && there != null) say(there) }
    }

    private fun sharing(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

    private fun start(intent: Intent): Boolean = attempt { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    /** Over the app that has just opened, where Malu's own notes are out of sight. */
    private fun say(@StringRes text: Int) =
        Toast.makeText(app, Appearance.localized(app, settings.settings.value).getString(text), Toast.LENGTH_LONG).show()
}

/** Hears from the share sheet which app the user has picked. */
class AiAppPicked : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java)?.let(context.graph.ai::picked)
    }

    companion object {
        fun told(context: Context): IntentSender = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AiAppPicked::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        ).intentSender
    }
}

/** The way to the user's AI. */
@Composable
internal fun AiButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) = PrimaryButton(
    stringResource(label),
    onClick,
    modifier.testTag("with-ai"),
    leading = { RowGlyph(Icons.Chat, tint = LocalContentColor.current) },
)
