package com.inscode.zerotap.agent.accessibility

import android.content.Context
import android.content.SharedPreferences

/**
 * How deep the screen reader walks the accessibility tree.
 *
 * Apps built with Jetpack Compose nest their views deeply (ChatGPT's message field sits at
 * depth ~50), so a shallow limit hides whole parts of the screen from the agent. The node
 * limit in [AccessibilityScreenReader] still bounds how much is sent to the model.
 */
class ScreenReaderPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var maxDepth: Int
        get() = prefs.getInt(KEY_MAX_DEPTH, DEFAULT_MAX_DEPTH).coerceIn(MIN_MAX_DEPTH, MAX_MAX_DEPTH)
        set(value) {
            prefs.edit().putInt(KEY_MAX_DEPTH, value.coerceIn(MIN_MAX_DEPTH, MAX_MAX_DEPTH)).apply()
        }

    companion object {
        private const val PREFS_NAME = "screen_reader_prefs"
        private const val KEY_MAX_DEPTH = "max_depth"
        const val DEFAULT_MAX_DEPTH = 100
        const val MIN_MAX_DEPTH = 30
        const val MAX_MAX_DEPTH = 150

        /** Values offered in the agent's settings; the old limit (30) stays available. */
        val DEPTH_OPTIONS = listOf(30, 60, 100, 150)
    }
}
