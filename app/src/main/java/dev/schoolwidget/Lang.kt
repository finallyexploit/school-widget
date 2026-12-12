package dev.schoolwidget

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object Lang {
    const val KEY = "app_lang"
    const val SYSTEM = "system"

    fun code(context: Context): String = Prefs.sp(context).getString(KEY, "uk") ?: "uk"

    fun localized(base: Context): Context {
        val code = code(base)
        if (code == SYSTEM) return base
        val locale = Locale(code)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    fun set(context: Context, code: String) {
        Prefs.sp(context).edit().putString(KEY, code).apply()
    }

    /** Контекст с нужной локалью для виджета и уведомлений (они живут вне Activity). */
    fun ui(context: Context): Context = localized(context)
}
