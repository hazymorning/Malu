package io.github.hazymorning.malu.ui.onboarding

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ha.ServerTrust
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.theme.CodeStyle
import java.security.cert.X509Certificate

/** Asks whether to trust the server's own [certificate] at [host], by the fingerprint the server shows too. */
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
