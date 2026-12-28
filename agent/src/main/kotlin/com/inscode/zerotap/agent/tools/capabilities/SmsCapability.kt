package com.inscode.zerotap.agent.tools.capabilities

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SmsManager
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
 * Registers the "sms_send" tool when SEND_SMS permission is granted and telephony is available.
 */
object SmsCapability {

    private const val TOOL_NAME = "sms_send"

    fun allTools(context: Context): List<CompanionTool> = listOf(
        CompanionTool(
            name = TOOL_NAME,
            description = "Send an SMS text message to a phone number",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("phone_number") {
                        put("type", "string")
                        put("description", "Recipient phone number")
                    }
                    putJsonObject("message") {
                        put("type", "string")
                        put("description", "Message text to send")
                    }
                }
                putJsonArray("required") { add(JsonPrimitive("phone_number")); add(JsonPrimitive("message")) }
            },
            category = "messaging",
            execute = { args -> sendSms(context, args) },
        )
    )

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return
        allTools(context).filter { toolPreferences.isToolEnabled(it.name) }.forEach { registry.register(it) }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_NAME)
    }

    private fun sendSms(context: Context, args: JsonObject): CompanionToolResult {
        val phoneNumber = args["phone_number"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: phoneNumber")
        val message = args["message"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: message")
        if (phoneNumber.isBlank()) {
            return CompanionToolResult(success = false, error = "Phone number cannot be empty")
        }
        if (message.isBlank()) {
            return CompanionToolResult(success = false, error = "Message cannot be empty")
        }
        return try {
            @Suppress("DEPRECATION")
            val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            if (parts.size == 1) {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            } else {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            }
            CompanionToolResult(success = true, result = "SMS sent to $phoneNumber (${parts.size} part(s))")
        } catch (e: Exception) {
            Timber.e(e, "SMS send failed")
            CompanionToolResult(success = false, error = "SMS send failed: ${e.message}")
        }
    }
}
