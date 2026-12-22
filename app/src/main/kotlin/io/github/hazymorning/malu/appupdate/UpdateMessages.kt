package io.github.hazymorning.malu.appupdate

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph

@Composable
fun UpdateMessages(graph: AppGraph, host: SnackbarHostState) {
    val updates = graph.updates
    val resources = LocalResources.current
    val pending by updates.messages.collectAsStateWithLifecycle()
    val message = pending.firstOrNull() ?: return
    LaunchedEffect(message, host) {
        val action = message.action
        val result = host.showSnackbar(resources.getString(message.text, message.version), action?.let { resources.getString(it.label) })
        updates.seen(message)
        if (result == SnackbarResult.ActionPerformed) action?.run?.invoke()
    }
}
