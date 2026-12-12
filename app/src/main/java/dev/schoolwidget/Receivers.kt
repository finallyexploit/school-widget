package dev.schoolwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build

class SchoolWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetUi.refreshAll(context)
        Alarms.ensureTick(context)
        Alarms.rescheduleDeparture(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Defaults.seed(context)
        Notify.ensureChannel(context)
        WidgetUi.refreshAll(context)
        Alarms.ensureTick(context)
        Alarms.rescheduleDeparture(context)
        Background.refreshIfStale(context, force = true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Alarms.stopTick(context)
        Alarms.cancelDeparture(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        WidgetUi.refreshAll(context)
    }
}

class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WidgetUi.refreshAll(context)
        Notify.checkWindow(context)
        Notify.checkTransport(context)
        Background.refreshIfStale(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Defaults.seed(context)
        WidgetUi.refreshAll(context)
        Alarms.ensureTick(context)
        Alarms.rescheduleDeparture(context)
        Background.refreshIfStale(context)
    }
}

class DepartureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notify.departure(
            context = context,
            date = intent.getStringExtra("date"),
            departMinute = intent.getIntExtra("depMinute", -1),
            travel = intent.getIntExtra("travel", 0),
            force = intent.getBooleanExtra("force", false)
        )
        Alarms.rescheduleDeparture(context)
    }
}

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val date = intent.getStringExtra("date") ?: return
        val departMinute = intent.getIntExtra("depMinute", -1)
        val travel = intent.getIntExtra("travel", 0)

        val pending = PendingIntent.getBroadcast(
            context,
            4300,
            Intent(context, DepartureReceiver::class.java).apply {
                putExtra("date", date)
                putExtra("depMinute", departMinute)
                putExtra("travel", travel)
                putExtra("force", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val manager = context.getSystemService(AlarmManager::class.java)
        if (manager != null) {
            val at = System.currentTimeMillis() + 5 * 60 * 1000L
            try {
                if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                } else {
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                }
            } catch (t: SecurityException) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
        Notify.cancel(context)
    }
}
