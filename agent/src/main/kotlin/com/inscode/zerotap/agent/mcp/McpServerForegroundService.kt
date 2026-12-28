package com.inscode.zerotap.agent.mcp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.inscode.zerotap.agent.AgentApplication
import com.inscode.zerotap.agent.R
import com.inscode.zerotap.agent.ui.AgentMainActivity
import timber.log.Timber
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Foreground service that keeps the MCP server process alive in the companion agent.
 */
class McpServerForegroundService : Service() {

    private val preferences: McpServerPreferences
        get() = AgentApplication.instance.mcpPreferences

    override fun onCreate() {
        super.onCreate()
        Timber.d("McpServerForegroundService onCreate")
        val port = preferences.config.value.port
        startForeground(NOTIFICATION_ID, createNotification(port))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Timber.i("McpServerForegroundService: Stop requested")
            preferences.updateEnabled(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val port = preferences.config.value.port
        Timber.i("McpServerForegroundService onStartCommand, port=$port")
        updateNotification(port)
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.d("McpServerForegroundService onDestroy")
        preferences.updateEnabled(false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun updateNotification(port: Int) {
        val notification = createNotification(port)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotification(port: Int?): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the zerotap agent MCP server running"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val tapIntent = Intent(this, AgentMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val contentText = if (port != null) {
            val ip = getLocalIpAddress() ?: "unknown"
            "http://$ip:$port/mcp"
        } else {
            "Starting..."
        }
        val stopIntent = Intent(this, McpServerForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("zerotap agent MCP Server")
            .setContentText(contentText)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .addAction(0, "Stop", stopPendingIntent)
            .build()
    }

    private fun getLocalIpAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.filterIsInstance<Inet4Address>()
                ?.filter { !it.isLoopbackAddress }
                ?.mapNotNull { it.hostAddress }
                ?.firstOrNull { it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.") || it.startsWith("100.") }
        } catch (_: Exception) { null }
    }

    companion object {
        private const val CHANNEL_ID = "companion_mcp_server_channel"
        private const val CHANNEL_NAME = "zerotap agent MCP Server"
        private const val NOTIFICATION_ID = 8423
        const val EXTRA_PORT = "extra_port"
        private const val ACTION_STOP = "com.inscode.zerotap.agent.mcp.ACTION_STOP"

        fun startService(context: Context, port: Int) {
            val intent = Intent(context, McpServerForegroundService::class.java).apply {
                putExtra(EXTRA_PORT, port)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            context.stopService(Intent(context, McpServerForegroundService::class.java))
        }
    }
}
