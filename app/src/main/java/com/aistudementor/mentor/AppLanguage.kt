package com.aistudementor.mentor

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.aistudementor.BuildConfig
import java.util.Locale

/** AppCompat recreates visible screens; background work uses the same saved language. */
object AppLanguage {
    private const val PREFERENCES = "mentor_language"
    private const val LANGUAGE = "language"
    val supported = listOf("en", "vi")

    // A provider or instrumentation can supply resources from another package. LocaleManager
    // only allows us to read the language of our own application without extra permissions.
    private fun appContext(context: Context): Context =
        if (context.packageName == BuildConfig.APPLICATION_ID) context
        else context.createPackageContext(BuildConfig.APPLICATION_ID, 0)

    private fun preferences(context: Context) = appContext(context).getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val ownContext = appContext(context)
            val locales = ownContext.getSystemService(LocaleManager::class.java).applicationLocales
            // An empty list means the user selected the system language in Android Settings.
            val language = if (locales.isEmpty) ownContext.resources.configuration.locales[0].language else locales[0].language
            return language.takeIf { it in supported } ?: "en"
        }
        return preferences(context).getString(LANGUAGE, "en")?.takeIf { it in supported } ?: "en"
    }

    fun initialize(context: Context) {
        if (Build.VERSION.SDK_INT >= 33) {
            // Android owns persistence on API 33+. Initialize English only on the first launch.
            if (preferences(context).contains(LANGUAGE)) return
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (!locales.isEmpty) {
                preferences(context).edit().putString(LANGUAGE, locales[0].language).apply()
                return
            }
            select(context, "en")
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(current(context)))
        }
    }

    fun select(context: Context, language: String) {
        require(language in supported)
        preferences(context).edit().putString(LANGUAGE, language).apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
    }

    fun localizedContext(context: Context): Context {
        val locale = Locale.forLanguageTag(current(context))
        val ownContext = appContext(context)
        val configuration = Configuration(ownContext.resources.configuration).apply { setLocale(locale) }
        return ownContext.createConfigurationContext(configuration)
    }

    fun getString(context: Context, @StringRes id: Int, vararg args: Any?): String =
        localizedContext(context).getString(id, *args)
}
