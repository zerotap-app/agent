package com.inscode.zerotap.agent.tools.capabilities

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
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
 * Registers the "phone_call" tool when CALL_PHONE permission is granted and telephony is available.
 */
object CallingCapability {

    private const val TOOL_NAME = "phone_call"

    fun allTools(context: Context): List<CompanionTool> = listOf(
        CompanionTool(
            name = TOOL_NAME,
            description = "Make a phone call to a phone number",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("phone_number") {
                        put("type", "string")
                        put("description", "Phone number to call")
                    }
                }
                putJsonArray("required") { add(JsonPrimitive("phone_number")) }
            },
            category = "communication",
            execute = { args -> makeCall(context, args) },
        )
    )

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) return
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return
        allTools(context).filter { toolPreferences.isToolEnabled(it.name) }.forEach { registry.register(it) }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_NAME)
    }

    private fun makeCall(context: Context, args: JsonObject): CompanionToolResult {
        val phoneNumber = args["phone_number"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: phoneNumber")
        if (phoneNumber.isBlank()) {
            return CompanionToolResult(success = false, error = "Phone number cannot be empty")
        }
        return try {
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:${Uri.encode(phoneNumber)}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            CompanionToolResult(success = true, result = "Calling $phoneNumber")
        } catch (e: Exception) {
            Timber.e(e, "Phone call failed")
            CompanionToolResult(success = false, error = "Phone call failed: ${e.message}")
        }
    }
}
