package com.inscode.zerotap.agent

import android.app.Service
import android.content.Intent
import android.os.IBinder
import timber.log.Timber
import com.inscode.zerotap.agent.accessibility.CompanionAccessibilityService
import com.inscode.zerotap.agent.aidl.IAgentCallback
import com.inscode.zerotap.agent.aidl.IZeroTapAgent
import com.inscode.zerotap.agent.tools.ScreenStateFormatter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AgentAidlService : Service() {

    private val json = Json { ignoreUnknownKeys = true }

    private val binder = object : IZeroTapAgent.Stub() {
        override fun isReady(): Boolean {
            if (!isCallerAllowed()) return false
            return CompanionAccessibilityService.instance != null
        }

        override fun getServerInfo(): String {
            if (!isCallerAllowed()) return """{"error":"Unauthorized"}"""
            return buildJsonObject {
                put("name", "zerotap-agent")
                put("version", BuildConfig.VERSION_NAME)
            }.toString()
        }

        override fun listTools(): String {
            if (!isCallerAllowed()) return """{"error":"Unauthorized"}"""
            val registry = AgentApplication.instance.toolRegistry
            return registry.listToolsJson()
        }

        override fun callTool(requestJson: String): String {
            if (!isCallerAllowed()) return """{"success":false,"error":"Unauthorized"}"""
            val registry = AgentApplication.instance.toolRegistry
            return try {
                val request = json.parseToJsonElement(requestJson).jsonObject
                val name = request["name"]?.jsonPrimitive?.content
                    ?: return """{"success":false,"error":"Missing tool name"}"""
                val arguments = request["arguments"]?.jsonObject ?: buildJsonObject {}
                val result = runBlocking { registry.callTool(name, arguments) }
                registry.callToolResultToJson(result)
            } catch (e: Exception) {
                """{"success":false,"error":"Invalid request: ${e.message}"}"""
            }
        }

        override fun getScreenState(): String {
            if (!isCallerAllowed()) {
                Timber.w("Rejected getScreenState from unauthorized caller")
                return ""
            }
            val service = CompanionAccessibilityService.instance ?: return ""
            val state = service.readScreenState()
            return ScreenStateFormatter.format(state)
        }

        /**
         * Kept for apps that still call it. Screens are no longer pushed: no app ever read them, and
         * reading the whole screen on every change ran into the reads a task asked for.
         */
        override fun registerCallback(callback: IAgentCallback) {}

        override fun unregisterCallback(callback: IAgentCallback) {}
    }

    override fun onBind(intent: Intent): IBinder {
        return binder
    }

    /**
     * Verify that the calling process belongs to the allowed package.
     * Must be called inside IPC binder methods (Stub overrides), where
     * Binder.getCallingUid() returns the actual remote caller's UID.
     */
    private fun isCallerAllowed(): Boolean {
        val uid = android.os.Binder.getCallingUid()
        val packages = packageManager.getPackagesForUid(uid)
        val allowed = packages?.any { it == ALLOWED_PACKAGE || it in DEBUG_PACKAGES } == true
        if (!allowed) {
            Timber.w("Caller not allowed: uid=$uid, packages=${packages?.toList()}")
        }
        return allowed
    }

    companion object {
        private const val ALLOWED_PACKAGE = "com.inscode.zerotap"
        /** Debug builds also serve test builds of the app, which install next to the one from Google Play. */
        private val DEBUG_PACKAGES = if (BuildConfig.DEBUG) setOf("com.inscode.zerotap.poc", "com.inscode.zerotap.next") else emptySet()
    }
}
