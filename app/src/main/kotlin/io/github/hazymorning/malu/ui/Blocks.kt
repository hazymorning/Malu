package io.github.hazymorning.malu.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.Icons

class KindTexts(
    val icon: ImageVector,
    @StringRes val singular: Int,
    @StringRes val plural: Int,
    @StringRes val description: Int,
    @StringRes val empty: Int,
    @StringRes val create: Int,
    /** What the user is asked for a wish from the list; one for a card starts where a card is added. */
    val asking: Asking?,
    @StringRes val defaultName: Int,
    @StringRes val starter: Int,
    @StringRes val placeholder: Int,
)

private val Styles = KindTexts(
    icon = Icons.Palette,
    singular = R.string.kind_style,
    plural = R.string.kind_styles,
    description = R.string.styles_description,
    empty = R.string.styles_empty,
    create = R.string.styles_new,
    asking = Asking.LOOK,
    defaultName = R.string.styles_default_name,
    starter = R.string.styles_starter,
    placeholder = R.string.editor_placeholder_style,
)

private val Modules = KindTexts(
    icon = Icons.Cards,
    singular = R.string.kind_module,
    plural = R.string.kind_modules,
    description = R.string.modules_description,
    empty = R.string.modules_empty,
    create = R.string.card_add,
    asking = null,
    defaultName = R.string.modules_default_name,
    starter = R.string.modules_starter,
    placeholder = R.string.editor_placeholder_module,
)

private val Scripts = KindTexts(
    icon = Icons.Code,
    singular = R.string.kind_script,
    plural = R.string.kind_scripts,
    description = R.string.scripts_description,
    empty = R.string.scripts_empty,
    create = R.string.scripts_new,
    asking = Asking.FUNCTION,
    defaultName = R.string.scripts_default_name,
    starter = R.string.scripts_starter,
    placeholder = R.string.editor_placeholder_script,
)

val BlockKind.texts: KindTexts
    get() = when (this) {
        BlockKind.STYLE -> Styles
        BlockKind.MODULE -> Modules
        BlockKind.SCRIPT -> Scripts
    }

class BlockAction(@StringRes val label: Int, val glyph: ImageVector, val enabled: Boolean = true, val run: () -> Unit)
