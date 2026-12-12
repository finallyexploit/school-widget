package dev.schoolwidget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Одноразовое определение геопозиции: получили координаты — и всё, трекинг не нужен. */
object Locator {

    fun hasPermission(context: Context): Boolean {
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        var best: Location? = null
        for (provider in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )) {
            val location = try {
                manager.getLastKnownLocation(provider)
            } catch (t: Throwable) {
                null
            } ?: continue
            if (best == null || location.time > best!!.time) best = location
        }
        return best
    }

    fun request(context: Context, callback: (Location?) -> Unit) {
        if (!hasPermission(context)) {
            callback(null)
            return
        }
        val manager = context.getSystemService(LocationManager::class.java)
        if (manager == null) {
            callback(null)
            return
        }
        val cached = lastKnown(context)
        if (cached != null && System.currentTimeMillis() - cached.time < 5 * 60 * 1000L) {
            callback(cached)
            return
        }

        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> {
                callback(cached)
                return
            }
        }

        val handler = Handler(Looper.getMainLooper())
        var finished = false
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (finished) return
                finished = true
                manager.removeUpdates(this)
                handler.removeCallbacksAndMessages(null)
                callback(location)
            }

            override fun onProviderDisabled(provider: String) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        try {
            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (t: SecurityException) {
            callback(cached)
            return
        }

        handler.postDelayed({
            if (!finished) {
                finished = true
                manager.removeUpdates(listener)
                callback(cached)
            }
        }, 12_000L)
    }
}
