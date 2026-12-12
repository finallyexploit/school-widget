package dev.schoolwidget

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val FILE = "school_widget"

    const val HOME_ADDRESS = "home_address"
    const val SCHOOL_ADDRESS = "school_address"
    const val HOME_QUERY = "home_query"
    const val SCHOOL_QUERY = "school_query"
    const val HOME_LAT = "home_lat"
    const val HOME_LON = "home_lon"
    const val SCHOOL_LAT = "school_lat"
    const val SCHOOL_LON = "school_lon"
    const val TRANSPORT = "transport"
    const val PREP_MINUTES = "prep_minutes"
    const val LEAD_MINUTES = "lead_minutes"
    const val SCHEDULE = "schedule_json"
    const val TRAVEL_MINUTES = "travel_minutes"
    const val WEATHER_JSON = "weather_json"
    const val WEATHER_TS = "weather_ts"
    const val LAST_NOTIFIED = "last_notified"
    const val TRANSPORT_NOTIFIED = "transport_notified"
    const val TRANSPORT_LEAD = "transport_lead"

    fun sp(context: Context): SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun prep(context: Context): Int = sp(context).getInt(PREP_MINUTES, 7).coerceIn(0, 120)

    fun lead(context: Context): Int = sp(context).getInt(LEAD_MINUTES, 10).coerceIn(0, 180)

    fun transport(context: Context): String = sp(context).getString(TRANSPORT, "walk") ?: "walk"

    fun modeLabelRes(context: Context): Int = when (transport(context)) {
        "bike" -> R.string.mode_bike
        "car" -> R.string.mode_car
        "transit" -> R.string.mode_transit
        else -> R.string.mode_walk
    }

    fun travel(context: Context): Int = sp(context).getInt(TRAVEL_MINUTES, 20).coerceIn(0, 300)

    fun transportLead(context: Context): Int = sp(context).getInt(TRANSPORT_LEAD, 15).coerceIn(1, 60)
}
