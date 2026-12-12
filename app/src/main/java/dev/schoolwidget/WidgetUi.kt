package dev.schoolwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

object WidgetUi {

    fun render(context: Context, model: WidgetModel): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_school)
        views.setImageViewResource(R.id.bg, model.background)
        if (model.scene != 0) {
            views.setImageViewResource(R.id.wx, model.scene)
            views.setViewVisibility(R.id.wx, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.wx, View.GONE)
        }
        views.setTextViewText(R.id.time, model.time)
        views.setTextViewText(R.id.day, model.day)
        views.setTextViewText(R.id.date, model.date)
        views.setTextViewText(R.id.status, model.status)
        views.setTextViewText(R.id.depart, model.timing)
        views.setTextViewText(R.id.note, model.note)
        views.setViewVisibility(R.id.note, if (model.note.isBlank()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.weather, model.weather)
        views.setTextColor(R.id.day, model.accent)
        views.setImageViewBitmap(
            R.id.strip,
            Timeline.lessons(model.lessonBlocks, model.nowMinute, model.accent)
        )

        if (model.transportMain.isNotEmpty()) {
            views.setTextViewText(R.id.tr_main, model.transportMain)
            views.setTextColor(R.id.tr_main, if (model.transportUrgent) model.accent else 0xFFFFFFFF.toInt())
            views.setViewVisibility(R.id.tr_main, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.tr_main, View.GONE)
        }
        if (model.transportSub.isNotEmpty()) {
            views.setTextViewText(R.id.tr_sub, model.transportSub)
            views.setViewVisibility(R.id.tr_sub, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.tr_sub, View.GONE)
        }

        val launch = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.root, launch)
        return views
    }

    fun refreshAll(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val ids = manager.getAppWidgetIds(ComponentName(app, SchoolWidget::class.java))
        if (ids.isEmpty()) return
        val views = render(app, ModelBuilder.build(app))
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}
