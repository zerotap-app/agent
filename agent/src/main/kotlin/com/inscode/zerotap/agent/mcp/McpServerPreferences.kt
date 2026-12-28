package com.inscode.zerotap.agent.mcp

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class McpServerConfig(
    val enabled: Boolean = false,
    val port: Int = 8486,
    val accessToken: String = "",
    val enabledTools: Set<String> = emptySet(),
    val experimentalToolsExpanded: Boolean = false
)

class McpServerPreferences(context: Context) {

    companion object {
        private const val PREFS_NAME = "companion_mcp_server_prefs"
        private const val KEY_CONFIG = "config"
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<McpServerConfig> = _config.asStateFlow()

    private fun loadConfig(): McpServerConfig {
        val configJson = prefs.getString(KEY_CONFIG, null)
        return if (configJson != null) {
            try {
                json.decodeFromString<McpServerConfig>(configJson)
            } catch (e: Exception) {
                createDefaultConfig()
            }
        } else {
            createDefaultConfig()
        }
    }

    private fun createDefaultConfig(): McpServerConfig {
        // All tools enabled by default — MCP clients are developers
        val config = McpServerConfig(accessToken = generateToken())
        prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        return config
    }

    fun saveConfig(config: McpServerConfig) {
        prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        _config.value = config
    }

    fun updateEnabled(enabled: Boolean) {
        saveConfig(_config.value.copy(enabled = enabled))
    }

    fun updatePort(port: Int) {
        saveConfig(_config.value.copy(port = port))
    }

    fun regenerateToken(): String {
        val newToken = generateToken()
        saveConfig(_config.value.copy(accessToken = newToken))
        return newToken
    }

    fun setToolEnabled(toolName: String, enabled: Boolean) {
        val currentTools = _config.value.enabledTools.toMutableSet()
        if (enabled) {
            currentTools.add(toolName)
        } else {
            currentTools.remove(toolName)
        }
        saveConfig(_config.value.copy(enabledTools = currentTools))
    }

    fun setExperimentalToolsExpanded(expanded: Boolean) {
        saveConfig(_config.value.copy(experimentalToolsExpanded = expanded))
    }

    private fun generateToken(): String {
        return "zt_${UUID.randomUUID().toString().replace("-", "").take(24)}"
    }
}
