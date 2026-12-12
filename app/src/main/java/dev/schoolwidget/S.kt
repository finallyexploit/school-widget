package dev.schoolwidget

import android.content.Context

/** Локализованные тексты, которые нужны и приложению, и виджету. */
object S {
    private val DAY_FULL = intArrayOf(
        R.string.day_monday,
        R.string.day_tuesday,
        R.string.day_wednesday,
        R.string.day_thursday,
        R.string.day_friday,
        R.string.day_saturday,
        R.string.day_sunday,
    )

    private val DAY_SHORT = intArrayOf(
        R.string.week_short_mon,
        R.string.week_short_tue,
        R.string.week_short_wed,
        R.string.week_short_thu,
        R.string.week_short_fri,
        R.string.week_short_sat,
        R.string.week_short_sun,
    )

    fun dayFull(context: Context, day: Int): String =
        context.getString(DAY_FULL[(day - 1).coerceIn(0, 6)])

    fun dayShort(context: Context, day: Int): String =
        context.getString(DAY_SHORT[(day - 1).coerceIn(0, 6)])

    fun duration(context: Context, minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return if (m < 60) context.getString(R.string.tr_min, m)
        else context.getString(R.string.duration_hm, m / 60, m % 60)
    }
}
