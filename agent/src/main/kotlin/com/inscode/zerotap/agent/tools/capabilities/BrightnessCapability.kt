package com.inscode.zerotap.agent.tools.capabilities

import android.content.Context
import android.provider.Settings
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import com.inscode.zerotap.agent.tools.ToolPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import timber.log.Timber

/**
 * Registers brightness and screen timeout tools when WRITE_SETTINGS permission is granted.
 *
 * Requires [Settings.System.canWrite] — this is NOT a runtime permission but a special
 * permission granted via Settings > Apps > Special access > Modify system settings.
 */
object BrightnessCapability {

    private const val CATEGORY = "device_settings"
    private const val TOOL_BRIGHTNESS_GET = "brightness_get"
    private const val TOOL_BRIGHTNESS_SET = "brightness_set"
    private const val TOOL_SCREEN_TIMEOUT_SET = "screen_timeout_set"
    private const val TOOL_AUTO_ROTATE_GET = "auto_rotate_get"
    private const val TOOL_AUTO_ROTATE_SET = "auto_rotate_set"

    fun allTools(context: Context): List<CompanionTool> = listOf(
        createBrightnessGet(context),
        createBrightnessSet(context),
        createScreenTimeoutSet(context),
        createAutoRotateGet(context),
        createAutoRotateSet(context),
    )

    fun registerIfPermitted(context: Context, registry: CompanionToolRegistry) {
        if (!isPermitted(context)) return
        allTools(context).forEach { registry.register(it) }
    }

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        if (!isPermitted(context)) return
        allTools(context).forEach { tool ->
            if (toolPreferences.isToolEnabled(tool.name)) {
                registry.register(tool)
            }
        }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_BRIGHTNESS_GET)
        registry.unregister(TOOL_BRIGHTNESS_SET)
        registry.unregister(TOOL_SCREEN_TIMEOUT_SET)
        registry.unregister(TOOL_AUTO_ROTATE_GET)
        registry.unregister(TOOL_AUTO_ROTATE_SET)
    }

    fun isPermitted(context: Context): Boolean = Settings.System.canWrite(context)

    // region brightness_get

    private fun createBrightnessGet(context: Context): CompanionTool = CompanionTool(
        name = TOOL_BRIGHTNESS_GET,
        description = "Get current screen brightness level and auto-brightness state",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = CATEGORY,
        execute = { getBrightness(context) },
    )

    private fun getBrightness(context: Context): CompanionToolResult {
        return try {
            val resolver = context.contentResolver
            val raw = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
            val autoBrightness = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            val percentage = (raw * 100) / 255
            val json = buildJsonObject {
                put("brightness_percentage", percentage)
                put("brightness_raw", raw)
                put("auto_brightness", autoBrightness)
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get brightness")
            CompanionToolResult(success = false, error = "Failed to get brightness: ${e.message}")
        }
    }

    // endregion

    // region brightness_set

    private fun createBrightnessSet(context: Context): CompanionTool = CompanionTool(
        name = TOOL_BRIGHTNESS_SET,
        description = "Set screen brightness level (0-100%) or enable auto-brightness",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("percentage") {
                    put("type", "integer")
                    put("description", "Brightness level as percentage (1-100). Must be at least 1 — setting 0 is not supported. Ignored if auto is true.")
                    put("minimum", 1)
                    put("maximum", 100)
                }
                putJsonObject("auto") {
                    put("type", "boolean")
                    put("description", "Enable auto-brightness. If true, percentage is ignored.")
                }
            }
        },
        category = CATEGORY,
        execute = { args -> setBrightness(context, args) },
    )

    private fun setBrightness(context: Context, args: JsonObject): CompanionToolResult {
        val auto = args["auto"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
        val percentage = args["percentage"]?.jsonPrimitive?.content?.toIntOrNull()
        if (auto == null && percentage == null) {
            return CompanionToolResult(
                success = false,
                error = "At least one parameter required: 'percentage' (0-100) or 'auto' (boolean)"
            )
        }
        return try {
            val resolver = context.contentResolver
            if (auto == true) {
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                )
                CompanionToolResult(success = true, result = "Auto-brightness enabled")
            } else {
                val pct = (percentage ?: 50).coerceIn(1, 100)
                val raw = (pct * 255) / 100
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                )
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    raw,
                )
                CompanionToolResult(success = true, result = "Brightness set to $pct%")
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to set brightness")
            CompanionToolResult(success = false, error = "Failed to set brightness: ${e.message}")
        }
    }

    // endregion

    // region screen_timeout_set

    private fun createScreenTimeoutSet(context: Context): CompanionTool = CompanionTool(
        name = TOOL_SCREEN_TIMEOUT_SET,
        description = "Set screen timeout duration. Common values: 15, 30, 60, 120, 300, 600 seconds",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("seconds") {
                    put("type", "integer")
                    put("description", "Screen timeout in seconds (e.g. 15, 30, 60, 120, 300, 600)")
                }
            }
            putJsonArray("required") { add(JsonPrimitive("seconds")) }
        },
        category = CATEGORY,
        execute = { args -> setScreenTimeout(context, args) },
    )

    private fun setScreenTimeout(context: Context, args: JsonObject): CompanionToolResult {
        val seconds = args["seconds"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: seconds")
        if (seconds < 1) {
            return CompanionToolResult(success = false, error = "Timeout must be at least 1 second")
        }
        return try {
            val millis = seconds * 1000
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                millis,
            )
            CompanionToolResult(success = true, result = "Screen timeout set to $seconds seconds")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set screen timeout")
            CompanionToolResult(success = false, error = "Failed to set screen timeout: ${e.message}")
        }
    }

    // endregion

    // region auto_rotate_get

    private fun createAutoRotateGet(context: Context): CompanionTool = CompanionTool(
        name = TOOL_AUTO_ROTATE_GET,
        description = "Get current auto-rotate (screen rotation) state",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {}
        },
        category = CATEGORY,
        execute = { getAutoRotate(context) },
    )

    private fun getAutoRotate(context: Context): CompanionToolResult {
        return try {
            val enabled = Settings.System.getInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                0
            ) == 1
            val json = buildJsonObject {
                put("auto_rotate", enabled)
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get auto-rotate state")
            CompanionToolResult(success = false, error = "Failed to get auto-rotate state: ${e.message}")
        }
    }

    // endregion

    // region auto_rotate_set

    private fun createAutoRotateSet(context: Context): CompanionTool = CompanionTool(
        name = TOOL_AUTO_ROTATE_SET,
        description = "Enable or disable auto-rotate (automatic screen rotation)",
        inputSchema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("enabled") {
                    put("type", "boolean")
                    put("description", "true to enable auto-rotate, false to lock to portrait")
                }
            }
            putJsonArray("required") { add(JsonPrimitive("enabled")) }
        },
        category = CATEGORY,
        execute = { args -> setAutoRotate(context, args) },
    )

    private fun setAutoRotate(context: Context, args: JsonObject): CompanionToolResult {
        val enabled = args["enabled"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: enabled")
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0,
            )
            val state = if (enabled) "enabled" else "disabled"
            CompanionToolResult(success = true, result = "Auto-rotate $state")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set auto-rotate")
            CompanionToolResult(success = false, error = "Failed to set auto-rotate: ${e.message}")
        }
    }

    // endregion
}
