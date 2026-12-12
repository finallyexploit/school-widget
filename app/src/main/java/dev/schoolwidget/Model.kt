package dev.schoolwidget

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WidgetModel(
    val time: String,
    val day: String,
    val date: String,
    val status: String,
    val timing: String,
    val note: String,
    val weather: String,
    val accent: Int,
    val background: Int,
    val scene: Int,
    val done: Int,
    val current: Boolean,
    val upcoming: Int,
    val lessonBlocks: List<Pair<Int, Int>>,
    val nowMinute: Int,
    val transportMain: String,
    val transportSub: String,
    val transportUrgent: Boolean
)

object ModelBuilder {

    /** Дорога с учётом погоды: базовая оценка + поправка на дождь/снег. */
    fun routeMinutes(context: Context): Int {
        val base = Prefs.travel(context)
        val penalty = WeatherStore.get(context)?.penaltyMinutes() ?: 0
        return base + penalty
    }

    fun build(context: Context, now: LocalDateTime = LocalDateTime.now()): WidgetModel {
        val ctx = Lang.ui(context)
        val date = now.toLocalDate()
        val lessons = Schedule.forDay(ctx, date.dayOfWeek.value)
        val minute = now.hour * 60 + now.minute
        val travel = routeMinutes(ctx)
        val prep = Prefs.prep(ctx)
        val departure = if (lessons.isEmpty()) -1 else lessons.first().start - prep - travel
        val weather = WeatherStore.get(ctx)
        val arrivals = TransportRepo.arrivals(ctx, now)

        return WidgetModel(
            time = Fmt.hhmm(minute),
            day = S.dayShort(ctx, date.dayOfWeek.value).uppercase(ctx.resources.configuration.locales[0]),
            date = dateLabel(ctx, date),
            status = statusLine(ctx, lessons, minute),
            timing = timingLine(ctx, date, lessons, minute, departure, travel, prep),
            note = noteLine(ctx, date, lessons),
            weather = weather?.summary(ctx) ?: "",
            accent = Palette.text(date.dayOfWeek.value),
            background = Palette.background(date.dayOfWeek.value),
            scene = weather?.sceneRes() ?: 0,
            done = lessons.count { minute >= it.end },
            current = lessons.any { minute >= it.start && minute < it.end },
            upcoming = lessons.count { minute < it.start },
            lessonBlocks = lessons.map { it.start to it.end },
            nowMinute = minute,
            transportMain = arrivals.getOrNull(0)?.let {
                it.title + " \u00B7 " + S.duration(ctx, it.minutes)
            } ?: "",
            transportSub = arrivals.getOrNull(1)?.let {
                it.title + " \u00B7 " + S.duration(ctx, it.minutes)
            } ?: "",
            transportUrgent = (arrivals.getOrNull(0)?.minutes ?: 99) <= 3
        )
    }

    private fun dateLabel(context: Context, date: LocalDate): String {
        val locale = context.resources.configuration.locales[0]
        val text = date.format(DateTimeFormatter.ofPattern("d MMM", locale))
        return text.uppercase(locale).replace(".", "")
    }

    private fun noteLine(context: Context, date: LocalDate, lessons: List<Lesson>): String {
        if (lessons.isNotEmpty()) return ""
        val next = nextSchoolDay(context, date) ?: return ""
        val count = Schedule.forDay(context, next.date.dayOfWeek.value).size
        return context.getString(
            R.string.note_next_day,
            S.dayShort(context, next.date.dayOfWeek.value),
            count
        )
    }

    private fun statusLine(context: Context, lessons: List<Lesson>, minute: Int): String {
        if (lessons.isEmpty()) return context.getString(R.string.st_none)
        val current = lessons.firstOrNull { minute >= it.start && minute < it.end }
        if (current != null) {
            val subject = current.subject.ifBlank { context.getString(R.string.st_lesson) }
            return context.getString(R.string.st_lesson_now, subject)
        }
        val next = lessons.firstOrNull { it.start > minute }
        val previous = lessons.lastOrNull { it.end <= minute }
        return when {
            next != null && previous != null -> context.getString(R.string.st_break, next.start - minute)
            next != null -> context.getString(R.string.st_before, next.start - minute)
            previous != null -> context.getString(R.string.st_over)
            else -> context.getString(R.string.st_none)
        }
    }

    private fun timingLine(
        context: Context,
        date: LocalDate,
        lessons: List<Lesson>,
        minute: Int,
        departure: Int,
        travel: Int,
        prep: Int
    ): String {
        if (lessons.isEmpty()) {
            val next = nextSchoolDay(context, date) ?: return context.getString(R.string.tm_no_schedule)
            return exitOn(context, date, next, prep, travel)
        }

        val current = lessons.firstOrNull { minute >= it.start && minute < it.end }
        if (current != null) {
            return context.getString(
                R.string.tm_until,
                Fmt.hhmm(current.end),
                S.duration(context, current.end - minute)
            )
        }

        val next = lessons.firstOrNull { it.start > minute }
        val previous = lessons.lastOrNull { it.end <= minute }

        if (next != null && previous != null) {
            return context.getString(R.string.tm_bell, Fmt.hhmm(next.start))
        }
        if (next != null) {
            return if (minute < departure) {
                context.getString(
                    R.string.tm_exit,
                    Fmt.hhmm(departure),
                    S.duration(context, departure - minute)
                )
            } else {
                context.getString(R.string.tm_soon, S.duration(context, next.start - minute))
            }
        }

        val nextDay = nextSchoolDay(context, date) ?: return context.getString(R.string.tm_all_done)
        return exitOn(context, date, nextDay, prep, travel)
    }

    private fun exitOn(context: Context, today: LocalDate, next: NextDay, prep: Int, travel: Int): String {
        val exit = Fmt.hhmm(next.start - prep - travel)
        return if (next.date == today.plusDays(1)) {
            context.getString(R.string.tm_tomorrow, exit)
        } else {
            context.getString(R.string.tm_weekday, S.dayShort(context, next.date.dayOfWeek.value), exit)
        }
    }

    data class NextDay(val date: LocalDate, val start: Int)

    fun nextSchoolDay(context: Context, from: LocalDate): NextDay? {
        for (offset in 1..7) {
            val date = from.plusDays(offset.toLong())
            val lessons = Schedule.forDay(context, date.dayOfWeek.value)
            if (lessons.isNotEmpty()) {
                return NextDay(date, lessons.first().start)
            }
        }
        return null
    }
}
