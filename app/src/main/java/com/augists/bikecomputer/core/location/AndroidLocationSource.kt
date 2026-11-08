package com.augists.bikecomputer.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.augists.bikecomputer.core.model.GpsStatus
import com.augists.bikecomputer.core.model.LocationFix
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 直接用 Android 原生 LocationManager 取 GPS，不依赖 Google Play Services
 * —— 国内大量手机没有 GMS，FusedLocationProvider 在那些机器上不可用。
 *
 * 1 Hz 采样、零位移阈值，保证轨迹点密度和码表一致。
 */
class AndroidLocationSource(private val context: Context) {

    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _fixes = MutableSharedFlow<LocationFix>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val fixes: SharedFlow<LocationFix> = _fixes.asSharedFlow()

    private val _status = MutableStateFlow(GpsStatus())
    val status: StateFlow<GpsStatus> = _status.asStateFlow()

    private var running = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onLocation(location)

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) used++
            }
            _status.value = _status.value.copy(
                satellites = status.satelliteCount,
                usedInFix = used,
                hasFix = used >= 3,
            )
        }

        override fun onFirstFix(ttffMillis: Int) {
            _status.value = _status.value.copy(hasFix = true)
        }
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (running || !hasPermission()) return
        val provider = when {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                LocationManager.NETWORK_PROVIDER
            else -> return
        }
        running = true
        locationManager.requestLocationUpdates(
            provider,
            1000L,
            0f,
            listener,
            Looper.getMainLooper(),
        )
        if (provider == LocationManager.GPS_PROVIDER) {
            runCatching {
                locationManager.registerGnssStatusCallback(
                    gnssCallback,
                    Handler(Looper.getMainLooper()),
                )
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { locationManager.removeUpdates(listener) }
        runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
        _status.value = GpsStatus()
    }

    private fun onLocation(location: Location) {
        val accuracy = if (location.hasAccuracy()) location.accuracy else 999f
        val fix = LocationFix(
            lat = location.latitude,
            lon = location.longitude,
            altitudeM = location.altitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0,
            bearingDeg = if (location.hasBearing()) location.bearing else 0f,
            accuracyM = accuracy,
            hasSpeed = location.hasSpeed(),
            wallMs = System.currentTimeMillis(),
        )
        _status.value = _status.value.copy(bestAccuracyM = accuracy, hasFix = true)
        _fixes.tryEmit(fix)
    }
}
