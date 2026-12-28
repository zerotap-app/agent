package com.inscode.zerotap.agent.mcp

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.Inet4Address
import java.net.NetworkInterface

data class McpServerStatus(
    val isRunning: Boolean = false,
    val address: String? = null,
    val port: Int = 8486,
    val connectedClients: Int = 0
)

/**
 * Manages the MCP HTTP server lifecycle in the companion agent.
 *
 * Automatically starts/stops the server based on McpServerPreferences.
 */
class McpServerManager(
    private val context: Context,
    private val preferences: McpServerPreferences,
    private val server: McpHttpServer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _status = MutableStateFlow(McpServerStatus())
    val status: StateFlow<McpServerStatus> = _status.asStateFlow()

    init {
        observePreferences()
        observeServerState()
    }

    private fun observePreferences() {
        scope.launch {
            preferences.config
                .map { it.enabled to it.port }
                .distinctUntilChanged()
                .collect { (enabled, port) ->
                    Timber.d("McpServerManager: Config changed - enabled=$enabled, port=$port")
                    if (enabled) {
                        startServer()
                    } else {
                        stopServer()
                    }
                }
        }
    }

    private fun observeServerState() {
        scope.launch {
            server.isRunningFlow.collect { isRunning ->
                Timber.d("McpServerManager: Server running state changed - isRunning=$isRunning")
                val port = preferences.config.value.port
                _status.value = McpServerStatus(
                    isRunning = isRunning,
                    address = if (isRunning) getLocalIpAddress() else null,
                    port = port,
                    connectedClients = 0
                )
            }
        }
    }

    private fun updateStatus(port: Int) {
        val isRunning = server.isRunning
        _status.value = McpServerStatus(
            isRunning = isRunning,
            address = if (isRunning) getLocalIpAddress() else null,
            port = port,
            connectedClients = 0
        )
    }

    private fun startServer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationManagerCompat.from(context).areNotificationsEnabled()
        ) {
            Timber.w("McpServerManager: Notification permission not granted, disabling server")
            preferences.updateEnabled(false)
            return
        }
        val port = preferences.config.value.port
        McpServerForegroundService.startService(context, port)
        if (server.isRunning) {
            Timber.d("McpServerManager: Server already running, restarting for config update")
            server.restart()
        } else {
            Timber.i("McpServerManager: Starting server")
            server.start()
        }
    }

    private fun stopServer() {
        if (server.isRunning) {
            Timber.i("McpServerManager: Stopping server")
            server.stop()
        }
        McpServerForegroundService.stopService(context)
    }

    fun getServerUrl(): String? {
        val ip = getLocalIpAddress() ?: return null
        val port = preferences.config.value.port
        return "http://$ip:$port"
    }

    fun getLocalIpAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.filterIsInstance<Inet4Address>()
                ?.filter { !it.isLoopbackAddress }
                ?.map { it.hostAddress }
                ?.firstOrNull { it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.") || it.startsWith("100.") }
        } catch (e: Exception) {
            Timber.w(e, "McpServerManager: Failed to get local IP address")
            null
        }
    }

    fun refreshStatus() {
        val port = preferences.config.value.port
        updateStatus(port)
    }

    fun shutdown() {
        Timber.i("McpServerManager: Shutting down")
        stopServer()
        scope.cancel()
    }
}
