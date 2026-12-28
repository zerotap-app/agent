package com.inscode.zerotap.agent.tools.capabilities

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import com.inscode.zerotap.agent.tools.ToolPreferences
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

object LocationCapability {

    private const val TOOL_NAME = "location_get"

    fun allTools(context: Context): List<CompanionTool> = listOf(locationGet(context))

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return
        allTools(context).filter { toolPreferences.isToolEnabled(it.name) }.forEach { registry.register(it) }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_NAME)
    }

    @Suppress("MissingPermission")
    private fun locationGet(context: Context) = CompanionTool(
        name = TOOL_NAME,
        description = "Get the device's current location including coordinates, city, country, and address. Requires location permission.",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = "device_settings",
        execute = { _ ->
            try {
                val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val location = locationManager.getLastKnownLocation(LocationManager.FUSED_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (location == null) {
                    CompanionToolResult(
                        success = true,
                        result = buildJsonObject {
                            put("available", false)
                            put("reason", "No recent location available. Location services may be disabled or no fix obtained yet.")
                        }.toString()
                    )
                } else {
                    val result = buildJsonObject {
                        put("available", true)
                        put("latitude", location.latitude)
                        put("longitude", location.longitude)
                        put("accuracy_meters", location.accuracy.toDouble())
                        if (location.hasAltitude()) put("altitude_meters", location.altitude)
                        // Reverse geocode to get city/country
                        try {
                            val geocoder = Geocoder(context, Locale.getDefault())
                            @Suppress("DEPRECATION")
                            val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                            val address = addresses?.firstOrNull()
                            if (address != null) {
                                putJsonObject("address") {
                                    address.locality?.let { put("city", it) }
                                    address.adminArea?.let { put("state", it) }
                                    address.countryName?.let { put("country", it) }
                                    address.countryCode?.let { put("country_code", it) }
                                    address.postalCode?.let { put("postal_code", it) }
                                    address.thoroughfare?.let { put("street", it) }
                                    address.subThoroughfare?.let { put("street_number", it) }
                                    address.getAddressLine(0)?.let { put("full_address", it) }
                                }
                            }
                        } catch (_: Exception) {
                            // Geocoder not available — coordinates still returned
                        }
                    }
                    CompanionToolResult(success = true, result = result.toString())
                }
            } catch (e: Exception) {
                CompanionToolResult(success = false, error = "Location failed: ${e.message}")
            }
        }
    )
}
