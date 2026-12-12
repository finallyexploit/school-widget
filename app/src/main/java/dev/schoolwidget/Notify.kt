package dev.schoolwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDateTime

object Notify {
    const val CHANNEL = "departure"
    const val CHANNEL_TRANSPORT = "transport"
    const val ID = 4101
    const val ID_TRANSPORT = 4102

    fun ensureChannel(context: Context) {
        val ctx = Lang.ui(context)
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            ctx.getString(R.string.channel_departure),
            NotificationManager.IMPORTANCE_HIGH
        )
        channel.description = ctx.getString(R.string.channel_departure_desc)
        channel.enableVibration(true)
        manager.createNotificationChannel(channel)
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun departure(
        context: Context,
        date: String?,
        departMinute: Int,
        travel: Int,
        force: Boolean = false
    ) {
        if (date == null || departMinute < 0) return
        if (!canPost(context)) return
        val ctx = Lang.ui(context)
        ensureChannel(context)

        val prefs = Prefs.sp(context)
        val key = "$date#$departMinute"
        if (!force && prefs.getString(Prefs.LAST_NOTIFIED, null) == key) return
        prefs.edit().putString(Prefs.LAST_NOTIFIED, key).apply()

        val parts = ArrayList<String>()
        parts.add(ctx.getString(R.string.notif_exit_at, Fmt.hhmm(departMinute)))
        parts.add(ctx.getString(Prefs.modeLabelRes(ctx)) + " " + ctx.getString(R.string.tr_min, travel))
        val hint = WeatherStore.get(ctx)?.hintRes()
        if (hint != null) parts.add(ctx.getString(hint))
        val text = parts.joinToString(" \u00B7 ")

        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze = PendingIntent.getBroadcast(
            context,
            7,
            Intent(context, SnoozeReceiver::class.java).apply {
                putExtra("date", date)
                putExtra("depMinute", departMinute)
                putExtra("travel", travel)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(ctx.getString(R.string.notif_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_HIGH)
            .addAction(0, ctx.getString(R.string.notif_snooze), snooze)
            .build()

        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        manager.notify(ID, notification)
    }

    /** Страховка: если точный будильник не сработал, ловим окно на минутном тике. */
    fun checkWindow(context: Context) {
        if (!canPost(context)) return
        val now = LocalDateTime.now()
        val next = Alarms.todayDeparture(context, now.toLocalDate()) ?: return
        val notifyAt = next.at.minusMinutes(next.lead.toLong())
        if (now >= notifyAt && now.isBefore(next.at)) {
            departure(context, now.toLocalDate().toString(), next.departMinute, next.travel)
        }
    }

    private fun ensureTransportChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_TRANSPORT) != null) return
        val channel = NotificationChannel(
            CHANNEL_TRANSPORT,
            context.getString(R.string.tr_notif_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        channel.description = context.getString(R.string.tr_notif_channel_desc)
        manager.createNotificationChannel(channel)
    }

    /** Раз в минуту: если выбранный транспорт подходит к остановке — предупредить. */
    fun checkTransport(context: Context) {
        if (!canPost(context)) return
        val ctx = Lang.ui(context)
        val now = LocalDateTime.now()
        val picks = TransportRepo.picks(ctx)
        if (picks.isEmpty()) return
        val lead = Prefs.transportLead(ctx)

        val lines = ArrayList<String>()
        val keys = ArrayList<String>()
        picks.forEach { pick ->
            val arrival = TransportRepo.nextArrival(ctx, pick, now) ?: return@forEach
            if (arrival.minutes > lead) return@forEach
            lines.add(
                ctx.getString(
                    R.string.tr_notif_text,
                    arrival.title,
                    Fmt.hhmm(arrival.atMinute),
                    S.duration(ctx, arrival.minutes)
                )
            )
            keys.add(arrival.title + "@" + arrival.atMinute)

            val route = TransportRepo.route(ctx, pick.routeId)
            val stop = route?.legs?.getOrNull(pick.leg)?.stops?.getOrNull(pick.stop)
            val home = Travel.storedHome(ctx)
            if (stop != null && home != null && stop.lat != 0.0) {
                val walk = TransportRepo.walkMinutes(home.lat, home.lon, stop.lat, stop.lon)
                lines.add(
                    ctx.getString(
                        R.string.tr_notif_leave,
                        Fmt.hhmm(arrival.atMinute - walk),
                        S.duration(ctx, walk)
                    )
                )
            }
        }
        if (lines.isEmpty()) return

        val key = now.toLocalDate().toString() + "|" + keys.joinToString("|")
        val prefs = Prefs.sp(context)
        if (prefs.getString(Prefs.TRANSPORT_NOTIFIED, null) == key) return
        prefs.edit().putString(Prefs.TRANSPORT_NOTIFIED, key).apply()

        ensureTransportChannel(ctx)
        val text = lines.joinToString(" \u00B7 ")
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(ctx, CHANNEL_TRANSPORT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(ctx.getString(R.string.tr_notif_title))
            .setContentText(lines.first())
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        context.getSystemService(NotificationManager::class.java)?.notify(ID_TRANSPORT, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
}
