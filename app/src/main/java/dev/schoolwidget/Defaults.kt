package dev.schoolwidget

import android.content.Context

/** Нейтральные настройки по умолчанию: без адресов и личных данных. */
object Defaults {
    private const val SEEDED = "seeded_v1"

    fun seed(context: Context) {
        val prefs = Prefs.sp(context)
        if (prefs.getBoolean(SEEDED, false)) return
        prefs.edit()
            .putString(Prefs.TRANSPORT, "walk")
            .putInt(Prefs.PREP_MINUTES, 5)
            .putInt(Prefs.LEAD_MINUTES, 10)
            .putInt(Prefs.TRANSPORT_LEAD, 15)
            .putInt(Prefs.TRAVEL_MINUTES, 20)
            .putBoolean(SEEDED, true)
            .apply()
    }
}
