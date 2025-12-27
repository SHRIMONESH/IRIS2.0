package com.example.iris_chennai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
// ✅ Fixed: Add explicit Priority import
import com.google.android.gms.location.Priority
import java.util.Locale

class LocationHelper(
    private val context: Context,
    private val onLocationUpdate: (LocationInfo) -> Unit
) {

    private val tag = "IRIS_Location"
    private var fusedLocationClient: FusedLocationProviderClient
    private var geocoder: Geocoder

    private var currentLocation: Location? = null
    private var currentAddress: LocationInfo? = null

    init {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        geocoder = Geocoder(context, Locale.getDefault())
        Log.d(tag, "✅ LocationHelper initialized")
    }

    fun startLocationUpdates() {
        if (!hasLocationPermission()) {
            Log.e(tag, "❌ Location permission not granted")
            return
        }

        // ✅ Fixed: Use correct Priority constant
        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, // Correct constant
            10000L // Update every 10 seconds
        ).apply {
            setMinUpdateIntervalMillis(5000L)
            setMaxUpdateDelayMillis(15000L)
        }.build()

        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    currentLocation = location
                    processLocation(location)
                }
            }
        }

        try {
            @Suppress("MissingPermission")
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
            Log.d(tag, "✅ Location updates started")
        } catch (e: SecurityException) {
            Log.e(tag, "❌ Location permission error", e)
        }
    }

    fun getLastKnownLocation(callback: (LocationInfo?) -> Unit) {
        if (!hasLocationPermission()) {
            callback(null)
            return
        }

        try {
            @Suppress("MissingPermission")
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    currentLocation = location
                    processLocation(location)
                    callback(currentAddress)
                } else {
                    Log.w(tag, "⚠️ No last known location available")
                    callback(null)
                }
            }
        } catch (e: SecurityException) {
            Log.e(tag, "❌ Error getting last location", e)
            callback(null)
        }
    }

    private fun processLocation(location: Location) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(location.latitude, location.longitude, 1) { addresses ->
                    if (addresses.isNotEmpty()) {
                        createLocationInfo(location, addresses[0])
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                if (addresses?.isNotEmpty() == true) {
                    createLocationInfo(location, addresses[0])
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "❌ Geocoding error", e)
        }
    }

    private fun createLocationInfo(location: Location, address: Address) {
        val locationInfo = LocationInfo(
            latitude = location.latitude,
            longitude = location.longitude,
            address = formatAddress(address),
            locality = address.locality ?: address.subLocality ?: "Unknown area",
            city = address.locality ?: "Unknown city",
            state = address.adminArea ?: "",
            country = address.countryName ?: "",
            postalCode = address.postalCode ?: "",
            landmark = address.featureName ?: "",
            fullAddress = address.getAddressLine(0) ?: ""
        )

        currentAddress = locationInfo
        onLocationUpdate(locationInfo)

        Log.d(tag, "📍 Location: ${locationInfo.locality}, ${locationInfo.city}")
    }

    private fun formatAddress(address: Address): String {
        val parts = mutableListOf<String>()

        address.featureName?.let { parts.add(it) }
        address.subLocality?.let { parts.add(it) }
        address.locality?.let { parts.add(it) }

        return parts.joinToString(", ")
    }

    fun getCurrentLocationInfo(): LocationInfo? = currentAddress

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun stopLocationUpdates() {
        Log.d(tag, "🛑 Location updates stopped")
    }
}

// ═══════════════════════════════════════════════
// DATA CLASS
// ═══════════════════════════════════════════════

data class LocationInfo(
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val locality: String,
    val city: String,
    val state: String,
    val country: String,
    val postalCode: String,
    val landmark: String,
    val fullAddress: String
) {
    fun toPromptContext(): String {
        return """
            Current Location:
            - Area: $locality, $city
            - Full Address: $fullAddress
            - Coordinates: ${String.format(Locale.US, "%.6f", latitude)}, ${String.format(Locale.US, "%.6f", longitude)}
        """.trimIndent()
    }
}
