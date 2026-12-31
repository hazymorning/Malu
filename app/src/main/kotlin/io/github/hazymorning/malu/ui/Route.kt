package io.github.hazymorning.malu.ui

import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.cards.CardKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Route {
    @Serializable
    data object Settings : Route

    @Serializable
    data object Backup : Route

    @Serializable
    data class Blocks(val kind: BlockKind) : Route

    @Serializable
    data class Editor(val id: String, val find: String? = null) : Route

    @Serializable
    data class AddCard(val kind: CardKind, val after: String? = null, val view: String? = null) : Route

    @Serializable
    data object Connection : Route

    @Serializable
    data object Fonts : Route

    @Serializable
    data object Licences : Route

    @Serializable
    data class Login(val url: String? = null) : Route

    val key: String get() = Json.encodeToString(this)
}
