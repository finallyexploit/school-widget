package dev.schoolwidget

import java.time.LocalDate
import java.util.Locale

object Fmt {
    val WEEK = arrayOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")
    val WEEK_SHORT = arrayOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
    private val MONTH = arrayOf(
        "ЯНВ", "ФЕВ", "МАР", "АПР", "МАЯ", "ИЮН",
        "ИЮЛ", "АВГ", "СЕН", "ОКТ", "НОЯ", "ДЕК"
    )

    fun hhmm(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
    }

    fun dayShort(date: LocalDate): String = WEEK[date.dayOfWeek.value - 1]

    fun dateShort(date: LocalDate): String =
        "${date.dayOfMonth} ${MONTH[date.monthValue - 1]}"

    fun dayLabel(date: LocalDate): String = dayShort(date) + "\n" + dateShort(date)

    fun duration(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return if (m < 60) "$m мин" else "${m / 60} ч ${m % 60} мин"
    }
}

object Palette {
    private val COLORS = intArrayOf(
        0xFFE5484D.toInt(), // ПН
        0xFFFF9F0A.toInt(), // ВТ
        0xFFFFD60A.toInt(), // СР
        0xFF30D158.toInt(), // ЧТ
        0xFF64D2FF.toInt(), // ПТ
        0xFFBF5AF2.toInt(), // СБ
        0xFFFF6482.toInt(), // ВС
    )

    private val BACKGROUNDS = intArrayOf(
        R.drawable.glass_1,
        R.drawable.glass_2,
        R.drawable.glass_3,
        R.drawable.glass_4,
        R.drawable.glass_5,
        R.drawable.glass_6,
        R.drawable.glass_7,
    )

    fun of(day: Int): Int = COLORS[(day - 1).coerceIn(0, 6)]

    /** Цвет дня, чуть разбавленный белым — чтобы читался на тёмном стекле. */
    fun text(day: Int): Int = blend(of(day), 0xFFFFFFFF.toInt(), 0.28f)

    fun background(day: Int): Int = BACKGROUNDS[(day - 1).coerceIn(0, 6)]

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val f = (from shr shift) and 0xFF
            val t = (to shr shift) and 0xFF
            return Math.round(f + (t - f) * a)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
