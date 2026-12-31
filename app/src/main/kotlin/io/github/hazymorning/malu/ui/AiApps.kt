package io.github.hazymorning.malu.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** An app with an AI in it, called and drawn as on the user's home screen. */
@Immutable
class AiApp(val id: String, val name: String, val icon: ImageBitmap)

/** The AI apps on this phone, as Malu has no AI itself. A wish goes to the only one, or to the one that the user chose. */
class AiApps(private val context: Context, val settings: SettingsStore, private val scope: CoroutineScope) {
    private val packages: PackageManager get() = context.packageManager

    val installed: StateFlow<List<AiApp>>
        field = MutableStateFlow(emptyList())

    /** Null where it is up to the share sheet, or the user has yet to choose. */
    val app: AiApp? get() = AiChoice(installed.value, settings.settings.value.aiApp).app

    /** Reading names and icons takes a moment, so it goes on beside everything else, and icons are drawn once. */
    fun look() {
        scope.launch {
            val former = installed.value.associateBy { it.id }
            installed.value = KNOWN.mapNotNull { id ->
                val front = packages.getLaunchIntentForPackage(id)?.let { packages.resolveActivity(it, 0) } ?: return@mapNotNull null
                val name = front.loadLabel(packages).toString()
                val size = (Sizes.glyph.value * context.resources.displayMetrics.density).roundToInt()
                former[id]?.takeIf { it.name == name } ?: AiApp(id, name, front.loadIcon(packages).toBitmap(size, size).asImageBitmap())
            }
        }
    }

    fun choose(id: String) = settings.update { it.copy(aiApp = id) }

    /** Opens [app] with [text] in a new chat. False for one that takes no text, which has to come from the clipboard then. */
    fun share(app: AiApp, text: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val takers = packages.queryIntentActivities(Intent(send).setPackage(app.id), 0).filter { it.activityInfo.exported }
        // Of several, such as one for a new note, the chat is the one that is called like the app.
        val chat = takers.firstOrNull { it.loadLabel(packages).toString() == app.name } ?: takers.firstOrNull() ?: return false
        return start(send.setClassName(app.id, chat.activityInfo.name))
    }

    /** Brings [app] back as the user left it, as its icon on the home screen does, with the chat that is open in it. */
    fun open(app: AiApp): Boolean =
        packages.getLaunchIntentForPackage(app.id)?.let { start(it.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)) } == true

    private fun start(intent: Intent): Boolean = attempt { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    companion object {
        /** In place of an app's id: the user picks one from the share sheet each time. */
        const val OTHER = ""

        /** The same as in the manifest. */
        internal val KNOWN = listOf(
            "com.anthropic.claude", "com.openai.chatgpt", "com.google.android.apps.bard", "ai.mistral.chat",
            "ai.perplexity.app.android", "com.deepseek.chat", "ai.x.grok", "ai.qwenlm.chat.android", "com.moonshot.kimichat",
        )
    }
}

/** Which of the [installed] apps a wish goes to, by what the user has [chosen] so far. */
@Immutable
class AiChoice(val installed: List<AiApp>, private val chosen: String?) {
    val app: AiApp? = if (chosen == AiApps.OTHER) null else installed.firstOrNull { it.id == chosen } ?: installed.singleOrNull()

    /** Which one it is, by its id; null as long as the user has to say. */
    val id: String? = app?.id ?: AiApps.OTHER.takeIf { installed.isEmpty() || chosen == AiApps.OTHER }

    /** [text] with what to call the AI in it, for some words of the language in a form [by] of its own. */
    @Composable
    fun text(@StringRes text: Int, by: Boolean = false): String =
        stringResource(text, app?.name ?: stringResource(if (by) R.string.wish_ai_by else R.string.wish_ai))
}

@Composable
fun rememberAiChoice(ai: AiApps): AiChoice {
    val installed by ai.installed.collectAsStateWithLifecycle()
    val settings by ai.settings.settings.collectAsStateWithLifecycle()
    return AiChoice(installed, settings.aiApp)
}

/** Which app a wish goes to: asked once where the phone has several, and whenever the user taps the icon in the field. */
@Composable
internal fun AiSheet(choice: AiChoice, onChoose: (String) -> Unit, onDismiss: () -> Unit) = ChoiceSheet(
    title = stringResource(R.string.wish_which),
    options = choice.installed.map { it.id to it.name } + (AiApps.OTHER to stringResource(R.string.wish_which_other)),
    selected = choice.id,
    onChoose = onChoose,
    onDismiss = onDismiss,
    leading = { id -> AiIcon(choice.installed.firstOrNull { it.id == id }) },
)

@Composable
internal fun AiIcon(app: AiApp?) =
    if (app == null) RowGlyph(Icons.Share) else Image(app.icon, contentDescription = null, modifier = Modifier.size(Sizes.glyph))
