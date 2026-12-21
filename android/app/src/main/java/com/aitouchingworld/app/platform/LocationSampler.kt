package com.aitouchingworld.app.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.aitouchingworld.app.domain.LocationInfo
import com.aitouchingworld.app.domain.LocationLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

class LocationSampler(context: Context) {
    private val appContext = context.applicationContext
    private val manager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /** Immediately returns the best available fix or an explanatory unavailable [LocationInfo]. */
    fun bestAvailable(): LocationInfo {
        if (!hasPermission()) return unavailable("未授予定位权限")
        val location = bestLastKnown() ?: return unavailable("定位不可用：暂无可用位置")
        return toInfo(location, geocode(location))
    }

    /**
     * Waits up to [waitMs] for a fresh fix from enabled providers; falls back to the most recent
     * last-known fix. Never throws: failures become an unavailable [LocationInfo] with a reason.
     */
    suspend fun sample(waitMs: Long): LocationInfo {
        if (!hasPermission()) return unavailable("未授予定位权限")
        val last = bestLastKnown()
        val fresh = runCatching {
            withTimeoutOrNull(waitMs.coerceIn(1_000L, 8_000L)) { awaitFreshLocation() }
        }.getOrNull()
        val location = fresh ?: last ?: return unavailable("定位不可用：未获取到有效位置")
        val address = withContext(Dispatchers.IO) { geocode(location) }
        return toInfo(location, address)
    }

    private fun unavailable(note: String): LocationInfo = LocationInfo(available = false, note = note)

    private fun bestLastKnown(): Location? {
        if (!hasPermission()) return null
        val locationManager = manager ?: return null
        val providers = LinkedHashSet<String>()
        runCatching { providers.addAll(locationManager.getProviders(true)) }
        providers.add(LocationManager.GPS_PROVIDER)
        providers.add(LocationManager.NETWORK_PROVIDER)
        providers.add("fused")
        return providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.filter { it.latitude.isFinite() && it.longitude.isFinite() }
            .filterNot { it.latitude == 0.0 && it.longitude == 0.0 }
            .maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitFreshLocation(): Location? = suspendCancellableCoroutine { cont ->
        val locationManager = manager
        if (locationManager == null) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (cont.isActive) {
                    runCatching { locationManager.removeUpdates(this) }
                    cont.resume(location)
                }
            }

            override fun onProviderEnabled(provider: String) = Unit

            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        cont.invokeOnCancellation {
            runCatching { locationManager.removeUpdates(listener) }
        }
        try {
            val providers = ArrayList<String>()
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")) {
                val enabled = runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
                if (enabled) providers.add(provider)
            }
            if (providers.isEmpty()) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }
            var requested = false
            for (provider in providers) {
                runCatching {
                    locationManager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                    requested = true
                }
            }
            if (!requested && cont.isActive) cont.resume(null)
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resume(null)
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun geocode(location: Location): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            @Suppress("DEPRECATION")
            val results = Geocoder(appContext, Locale.getDefault())
                .getFromLocation(location.latitude, location.longitude, 1)
            val address = results?.firstOrNull() ?: return@runCatching null
            LocationLabel.format(
                country = address.countryName,
                adminArea = address.adminArea,
                locality = address.locality,
                subLocality = address.subLocality,
                thoroughfare = address.thoroughfare,
                featureName = address.featureName
            )
        }.getOrNull()
    }

    private fun toInfo(location: Location, address: String?): LocationInfo {
        val notes = ArrayList<String>()
        if (address == null) notes.add("地址不可用")
        if (System.currentTimeMillis() - location.time > 10 * 60 * 1000L) notes.add("位置可能较旧")
        return LocationInfo(
            available = true,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            altitude = if (location.hasAltitude()) location.altitude.toDouble() else null,
            speed = if (location.hasSpeed()) location.speed.toDouble() else null,
            provider = location.provider,
            timestampMs = location.time,
            address = address,
            note = notes.joinToString("；").ifBlank { null }
        )
    }
}
