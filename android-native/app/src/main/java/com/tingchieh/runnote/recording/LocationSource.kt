package com.tingchieh.runnote.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Device facts the recorder needs; one read per call, nothing cached. */
interface DeviceLocationStatus {
    fun hasFineLocation(): Boolean
    fun hasCoarseLocation(): Boolean
    fun hasNotificationPermission(): Boolean
    fun isLocationEnabled(): Boolean
    /** Battery saver is set to stop GPS while the screen is off. */
    fun gpsLimitedByBatterySaver(): Boolean
}

interface LocationSource {
    /** Starts GPS updates; returns false when the provider or permission is unavailable. */
    fun start(onFix: (LocationFix, Long) -> Unit): Boolean
    fun stop()
}

/**
 * Plain [LocationManager] GPS: no Google Play services dependency, works on devices without them,
 * and the emulator's mock location (`adb emu geo fix`) feeds it directly.
 */
class PlatformLocationSource(context: Context) : LocationSource, DeviceLocationStatus {
    private val appContext = context.applicationContext
    private val manager: LocationManager? = appContext.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null

    override fun hasFineLocation(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    override fun hasCoarseLocation(): Boolean = granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    override fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(Manifest.permission.POST_NOTIFICATIONS)

    override fun isLocationEnabled(): Boolean {
        val lm = manager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm) &&
            runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    }

    override fun gpsLimitedByBatterySaver(): Boolean {
        val power = appContext.getSystemService(PowerManager::class.java) ?: return false
        if (!power.isPowerSaveMode) return false
        return when (power.locationPowerSaveMode) {
            PowerManager.LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF,
            PowerManager.LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF,
            PowerManager.LOCATION_MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF,
            -> true
            else -> false
        }
    }

    @SuppressLint("MissingPermission") // Checked right before the request.
    override fun start(onFix: (LocationFix, Long) -> Unit): Boolean {
        val lm = manager ?: return false
        if (!hasFineLocation()) return false
        stop()
        val callback = FixListener { location -> onFix(location.toFix(), location.elapsedMs()) }
        return try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, UPDATE_INTERVAL_MS, 0f, callback, Looper.getMainLooper())
            listener = callback
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    override fun stop() {
        val callback = listener ?: return
        listener = null
        runCatching { manager?.removeUpdates(callback) }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun Location.toFix() = LocationFix(
        latitude = latitude,
        longitude = longitude,
        timeMs = time,
        accuracyM = if (hasAccuracy()) accuracy else null,
        altitudeM = if (hasAltitude()) altitude else null,
    )

    private fun Location.elapsedMs(): Long =
        elapsedRealtimeNanos.takeIf { it > 0 }?.div(1_000_000) ?: android.os.SystemClock.elapsedRealtime()

    companion object {
        const val UPDATE_INTERVAL_MS = 1_000L
    }
}

/**
 * A listener that implements every [LocationListener] method. Before API 30 only
 * onLocationChanged had a body: a SAM-converted lambda crashes with AbstractMethodError
 * when the user switches location off while it is registered (seen on the API 29 emulator).
 * Provider on/off is read from [DeviceLocationStatus.isLocationEnabled] on each tick instead.
 */
internal class FixListener(private val onLocation: (Location) -> Unit) : LocationListener {
    override fun onLocationChanged(location: Location) = onLocation(location)

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) = Unit

    @Deprecated("Deprecated in API 29; still called on API 29")
    @Suppress("DEPRECATION")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
}
