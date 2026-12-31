package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

enum class LanguageChoice(val tag: String?) { SYSTEM(null), ENGLISH("en"), GERMAN("de") }

@Serializable
data class Settings(
    /** How the dashboard starts was chosen, once after the first login. */
    val examplesCreated: Boolean = false,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val language: LanguageChoice = LanguageChoice.SYSTEM,
    val dashboardFont: String? = null,
    /** The looks the dashboard declared last, light and dark, so that the screens above it match from the start. */
    val dashboardLooks: List<DashboardLook> = emptyList(),
    /** Whether the app asks GitHub for a newer version once at each start. */
    val lookForUpdates: Boolean = true,
    /** The app that wishes go to, by its package: empty for the share sheet, and null until the user has chosen among several. */
    val aiApp: String? = null,
) {
    fun dashboardLook(dark: Boolean): DashboardLook? = dashboardLooks.firstOrNull { it.dark == dark }

    fun withDashboardLook(look: DashboardLook?, dark: Boolean): Settings {
        val looks = dashboardLooks.filter { it.dark != dark } + listOfNotNull(look?.copy(dark = dark))
        return copy(dashboardLooks = looks.sortedBy { it.dark })
    }
}

@Serializable
data class DashboardLook(
    val page: Int? = null,
    /** What lies behind the status bar, where the page begins with another color there. */
    val strip: Int? = null,
    val surface: Int? = null,
    val raised: Int? = null,
    val ink: Int? = null,
    val inkMuted: Int? = null,
    val radius: Float? = null,
    val dark: Boolean = false,
) {
    val top: Int? get() = strip ?: page
}

class SettingsStore(file: File, scope: CoroutineScope) : Stored<Settings>(file, Settings.serializer(), Settings(), scope) {
    val settings: StateFlow<Settings> get() = value
}
