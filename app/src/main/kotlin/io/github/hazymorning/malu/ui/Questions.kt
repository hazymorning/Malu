package io.github.hazymorning.malu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.NetworkFingerprint
import io.github.hazymorning.malu.ha.ServerTrust
import io.github.hazymorning.malu.ui.theme.CodeStyle
import java.security.cert.X509Certificate

/** What it says scrolls, so that large letters never push its end out of sight. */
@Composable
fun Question(
    title: String,
    yes: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    no: String = stringResource(R.string.action_cancel),
    or: Pair<String, () -> Unit>? = null,
    answered: Boolean = true,
    busy: Boolean = false,
    says: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onNo() },
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(Spacing.paragraph), content = says) },
        confirmButton = { QuietButton(yes, onYes, Modifier.testTag("yes"), enabled = answered, busy = busy) },
        dismissButton = {
            QuietButton(no, onNo, enabled = !busy)
            if (or != null) QuietButton(or.first, or.second)
        },
    )
}

@Composable
fun DiscardQuestion(onDiscard: () -> Unit, onKeep: () -> Unit) {
    Question(
        title = stringResource(R.string.discard_title),
        yes = stringResource(R.string.action_discard),
        no = stringResource(R.string.action_keep_editing),
        onYes = onDiscard,
        onNo = onKeep,
    ) {
        Text(stringResource(R.string.discard_message))
    }
}

@Composable
fun NameQuestion(title: String, confirm: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val name = rememberTextFieldState(initial)
    val done = { if (name.text.isNotBlank()) onConfirm(name.text.toString().trim()) }
    Question(title = title, yes = confirm, onYes = done, onNo = onDismiss, answered = name.text.isNotBlank()) {
        Field(
            state = name,
            label = stringResource(R.string.block_name),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { done() },
            modifier = Modifier.testTag("block-name"),
        )
    }
}

@Composable
fun RenameQuestion(library: LibraryStore, block: Block, onDone: () -> Unit) {
    NameQuestion(
        title = stringResource(R.string.action_rename),
        confirm = stringResource(R.string.action_rename),
        initial = block.name,
        onConfirm = { name ->
            onDone()
            library.rename(block.id, name)
        },
        onDismiss = onDone,
    )
}

@Composable
fun CertificateQuestion(host: String, certificate: X509Certificate, onTrust: () -> Unit, onDismiss: () -> Unit) {
    Question(
        title = stringResource(R.string.certificate_title),
        yes = stringResource(R.string.certificate_trust),
        onYes = onTrust,
        onNo = onDismiss,
    ) {
        Text(stringResource(R.string.certificate_message, host))
        Text(ServerTrust.fingerprint(certificate), style = CodeStyle)
    }
}

@Composable
fun HomeQuestion(current: CurrentNetwork, onHome: () -> Unit, onDismiss: () -> Unit) {
    val vpn = current.kind == NetworkFingerprint.Kind.VPN
    Question(
        title = stringResource(if (vpn) R.string.home_network_confirm_vpn_title else R.string.home_network_confirm_title),
        yes = stringResource(R.string.home_network_confirm),
        onYes = onHome,
        onNo = onDismiss,
    ) {
        Text(stringResource(if (vpn) R.string.home_network_confirm_vpn_message else R.string.home_network_confirm_message))
        if (!vpn && !current.hasRouter) Text(stringResource(R.string.home_network_confirm_plain))
    }
}
