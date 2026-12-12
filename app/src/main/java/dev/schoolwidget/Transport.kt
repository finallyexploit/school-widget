package dev.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import kotlin.math.ceil
import kotlin.math.max

data class TrStop(val name: String, val lat: Double, val lon: Double)

data class TrLeg(val stops: List<TrStop>, val trips: List<IntArray>) {
    /** Название конечной — по нему показываем направление. */
    val terminal: String get() = stops.lastOrNull()?.name ?: ""
}

data class TrRoute(
    val id: String,
    val short: String,
    val name: String,
    val kind: String,
    val legs: List<TrLeg>
)

data class TrPick(
    val routeId: String,
    val short: String,
    val kind: String,
    val leg: Int,
    val stop: Int,
    val stopName: String,
    val interval: Int,
    val anchor: Int
)

data class TrArrival(val title: String, val minutes: Int, val atMinute: Int)

data class StopOption(
    val routeId: String,
    val short: String,
    val kind: String,
    val leg: Int,
    val stopIndex: Int,
    val stopName: String,
    val terminal: String,
    val minutes: Int?
)

data class NearbyStop(
    val name: String,
    val lat: Double,
    val lon: Double,
    val distanceM: Int,
    val options: List<StopOption>
)

/** Готовый вариант «как доехать»: пешком до остановки, ожидание, поездка, пешком до цели. */
data class TripPlan(
    val short: String,
    val kind: String,
    val routeName: String,
    val boardStop: String,
    val alightStop: String,
    val terminal: String,
    val departMinute: Int,
    val arriveMinute: Int,
    val walkToStop: Int,
    val walkFromStop: Int,
    val rideMinute: Int,
    val totalMinute: Int,
    val waitMinute: Int
) {
    val leaveHomeMinute: Int get() = departMinute - walkToStop
}

object TransportRepo {
    private const val KEY = "transport_picks"

    @Volatile
    private var cached: List<TrRoute>? = null

    fun catalog(context: Context): List<TrRoute> {
        cached?.let { return it }
        val routes = ArrayList<TrRoute>()
        try {
            val raw = context.assets.open("transport.json").bufferedReader().use { it.readText() }
            val array = JSONObject(raw).optJSONArray("routes") ?: JSONArray()
            for (i in 0 until array.length()) {
                val route = array.getJSONObject(i)
                val legsJson = route.optJSONArray("legs") ?: JSONArray()
                val legs = ArrayList<TrLeg>()
                for (l in 0 until legsJson.length()) {
                    val legJson = legsJson.getJSONObject(l)
                    val stopsJson = legJson.getJSONArray("stops")
                    val stops = ArrayList<TrStop>(stopsJson.length())
                    for (s in 0 until stopsJson.length()) {
                        val stop = stopsJson.getJSONObject(s)
                        stops.add(
                            TrStop(
                                name = stop.getString("n"),
                                lat = stop.optDouble("lat", 0.0),
                                lon = stop.optDouble("lon", 0.0)
                            )
                        )
                    }
                    val tripsJson = legJson.getJSONArray("trips")
                    val trips = ArrayList<IntArray>(tripsJson.length())
                    for (t in 0 until tripsJson.length()) {
                        val tripJson = tripsJson.getJSONArray(t)
                        val times = IntArray(tripJson.length())
                        for (k in 0 until tripJson.length()) times[k] = tripJson.getInt(k)
                        trips.add(times)
                    }
                    legs.add(TrLeg(stops, trips))
                }
                routes.add(
                    TrRoute(
                        id = route.getString("id"),
                        short = route.getString("short"),
                        name = route.optString("name", ""),
                        kind = route.optString("kind", "trolleybus"),
                        legs = legs
                    )
                )
            }
        } catch (_: Throwable) {
        }
        cached = routes
        return routes
    }

    fun picks(context: Context): List<TrPick> {
        val raw = Prefs.sp(context).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val out = ArrayList<TrPick>()
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                out.add(
                    TrPick(
                        routeId = o.optString("r", ""),
                        short = o.optString("s", ""),
                        kind = o.optString("k", "trolleybus"),
                        leg = o.optInt("l", 0),
                        stop = o.optInt("i", 0),
                        stopName = o.optString("n", ""),
                        interval = o.optInt("iv", 0),
                        anchor = o.optInt("a", 0)
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun save(context: Context, picks: List<TrPick>) {
        val array = JSONArray()
        picks.forEach { p ->
            array.put(
                JSONObject()
                    .put("r", p.routeId)
                    .put("s", p.short)
                    .put("k", p.kind)
                    .put("l", p.leg)
                    .put("i", p.stop)
                    .put("n", p.stopName)
                    .put("iv", p.interval)
                    .put("a", p.anchor)
            )
        }
        Prefs.sp(context).edit().putString(KEY, array.toString()).apply()
        WidgetUi.refreshAll(context)
    }

    fun title(context: Context, kind: String, short: String): String {
        val prefix = if (kind == "bus") R.string.tr_bus else R.string.tr_trolley
        return context.getString(prefix) + " " + short
    }

    fun title(context: Context, pick: TrPick): String = title(context, pick.kind, pick.short)

    fun route(context: Context, id: String): TrRoute? = catalog(context).firstOrNull { it.id == id }

    fun walkMinutes(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Int {
        val km = Travel.haversineKm(GeoPoint(fromLat, fromLon), GeoPoint(toLat, toLon)) * 1.35
        return max(1, ceil(km / 4.7 * 60.0).toInt())
    }

    private fun nextTripAt(leg: TrLeg, stopIndex: Int, afterMinute: Int): Int? {
        var best: Int? = null
        for (trip in leg.trips) {
            val time = trip.getOrNull(stopIndex) ?: 0
            if (time > 0 && time >= afterMinute && (best == null || time < best!!)) best = time
        }
        return best
    }

    fun nextArrival(context: Context, pick: TrPick, now: LocalDateTime): TrArrival? {
        val minute = now.hour * 60 + now.minute
        if (pick.routeId.isNotEmpty()) {
            val route = catalog(context).firstOrNull { it.id == pick.routeId } ?: return null
            val leg = route.legs.getOrNull(pick.leg) ?: return null
            val next = nextTripAt(leg, pick.stop, minute) ?: return null
            return TrArrival(title(context, pick), next - minute, next)
        }
        val interval = pick.interval.coerceIn(1, 240)
        val anchor = pick.anchor.coerceIn(0, 1439)
        if (minute < anchor) return TrArrival(title(context, pick), anchor - minute, anchor)
        val next = anchor + ((minute - anchor) / interval + 1) * interval
        if (next > 1439) return null
        return TrArrival(title(context, pick), next - minute, next)
    }

    fun arrivals(context: Context, now: LocalDateTime = LocalDateTime.now()): List<TrArrival> =
        picks(context).mapNotNull { nextArrival(context, it, now) }.sortedBy { it.minutes }

    /** Ближайшие остановки с указанием направления и ближайшего рейса. */
    fun nearby(
        context: Context,
        lat: Double,
        lon: Double,
        now: LocalDateTime,
        limit: Int = 10
    ): List<NearbyStop> {
        val minute = now.hour * 60 + now.minute
        val groups = LinkedHashMap<String, MutableList<StopOption>>()
        catalog(context).forEach { route ->
            route.legs.forEachIndexed { legIndex, leg ->
                leg.stops.forEachIndexed { stopIndex, stop ->
                    if (stop.lat == 0.0 && stop.lon == 0.0) return@forEachIndexed
                    val key = "${stop.name}|${Math.round(stop.lat * 1e4)}|${Math.round(stop.lon * 1e4)}"
                    val next = nextTripAt(leg, stopIndex, minute)
                    groups.getOrPut(key) { ArrayList() }.add(
                        StopOption(
                            routeId = route.id,
                            short = route.short,
                            kind = route.kind,
                            leg = legIndex,
                            stopIndex = stopIndex,
                            stopName = stop.name,
                            terminal = leg.terminal,
                            minutes = next?.minus(minute)
                        )
                    )
                }
            }
        }
        return groups.values.map { options ->
            val first = options.first()
            val stop = findStop(context, first) ?: return@map null
            NearbyStop(
                name = first.stopName,
                lat = stop.lat,
                lon = stop.lon,
                distanceM = (Travel.haversineKm(GeoPoint(lat, lon), GeoPoint(stop.lat, stop.lon)) * 1000).toInt(),
                options = options.sortedWith(compareBy({ it.minutes ?: Int.MAX_VALUE }, { it.short }))
            )
        }.filterNotNull()
            .distinctBy { it.name + "|" + it.distanceM / 70 }
            .sortedBy { it.distanceM }
            .take(limit)
    }

    private fun findStop(context: Context, option: StopOption): TrStop? =
        catalog(context).firstOrNull { it.id == option.routeId }
            ?.legs?.getOrNull(option.leg)
            ?.stops?.getOrNull(option.stopIndex)

    /** Планировщик: как доехать от точки A до B на сейчас. */
    fun plan(
        context: Context,
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        now: LocalDateTime,
        maxWalkMeters: Int = 1400,
        limit: Int = 3
    ): List<TripPlan> {
        val minute = now.hour * 60 + now.minute
        val plans = ArrayList<TripPlan>()

        catalog(context).forEach { route ->
            route.legs.forEach { leg ->
                val boards = leg.stops.mapIndexedNotNull { index, stop ->
                    if (stop.lat == 0.0 && stop.lon == 0.0) return@mapIndexedNotNull null
                    val meters = (Travel.haversineKm(GeoPoint(fromLat, fromLon), GeoPoint(stop.lat, stop.lon)) * 1000).toInt()
                    if (meters > maxWalkMeters) null else index to meters
                }
                val alights = leg.stops.mapIndexedNotNull { index, stop ->
                    if (stop.lat == 0.0 && stop.lon == 0.0) return@mapIndexedNotNull null
                    val meters = (Travel.haversineKm(GeoPoint(toLat, toLon), GeoPoint(stop.lat, stop.lon)) * 1000).toInt()
                    if (meters > maxWalkMeters) null else index to meters
                }
                if (boards.isEmpty() || alights.isEmpty()) return@forEach

                for ((boardIndex, boardMeters) in boards) {
                    val walkTo = max(1, ceil(boardMeters * 1.35 / 1000.0 / 4.7 * 60.0).toInt())
                    val earliest = minute + walkTo
                    for ((alightIndex, alightMeters) in alights) {
                        if (alightIndex <= boardIndex) continue
                        val walkFrom = max(1, ceil(alightMeters * 1.35 / 1000.0 / 4.7 * 60.0).toInt())
                        var bestDepart = 0
                        var bestArrive = 0
                        for (trip in leg.trips) {
                            val depart = trip.getOrNull(boardIndex) ?: 0
                            val arrive = trip.getOrNull(alightIndex) ?: 0
                            if (depart <= 0 || arrive <= depart) continue
                            if (depart < earliest) continue
                            if (bestDepart == 0 || depart < bestDepart) {
                                bestDepart = depart
                                bestArrive = arrive
                            }
                        }
                        if (bestDepart == 0) continue
                        val ride = bestArrive - bestDepart
                        plans.add(
                            TripPlan(
                                short = route.short,
                                kind = route.kind,
                                routeName = route.name,
                                boardStop = leg.stops[boardIndex].name,
                                alightStop = leg.stops[alightIndex].name,
                                terminal = leg.terminal,
                                departMinute = bestDepart,
                                arriveMinute = bestArrive,
                                walkToStop = walkTo,
                                walkFromStop = walkFrom,
                                rideMinute = ride,
                                totalMinute = (bestDepart - minute) + ride + walkFrom,
                                waitMinute = bestDepart - minute - walkTo
                            )
                        )
                    }
                }
            }
        }

        return plans
            .sortedWith(compareBy({ it.totalMinute }, { it.walkToStop }))
            .distinctBy { it.short + "|" + it.departMinute + "|" + it.boardStop }
            .take(limit)
    }
}
