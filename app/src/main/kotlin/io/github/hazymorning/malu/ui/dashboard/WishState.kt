package io.github.hazymorning.malu.ui.dashboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Resources
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Answered
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.WishMessage
import io.github.hazymorning.malu.content.answered
import io.github.hazymorning.malu.content.holdsCode
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.Rooms
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.copyToClipboard
import io.github.hazymorning.malu.ui.plainProblemText
import io.github.hazymorning.malu.ui.shareText
import io.github.hazymorning.malu.ui.stringOf
import io.github.hazymorning.malu.web.EntityRefs
import io.github.hazymorning.malu.web.PageProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A wish on its way. It goes right into the user's AI app, and what they copy there is the answer once they are back, each new
 * copy in the place of the last one.
 */
@Stable
internal class WishState(
    private val graph: AppGraph,
    private val context: Context,
    private val resources: Resources,
    private val toaster: Toaster,
    private val scope: CoroutineScope,
) {
    private val label = resources.getString(R.string.wish_label)
    private val texts = Cards.Texts(context)
    private val message by lazy { WishMessage(context) }
    private var seen = 0L

    private var checked: Answered? = null

    /** What the answer names but the home does not have. */
    private var lacks by mutableStateOf(emptyList<String>())
    private val reported = mutableStateListOf<String>()

    /** What does not work in the preview, as the AI gets to read it. */
    val troubles: List<String> get() = (lacks + reported).distinct()

    fun send(wish: Wish) {
        if (holdsCode(wish.text)) return take(wish.copy(text = "", asked = System.currentTimeMillis()), wish.text)
        scope.launch {
            val rooms = withTimeoutOrNull(ROOMS_WAIT) { HomeReads.rooms(graph.connection) } ?: Rooms.NONE
            val text = withContext(Dispatchers.Default) {
                message.text(wish, graph.library.library.value, graph.catalog.catalog.value, rooms, graph.fonts.fonts.value)
            }
            if (!copy(text)) return@launch
            // The clipboard's own clock tells what is copied after this.
            graph.wishes.make(wish.copy(asked = clipboard()?.primaryClipDescription?.timestamp ?: System.currentTimeMillis()))
            val app = graph.ai.app
            when {
                app != null && graph.ai.share(app, text) -> Unit
                app != null && graph.ai.open(app) -> sayThere(R.string.wish_copied)
                else -> shareText(context, label, text)
            }
        }
    }

    /** Over the app that has just opened, where Malu's own notes are out of sight. */
    private fun sayThere(@StringRes text: Int) = Toast.makeText(context, resources.getString(text), Toast.LENGTH_LONG).show()

    /** The way back to the chat, with what does not work in the preview copied for it, as no other app can write there. */
    fun openChat() {
        val troubled = troubles.isNotEmpty()
        val text = listOf(resources.getString(R.string.wish_trouble_start), troubles.joinToString("\n") { "- $it" }, resources.getString(R.string.wish_trouble_end))
        if (troubled && !copy(text.joinToString("\n\n"))) return
        val opened = graph.ai.app?.let(graph.ai::open) == true
        when {
            !troubled -> Unit
            opened -> sayThere(R.string.wish_trouble_copied)
            else -> toaster.say(R.string.wish_trouble_copied)
        }
    }

    private fun copy(text: String): Boolean =
        copyToClipboard(context, label, text, sensitive = true).also { copied -> if (!copied) toaster.say(R.string.copy_failed) }

    /** Reads the clipboard once for each copy, and only one made after the wish went out. */
    fun look(wish: Wish) {
        val clip = clipboard()?.primaryClipDescription ?: return
        if (clip.timestamp <= maxOf(wish.asked, seen) || clip.isOwn() || !clip.hasMimeType("text/*")) return
        seen = clip.timestamp
        copied()?.let { take(wish, it) }
    }

    fun paste(wish: Wish) {
        take(wish, copied()?.takeUnless { clipboard()?.primaryClipDescription?.isOwn() == true }.orEmpty())
    }

    private fun clipboard(): ClipboardManager? = context.getSystemService(ClipboardManager::class.java)

    private fun copied(): String? = clipboard()?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()

    private fun ClipDescription.isOwn() = label == this@WishState.label

    private fun take(wish: Wish, answer: String) {
        scope.launch {
            val next = wish.copy(answer = answer)
            val holds = withContext(Dispatchers.Default) { !message.isOne(answer) && graph.library.library.value.answered(next, texts) != null }
            if (holds) graph.wishes.make(next) else toaster.say(R.string.wish_no_answer)
        }
    }

    /** A second tap, while the bar still shows, finds the wish gone. */
    fun keep(wish: Wish) {
        if (graph.wishes.wish.value != wish) return
        val undo = graph.library.change { it.answered(wish, texts)?.library ?: it }
        graph.wishes.drop()
        toaster.say(R.string.wish_kept, undo = undo)
    }

    fun drop(wish: Wish) {
        if (graph.wishes.wish.value != wish) return
        graph.wishes.drop()
        if (wish.answer != null) toaster.say(R.string.wish_dropped, undo = { graph.wishes.make(wish) })
    }

    /** Looks for devices and actions in what is new in [answered] that the home does not have, which its page may never come to. */
    suspend fun check(answered: Answered?, library: Library, catalog: Catalog?) {
        if (answered !== checked) reported.clear()
        checked = answered
        lacks = if (answered == null || catalog == null) emptyList() else withContext(Dispatchers.Default) {
            val code = answered.library.blocks.filter { it.enabled && it.content != library[it.id]?.content }.joinToString("\n") { it.content }
            EntityRefs.unknownEntities(code, catalog).map { resources.getString(R.string.problem_entity, it) } +
                EntityRefs.unknownActions(code, catalog).map { resources.getString(R.string.problem_action, it) }
        }
    }

    fun report(problem: PageProblem) {
        reported += plainProblemText(problem, resources::stringOf)
    }

    fun reportStopping() {
        reported += resources.getString(R.string.page_stopping_title)
    }
}

@Composable
internal fun rememberWishState(graph: AppGraph, toaster: Toaster): WishState {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    return remember(context, resources) { WishState(graph, context, resources, toaster, scope) }
}

/** Looks for an answer whenever the user comes back to the dashboard, as other apps' copies are out of reach until then. */
@Composable
internal fun LookForAnswer(state: WishState, wish: Wish?, covered: Boolean) {
    val inFront = LocalWindowInfo.current.isWindowFocused && !covered
    LaunchedEffect(inFront, wish?.asked) { if (inFront && wish != null) state.look(wish) }
}

private const val ROOMS_WAIT = 1_500L
