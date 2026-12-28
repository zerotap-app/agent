package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import timber.log.Timber

/**
 * Puts text into a field, replacing what is there.
 *
 * From Android 13 the text goes the way a keyboard sends it. Setting it on the view, the only way
 * before, is not enough for every editor: Google Keep shows such text and then throws the note
 * away as empty, and web pages may miss it. Older phones paste it into the editors known for that.
 */
internal class TextTyper(private val service: AccessibilityService) {

    /** Whether the text is in [field] now. */
    fun type(field: AccessibilityNodeInfo, text: String): Boolean {
        val way = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && typeAsKeyboard(field, text) -> "keyboard"
            field.packageName in EDITORS_THAT_FORGET && paste(field, text) -> "paste"
            set(field, text) -> "set"
            else -> null
        }
        Timber.d("Typed ${text.length} characters into ${field.packageName}: ${way ?: "failed"}")
        return way != null
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun typeAsKeyboard(field: AccessibilityNodeInfo, text: String): Boolean {
        val connection = connectionTo(field) ?: return false
        val present = connection.getSurroundingText(MOST_TEXT, MOST_TEXT, 0) ?: return false
        connection.setSelection(0, present.offset.coerceAtLeast(0) + present.text.length)
        connection.commitText(text, 1, null)
        // Answered only after the editor has dealt with the text above
        val written = connection.getSurroundingText(MOST_TEXT, MOST_TEXT, 0)?.text?.toString() ?: return false
        return sameText(written, text) || shows(field, text)
    }

    /** The editor the keyboard is open for, once it is the one of [field]: it follows the focus with a delay. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun connectionTo(field: AccessibilityNodeInfo): InputMethod.AccessibilityInputConnection? {
        val method = service.inputMethod ?: return null
        val end = SystemClock.uptimeMillis() + CONNECTION_WAIT_MS
        while (true) {
            val sameApp = method.currentInputEditorInfo?.packageName == field.packageName?.toString()
            if (method.currentInputStarted && sameApp) method.currentInputConnection?.let { return it }
            if (SystemClock.uptimeMillis() >= end) return null
            SystemClock.sleep(POLL_MS)
        }
    }

    /** An editor may format the text, a phone number for example, so spacing and punctuation do not count. */
    private fun sameText(written: String, wanted: String): Boolean = lettersOf(written).contains(lettersOf(wanted).take(COMPARED))

    private fun lettersOf(text: String): String = text.filter { it.isLetterOrDigit() }.lowercase()

    private fun shows(field: AccessibilityNodeInfo, text: String): Boolean = field.refresh() && sameText(field.text?.toString().orEmpty(), text)

    private fun set(field: AccessibilityNodeInfo, text: String): Boolean =
        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })

    private fun paste(field: AccessibilityNodeInfo, text: String): Boolean {
        val clipboard = service.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
        val everything = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, if (field.isShowingHintText) 0 else field.text?.length ?: 0)
        }
        field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, everything)
        return field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private companion object {
        val EDITORS_THAT_FORGET = setOf("com.google.android.keep")
        const val MOST_TEXT = 50_000
        const val COMPARED = 400
        const val CONNECTION_WAIT_MS = 600L
        const val POLL_MS = 40L
    }
}
