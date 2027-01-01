package io.github.hazymorning.malu.ui.theme

import android.app.Activity
import android.app.LocaleManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.annotation.StyleRes
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.LanguageChoice
import io.github.hazymorning.malu.data.Settings
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.data.ThemeChoice
import java.util.Locale

object Appearance {
    /** What the app sets itself where the system does not keep it: the night mode before Android 12, the language before 13. */
    fun override(base: Configuration, settings: Settings): Configuration = Configuration().apply {
        val night = when (settings.theme) {
            ThemeChoice.LIGHT -> Configuration.UI_MODE_NIGHT_NO
            ThemeChoice.DARK -> Configuration.UI_MODE_NIGHT_YES
            ThemeChoice.SYSTEM -> null
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && night != null) uiMode = (base.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        val tag = settings.language.tag
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && tag != null) setLocale(Locale.forLanguageTag(tag))
    }

    fun localized(context: Context, settings: Settings): Context {
        val tag = settings.language.tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || tag == null) return context
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return context.createConfigurationContext(config)
    }

    fun language(context: Context, settings: Settings): LanguageChoice {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return settings.language
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        val tag = locales?.takeIf { !it.isEmpty }?.get(0)?.language
        return LanguageChoice.entries.firstOrNull { it.tag != null && it.tag == tag } ?: LanguageChoice.SYSTEM
    }

    fun setLanguage(activity: Activity, settings: SettingsStore, choice: LanguageChoice) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                choice.tag?.let(LocaleList::forLanguageTags) ?: LocaleList.getEmptyLocaleList()
        } else {
            settings.update { it.copy(language = choice) }
            activity.recreate()
        }
    }

    fun setTheme(activity: Activity, settings: SettingsStore, choice: ThemeChoice) {
        if (settings.settings.value.theme == choice) return
        settings.update { it.copy(theme = choice) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) keepTheme(activity, choice) else activity.recreate()
    }

    /** Hands the system a choice it does not know yet, as one from before the app left it to keep them. */
    fun handOver(activity: Activity, settings: Settings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || settings.theme == ThemeChoice.SYSTEM) return
        if (activity.resources.configuration.isNightModeActive != (settings.theme == ThemeChoice.DARK)) keepTheme(activity, settings.theme)
    }

    fun isLight(color: Int): Boolean = ColorUtils.calculateLuminance(color) > 0.5

    /** Android draws the next splash before the app runs, by a theme alone, so it hears ahead which one goes with the dashboard. */
    fun keepSplash(activity: Activity, settings: Settings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.splashScreen.setSplashScreenTheme(splashOf(settings))
    }

    /** The app's own theme is light by day and dark at night, and a dashboard mostly is as well. */
    @StyleRes
    private fun splashOf(settings: Settings): Int {
        val (byDay, atNight) = listOf(false, true).map { dark -> settings.dashboardLook(dark)?.top?.let(::isLight) ?: !dark }
        return when {
            byDay && atNight -> R.style.Theme_Malu_Light
            !byDay && !atNight -> R.style.Theme_Malu_Dark
            else -> Resources.ID_NULL
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun keepTheme(context: Context, choice: ThemeChoice) {
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (choice) {
                ThemeChoice.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeChoice.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeChoice.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }
}
