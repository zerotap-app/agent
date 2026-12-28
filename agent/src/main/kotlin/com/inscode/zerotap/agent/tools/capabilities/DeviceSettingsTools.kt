package com.inscode.zerotap.agent.tools.capabilities

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager

import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import com.inscode.zerotap.agent.tools.ToolPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import timber.log.Timber

/**
 * Registers always-available device settings tools that require no runtime permissions.
 */
object DeviceSettingsTools {

    private const val CATEGORY = "device_settings"

    private val toolNames = mutableListOf<String>()

    fun allTools(context: Context): List<CompanionTool> {
        val tools = mutableListOf<CompanionTool>()
        tools.add(createVolumeGet(context))
        tools.add(createVolumeSet(context))
        tools.add(createRingerModeSet(context))
        createFlashlightSet(context)?.let { tools.add(it) }
        tools.add(createWifiStatus(context))
        tools.add(createBluetoothStatus(context))
        return tools
    }

    fun register(context: Context, registry: CompanionToolRegistry) {
        toolNames.clear()
        allTools(context).forEach { tool ->
            toolNames.add(tool.name)
            registry.register(tool)
        }
    }

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        toolNames.clear()
        allTools(context).forEach { tool ->
            toolNames.add(tool.name)
            if (toolPreferences.isToolEnabled(tool.name)) {
                registry.register(tool)
            }
        }
    }

    fun unregisterAll(registry: CompanionToolRegistry) {
        toolNames.forEach { registry.unregister(it) }
        toolNames.clear()
    }

    // region volume_get

    private fun createVolumeGet(context: Context): CompanionTool = CompanionTool(
        name = "volume_get",
        description = "Get all device volume levels (media, ring, notification, alarm) and ringer mode",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = CATEGORY,
        execute = { getVolume(context) },
    )

    private fun getVolume(context: Context): CompanionToolResult {
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val streams = mapOf(
                "media" to AudioManager.STREAM_MUSIC,
                "ring" to AudioManager.STREAM_RING,
                "notification" to AudioManager.STREAM_NOTIFICATION,
                "alarm" to AudioManager.STREAM_ALARM,
            )
            val ringerMode = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "silent"
                AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
                AudioManager.RINGER_MODE_NORMAL -> "normal"
                else -> "unknown"
            }
            val json = buildJsonObject {
                for ((key, stream) in streams) {
                    val current = audio.getStreamVolume(stream)
                    val max = audio.getStreamMaxVolume(stream)
                    val percentage = if (max > 0) (current * 100) / max else 0
                    putJsonObject(key) {
                        put("current", current)
                        put("max", max)
                        put("percentage", percentage)
                    }
                }
                put("ringer_mode", ringerMode)
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get volume")
            CompanionToolResult(success = false, error = "Failed to get volume: ${e.message}")
        }
    }

    // endregion

    // region volume_set

    private fun createVolumeSet(context: Context): CompanionTool = CompanionTool(
        name = "volume_set",
        description = "Set volume for a specific stream (media, ring, notification, alarm) by percentage",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("stream") {
                    put("type", "string")
                    put("description", "Volume stream to set")
                    putJsonArray("enum") {
                        add(JsonPrimitive("media"))
                        add(JsonPrimitive("ring"))
                        add(JsonPrimitive("notification"))
                        add(JsonPrimitive("alarm"))
                    }
                }
                putJsonObject("percentage") {
                    put("type", "integer")
                    put("description", "Volume level as percentage (0-100)")
                    put("minimum", 0)
                    put("maximum", 100)
                }
            }
            putJsonArray("required") {
                add(JsonPrimitive("stream"))
                add(JsonPrimitive("percentage"))
            }
        },
        category = CATEGORY,
        execute = { args -> setVolume(context, args) },
    )

    private fun setVolume(context: Context, args: JsonObject): CompanionToolResult {
        val streamName = args["stream"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: stream")
        val percentage = args["percentage"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: percentage")
        val streamType = when (streamName) {
            "media" -> AudioManager.STREAM_MUSIC
            "ring" -> AudioManager.STREAM_RING
            "notification" -> AudioManager.STREAM_NOTIFICATION
            "alarm" -> AudioManager.STREAM_ALARM
            else -> return CompanionToolResult(success = false, error = "Invalid stream: $streamName")
        }
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = audio.getStreamMaxVolume(streamType)
            val volume = (percentage.coerceIn(0, 100) * max) / 100
            audio.setStreamVolume(streamType, volume, 0)
            CompanionToolResult(success = true, result = "Set $streamName volume to $percentage% (level $volume/$max)")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set volume")
            CompanionToolResult(success = false, error = "Failed to set volume: ${e.message}")
        }
    }

    // endregion

    // region ringer_mode_set

    private fun createRingerModeSet(context: Context): CompanionTool = CompanionTool(
        name = "ringer_mode_set",
        description = "Set device ringer mode (normal, vibrate, or silent)",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("mode") {
                    put("type", "string")
                    put("description", "Ringer mode to set")
                    putJsonArray("enum") {
                        add(JsonPrimitive("normal"))
                        add(JsonPrimitive("vibrate"))
                        add(JsonPrimitive("silent"))
                    }
                }
            }
            putJsonArray("required") { add(JsonPrimitive("mode")) }
        },
        category = CATEGORY,
        execute = { args -> setRingerMode(context, args) },
    )

    private fun setRingerMode(context: Context, args: JsonObject): CompanionToolResult {
        val modeName = args["mode"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: mode")
        val mode = when (modeName) {
            "normal" -> AudioManager.RINGER_MODE_NORMAL
            "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
            "silent" -> AudioManager.RINGER_MODE_SILENT
            else -> return CompanionToolResult(success = false, error = "Invalid mode: $modeName. Use: normal, vibrate, silent")
        }
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.ringerMode = mode
            CompanionToolResult(success = true, result = "Ringer mode set to $modeName")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set ringer mode")
            CompanionToolResult(success = false, error = "Failed to set ringer mode: ${e.message}")
        }
    }

    // endregion

    // region flashlight_set

    private fun createFlashlightSet(context: Context): CompanionTool? {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) return null
        return CompanionTool(
            name = "flashlight_set",
            description = "Turn device flashlight (torch) on or off",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("enabled") {
                        put("type", "boolean")
                        put("description", "true to turn on, false to turn off")
                    }
                }
                putJsonArray("required") { add(JsonPrimitive("enabled")) }
            },
            category = CATEGORY,
            execute = { args -> setFlashlight(context, args) },
        )
    }

    private fun setFlashlight(context: Context, args: JsonObject): CompanionToolResult {
        val enabled = args["enabled"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: enabled")
        return try {
            val camera = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camera.cameraIdList.firstOrNull()
                ?: return CompanionToolResult(success = false, error = "No camera found")
            camera.setTorchMode(cameraId, enabled)
            val state = if (enabled) "on" else "off"
            CompanionToolResult(success = true, result = "Flashlight turned $state")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set flashlight")
            CompanionToolResult(success = false, error = "Failed to set flashlight: ${e.message}")
        }
    }

    // endregion

    // region wifi_status

    private fun createWifiStatus(context: Context): CompanionTool = CompanionTool(
        name = "wifi_status",
        description = "Get WiFi status including connection state, network name, and IP address",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = CATEGORY,
        execute = { getWifiStatus(context) },
    )

    @Suppress("DEPRECATION")
    private fun getWifiStatus(context: Context): CompanionToolResult {
        return try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val isEnabled = wifi.isWifiEnabled
            val json = buildJsonObject {
                put("enabled", isEnabled)
                if (isEnabled) {
                    val info = wifi.connectionInfo
                    val ssid = info?.ssid?.removeSurrounding("\"") ?: "unknown"
                    val ipInt = info?.ipAddress ?: 0
                    val ipAddress = if (ipInt != 0) {
                        "${ipInt and 0xFF}.${(ipInt shr 8) and 0xFF}.${(ipInt shr 16) and 0xFF}.${(ipInt shr 24) and 0xFF}"
                    } else {
                        "none"
                    }
                    put("connected_network", ssid)
                    put("ip_address", ipAddress)
                }
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get WiFi status")
            CompanionToolResult(success = false, error = "Failed to get WiFi status: ${e.message}")
        }
    }

    // endregion

    // region bluetooth_status

    private fun createBluetoothStatus(context: Context): CompanionTool = CompanionTool(
        name = "bluetooth_status",
        description = "Get Bluetooth status including enabled state and paired devices list",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = CATEGORY,
        execute = { getBluetoothStatus(context) },
    )

    @Suppress("MissingPermission")
    private fun getBluetoothStatus(context: Context): CompanionToolResult {
        return try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter
            if (adapter == null) {
                return CompanionToolResult(success = true, result = buildJsonObject {
                    put("supported", false)
                }.toString())
            }
            val json = buildJsonObject {
                put("supported", true)
                put("enabled", adapter.isEnabled)
                if (adapter.isEnabled) {
                    val paired = try {
                        adapter.bondedDevices?.map { it.name ?: it.address } ?: emptyList()
                    } catch (_: SecurityException) {
                        emptyList()
                    }
                    putJsonArray("paired_devices") {
                        paired.forEach { add(JsonPrimitive(it)) }
                    }
                }
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get Bluetooth status")
            CompanionToolResult(success = false, error = "Failed to get Bluetooth status: ${e.message}")
        }
    }

    // endregion
}
