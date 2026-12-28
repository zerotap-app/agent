package com.inscode.zerotap.agent.tools

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists which tools and permissions are switched off in the app.
 * All are on by default; a permission also needs Android's own.
 */
class ToolPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("tool_prefs", Context.MODE_PRIVATE)

    fun isToolEnabled(toolName: String): Boolean =
        prefs.getBoolean(toolName, true)

    fun setToolEnabled(toolName: String, enabled: Boolean) {
        prefs.edit().putBoolean(toolName, enabled).apply()
    }

    fun isPermissionOn(permission: String): Boolean =
        prefs.getBoolean(PERMISSION + permission, true)

    fun setPermissionOn(permission: String, on: Boolean) {
        prefs.edit().putBoolean(PERMISSION + permission, on).apply()
    }

    private companion object {
        const val PERMISSION = "permission:"
    }
}
