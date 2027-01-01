package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** What the user would like the dashboard to have, in their own words, and what an AI wrote for it so far. */
@Serializable
data class Wish(
    /** Empty for code that came without a wish. */
    val text: String,
    val about: About,
    /** The view in sight as it was made, if the dashboard has views. */
    val view: String? = null,
    /** When it was handed over: a clip from before is no answer to it, and the cards of the answer are named after it. */
    val asked: Long = 0,
    val answer: String? = null,
    /** It came up while the dashboard was edited, which goes on once it is settled. */
    val editing: Boolean = false,
) {
    @Serializable
    sealed interface About {
        @Serializable
        data class Card(val id: String) : About

        /** A new card below the one [after], or else at the end of the view in sight. */
        @Serializable
        data class NewCard(val after: String? = null) : About

        /** Anything on the dashboard, or above all the style or the function of the user's [own]. */
        @Serializable
        data class Dashboard(val own: String? = null) : About
    }
}

/** The wish that waits for its answer or for the user to keep it. */
class WishStore(file: File, scope: CoroutineScope) : Stored<Wish?>(file, Wish.serializer(), null, scope) {
    val wish: StateFlow<Wish?> get() = value

    fun make(wish: Wish) = update { wish }

    fun drop() = update { null }
}
