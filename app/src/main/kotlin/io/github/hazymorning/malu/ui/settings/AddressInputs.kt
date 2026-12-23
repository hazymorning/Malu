package io.github.hazymorning.malu.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.text.input.KeyboardType
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.LocalAddress
import io.github.hazymorning.malu.ha.normalizeServerUrl
import io.github.hazymorning.malu.ui.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An address the user types; what is wrong with it shows until the user types on. */
@Stable
internal class AddressInput(val input: TextFieldState) {
    @get:StringRes
    var error by mutableStateOf<Int?>(null)

    val typed: String get() = input.text.trim().toString()
}

/** The fields follow what Home Assistant names, until the user types in them. */
@Stable
internal class AddressInputs(val internal: AddressInput, val external: AddressInput, filled: MutableState<List<String>>) {
    private var filled by filled

    val changed: Boolean get() = listOf(internal.typed, external.typed) != filled

    fun updateUnlessChanged(given: List<String>) {
        if (!changed && given != filled) fill(given)
    }

    private fun fill(addresses: List<String>) {
        internal.input.setTextAndPlaceCursorAtEnd(addresses[0])
        external.input.setTextAndPlaceCursorAtEnd(addresses[1])
        filled = addresses
    }

    suspend fun save(servers: ServerStore): Boolean {
        // The user may type on while the network looks the local address up.
        val typedLocal = internal.typed
        val typedOutside = external.typed
        val local = normalizeServerUrl(typedLocal)
        val outside = normalizeServerUrl(typedOutside)
        internal.error = when {
            typedLocal.isEmpty() && typedOutside.isEmpty() -> R.string.address_required
            typedLocal.isNotEmpty() && local == null -> R.string.address_invalid
            local != null && !withContext(Dispatchers.IO) { LocalAddress.allowed(local) } -> R.string.address_insecure
            else -> null
        }
        external.error = when {
            typedOutside.isNotEmpty() && outside == null -> R.string.address_invalid
            outside != null && !outside.isHttps -> R.string.address_external_https
            else -> null
        }
        if (internal.error != null || external.error != null) return false
        // The address used to sign in becomes one of these two, so that every address is the user's choice.
        val main = local ?: outside ?: return false
        servers.update {
            it?.copy(
                url = main.toString(),
                internalUrl = local?.toString(),
                externalUrl = outside?.toString(),
                lastUrl = null,
                addressesSet = true,
            )
        }
        fill(listOf(local, outside).map { it?.toString().orEmpty() })
        return true
    }
}

@Composable
internal fun rememberAddressInputs(server: Server?): AddressInputs {
    val given = listOf(server?.internalUrl.orEmpty(), server?.externalUrl.orEmpty())
    val filled = rememberSaveable { mutableStateOf(given) }
    val internal = rememberTextFieldState(given[0])
    val external = rememberTextFieldState(given[1])
    val addresses = remember { AddressInputs(AddressInput(internal), AddressInput(external), filled) }
    LaunchedEffect(given) { addresses.updateUnlessChanged(given) }
    return addresses
}

@Composable
internal fun AddressField(address: AddressInput, @StringRes label: Int, @StringRes placeholder: Int, hint: String? = null) {
    LaunchedEffect(address) { snapshotFlow { address.input.text.toString() }.collect { address.error = null } }
    Field(
        state = address.input,
        label = stringResource(label),
        placeholder = stringResource(placeholder),
        error = address.error?.let { stringResource(it) },
        hint = hint,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
    )
}
