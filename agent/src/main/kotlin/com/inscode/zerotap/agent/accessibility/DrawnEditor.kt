package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import com.inscode.zerotap.agent.api.UiBounds
import com.inscode.zerotap.agent.api.UiNode
import timber.log.Timber

/**
 * An editor that has the keyboard open but no field on the screen: the text of a slide is drawn,
 * not a view. It is reached the way a keyboard reaches it, from Android 13 on.
 */
internal class DrawnEditor(private val service: AccessibilityService) {

    /** The editor as a field for the screen's text; null when none is open. */
    fun asNode(): UiNode? {
        val connection = openConnection() ?: return null
        // A password is never read, only written
        val present = if (holdsPassword()) null else connection.getSurroundingText(MOST_TEXT, MOST_TEXT, 0)?.text?.toString()
        return UiNode(
            className = "EditText",
            text = present?.takeIf { it.isNotBlank() },
            contentDescription = DESCRIPTION,
            bounds = UiBounds(0, 0, 0, 0),
            isEditable = true,
            isFocused = true,
            nodeId = NODE_ID
        )
    }

    /** Writes [text] at the cursor. Nothing is replaced: this may be a whole document. */
    fun type(text: String): Boolean {
        val connection = openConnection() ?: return false
        connection.commitText(text, 1, null)
        val present = connection.getSurroundingText(MOST_TEXT, MOST_TEXT, 0)?.text?.toString().orEmpty()
        Timber.d("Typed ${text.length} characters into a drawn editor, which now holds ${present.length}")
        // Of a long text only the end is within reach of the cursor
        return text.trim().takeLast(CHECKED_TEXT) in present
    }

    private fun holdsPassword(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val type = service.inputMethod?.currentInputEditorInfo?.inputType ?: return false
        return type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in PASSWORDS
    }

    fun pressEnter(): Boolean {
        val connection = openConnection() ?: return false
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { connection.sendKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_ENTER)) }
        return true
    }

    /** The editor the keyboard is open for in the app in front. */
    private fun openConnection(): InputMethod.AccessibilityInputConnection? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val method = service.inputMethod?.takeIf { it.currentInputStarted } ?: return null
        val editor = method.currentInputEditorInfo?.takeIf { it.inputType != InputType.TYPE_NULL } ?: return null
        return method.currentInputConnection.takeIf { editor.packageName == service.rootInActiveWindow?.packageName?.toString() }
    }

    private companion object {
        const val MOST_TEXT = 2_000
        const val CHECKED_TEXT = 200
        val PASSWORDS = setOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        )
        const val NODE_ID = "ed17000000000001"
        const val DESCRIPTION = "Text open for editing, cursor inside. type_text adds at the cursor. For a list turn Bullets on before typing"
    }
}
