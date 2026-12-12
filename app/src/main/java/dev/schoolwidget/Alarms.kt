package dev.schoolwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object Alarms {
    private const val REQ_TICK = 4201
    private const val REQ_DEPART = 4202
    const val ACTION_TICK = "dev.schoolwidget.TICK"
    const val ACTION_DEPARTURE = "dev.schoolwidget.DEPARTURE"

    data class Departure(
        val date: LocalDate,
        val at: LocalDateTime,
        val departMinute: Int,
        val travel: Int,
        val lead: Int
    )

    private fun tickPending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQ_TICK,
        Intent(context, TickReceiver::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun ensureTick(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = tickPending(context)
        manager.cancel(pending)
        manager.setInexactRepeating(
            AlarmManager.RTC,
            System.currentTimeMillis() + 2_000L,
            60_000L,
            pending
        )
    }

    fun stopTick(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.cancel(tickPending(context))
    }

    private fun departurePending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQ_DEPART,
        Intent(context, DepartureReceiver::class.java).setAction(ACTION_DEPARTURE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun todayDeparture(context: Context, date: LocalDate = LocalDate.now()): Departure? {
        val lessons = Schedule.forDay(context, date.dayOfWeek.value)
        if (lessons.isEmpty()) return null
        val travel = ModelBuilder.routeMinutes(context)
        val prep = Prefs.prep(context)
        val lead = Prefs.lead(context)
        val departMinute = lessons.first().start - prep - travel
        if (departMinute < 0 || departMinute > 1439) return null
        return Departure(
            date = date,
            at = date.atTime(departMinute / 60, departMinute % 60),
            departMinute = departMinute,
            travel = travel,
            lead = lead
        )
    }

    fun nextDeparture(context: Context, from: LocalDateTime = LocalDateTime.now()): Departure? {
        for (offset in 0..8) {
            val date = from.toLocalDate().plusDays(offset.toLong())
            val departure = todayDeparture(context, date) ?: continue
            if (departure.at.isAfter(from)) return departure
        }
        return null
    }

    fun rescheduleDeparture(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = departurePending(context)
        manager.cancel(pending)

        val departure = nextDeparture(context) ?: return
        val notifyAt = departure.at.minusMinutes(departure.lead.toLong())
        var millis = notifyAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        if (millis < now) millis = now + 3_000L

        val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
        try {
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            }
        } catch (t: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    fun cancelDeparture(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.cancel(departurePending(context))
    }
}
