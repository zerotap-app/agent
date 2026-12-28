package com.inscode.zerotap.agent.tools.capabilities

import android.app.NotificationManager
import android.content.Context
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import com.inscode.zerotap.agent.tools.ToolPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber

/**
 * Registers "dnd_get" and "dnd_set" tools when NOTIFICATION_POLICY access is granted.
 */
object DndCapability {

    private const val TOOL_GET = "dnd_get"
    private const val TOOL_SET = "dnd_set"

    fun allTools(context: Context): List<CompanionTool> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return listOf(
            CompanionTool(
                name = TOOL_GET,
                description = "Get the current Do Not Disturb status and mode",
                inputSchema = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {}
                },
                category = "device_settings",
                execute = { _ -> getDnd(nm) },
            ),
            CompanionTool(
                name = TOOL_SET,
                description = "Set the Do Not Disturb mode (off, priority_only, alarms_only, total_silence)",
                inputSchema = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("mode") {
                            put("type", "string")
                            put("description", "DND mode: off, priority_only, alarms_only, or total_silence")
                            putJsonArray("enum") {
                                add(JsonPrimitive("off"))
                                add(JsonPrimitive("priority_only"))
                                add(JsonPrimitive("alarms_only"))
                                add(JsonPrimitive("total_silence"))
                            }
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("mode")) }
                },
                category = "device_settings",
                execute = { args -> setDnd(nm, args) },
            ),
        )
    }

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
        registry.unregister(TOOL_GET)
        registry.unregister(TOOL_SET)
    }

    fun isPermitted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    private fun getDnd(nm: NotificationManager): CompanionToolResult {
        return try {
            val filter = nm.currentInterruptionFilter
            val (enabled, mode) = mapFilterToMode(filter)
            val json = buildJsonObject {
                put("dnd_enabled", enabled)
                put("mode", mode)
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Failed to get DND status")
            CompanionToolResult(success = false, error = "Failed to get DND status: ${e.message}")
        }
    }

    private fun setDnd(nm: NotificationManager, args: JsonObject): CompanionToolResult {
        val mode = args["mode"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: mode")
        val filter = mapModeToFilter(mode)
            ?: return CompanionToolResult(success = false, error = "Invalid mode: $mode. Use: off, priority_only, alarms_only, total_silence")
        return try {
            nm.setInterruptionFilter(filter)
            CompanionToolResult(success = true, result = "DND mode set to $mode")
        } catch (e: Exception) {
            Timber.e(e, "Failed to set DND mode")
            CompanionToolResult(success = false, error = "Failed to set DND mode: ${e.message}")
        }
    }

    private fun mapFilterToMode(filter: Int): Pair<Boolean, String> = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> false to "off"
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true to "priority_only"
        NotificationManager.INTERRUPTION_FILTER_NONE -> true to "total_silence"
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> true to "alarms_only"
        else -> false to "off"
    }

    private fun mapModeToFilter(mode: String): Int? = when (mode) {
        "off" -> NotificationManager.INTERRUPTION_FILTER_ALL
        "priority_only" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        "alarms_only" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
        "total_silence" -> NotificationManager.INTERRUPTION_FILTER_NONE
        else -> null
    }
}
