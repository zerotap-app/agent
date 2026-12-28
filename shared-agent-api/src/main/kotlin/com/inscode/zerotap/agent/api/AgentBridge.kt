package com.inscode.zerotap.agent.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface AgentBridge {
    val isConnected: StateFlow<Boolean>

    /** Whether the agent service is enabled and ready (e.g., accessibility service running). Always true for local bridges. */
    val isReady: StateFlow<Boolean> get() = MutableStateFlow(true)

    /** Returns server info as JSON string: {"name":"...","version":"..."} */
    suspend fun getServerInfo(): String?

    /** Returns available tools as JSON array string */
    suspend fun listTools(): String?

    /** Calls a tool. requestJson: {"name":"...","arguments":{...}}. Returns result JSON string. */
    suspend fun callTool(requestJson: String): String?

    /** Returns screen state as JSON string */
    suspend fun getScreenState(): String?

    /** Attempt to (re)establish the connection. No-op for local bridges. */
    fun ensureConnected() {}

    /** Refresh the agent readiness state. No-op for local bridges. */
    fun refreshState() {}

    // Kept for older callers
    @Deprecated("Use callTool() instead")
    suspend fun executeAction(action: AgentAction): ActionResult =
        ActionResult.Error("Not supported — use callTool()")
}
