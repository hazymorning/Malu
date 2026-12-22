package io.github.hazymorning.malu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.StartNotice
import io.github.hazymorning.malu.ui.settings.withLostFonts

/** Says in [toaster] what came of a dashboard the user chose or loaded. */
@Composable
fun StartNotices(graph: AppGraph, toaster: Toaster, onEdit: () -> Unit) {
    val resources = LocalResources.current
    val notice by graph.onboarding.startNotice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        val told = notice ?: return@LaunchedEffect
        graph.onboarding.noticeShown()
        when (told) {
            StartNotice.Built -> toaster.say(resources.getString(R.string.start_built), resources.getString(R.string.action_edit), onEdit)
            StartNotice.Restored -> toaster.say(resources.getString(R.string.start_restored))
            is StartNotice.Imported ->
                toaster.say(resources.withLostFonts(resources.getQuantityString(R.plurals.import_added, told.count, told.count), told.lostFonts))
            is StartNotice.Replaced -> toaster.say(resources.getString(R.string.examples_done), undo = { graph.library.update { it.copy(blocks = told.former) } })
            StartNotice.NotBuilt -> toaster.say(resources.getString(R.string.examples_failed))
        }
    }
}
