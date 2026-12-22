package io.github.hazymorning.malu.ui.onboarding

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.Here
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ha.NetworkFingerprint
import io.github.hazymorning.malu.ui.Question

/** Asks whether the network the phone is on is the server's home, where Malu may use its http address. */
@Composable
fun HomeQuestion(here: Here, onHome: () -> Unit, onDismiss: () -> Unit) {
    val vpn = here.kind == NetworkFingerprint.Kind.VPN
    Question(
        title = stringResource(if (vpn) R.string.home_network_confirm_vpn_title else R.string.home_network_confirm_title),
        yes = stringResource(R.string.home_network_confirm),
        onYes = onHome,
        onNo = onDismiss,
    ) {
        Text(stringResource(if (vpn) R.string.home_network_confirm_vpn_message else R.string.home_network_confirm_message))
        if (!vpn && !here.router) Text(stringResource(R.string.home_network_confirm_plain))
    }
}
