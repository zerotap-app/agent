package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.inscode.zerotap.agent.AgentApplication
import com.inscode.zerotap.agent.api.ActionResult
import com.inscode.zerotap.agent.api.AgentAction
import com.inscode.zerotap.agent.api.ScreenState
import com.inscode.zerotap.agent.tools.AccessibilityToolsRegistrar
import com.inscode.zerotap.agent.tools.capabilities.BrightnessCapability
import com.inscode.zerotap.agent.tools.capabilities.CallingCapability
import com.inscode.zerotap.agent.tools.capabilities.CameraCapability
import com.inscode.zerotap.agent.tools.capabilities.ContactsCapability
import com.inscode.zerotap.agent.tools.capabilities.DeviceSettingsTools
import com.inscode.zerotap.agent.tools.capabilities.DndCapability
import com.inscode.zerotap.agent.tools.capabilities.LocationCapability
import com.inscode.zerotap.agent.tools.capabilities.SmsCapability
import com.inscode.zerotap.agent.ui.AgentPermission
import timber.log.Timber

/**
 * Companion accessibility service that provides device control capabilities for the zerotap agent.
 *
 * Acts as the entry point for Android Accessibility APIs, delegating screen reading to
 * [AccessibilityScreenReader] and action execution to [AccessibilityActionExecutor].
 * Manages the service lifecycle.
 */
class CompanionAccessibilityService : AccessibilityService() {

    private lateinit var screenReader: AccessibilityScreenReader
    private lateinit var actionExecutor: AccessibilityActionExecutor

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        screenReader = AccessibilityScreenReader(this, AgentApplication.instance.screenReaderPreferences)
        actionExecutor = AccessibilityActionExecutor(this, screenReader)
        val registry = AgentApplication.instance.toolRegistry
        val prefs = AgentApplication.instance.toolPreferences
        AccessibilityToolsRegistrar.registerEnabled(registry, prefs)
        DeviceSettingsTools.registerEnabled(applicationContext, registry, prefs)
        if (prefs.isPermissionOn(AgentPermission.CONTACTS.name)) ContactsCapability.registerEnabled(applicationContext, registry, prefs)
        if (prefs.isPermissionOn(AgentPermission.SMS.name)) SmsCapability.registerEnabled(applicationContext, registry, prefs)
        if (prefs.isPermissionOn(AgentPermission.CALLS.name)) CallingCapability.registerEnabled(applicationContext, registry, prefs)
        // CameraCapability.registerIfPermitted(applicationContext, registry) // Disabled for now
        if (prefs.isPermissionOn(AgentPermission.LOCATION.name)) LocationCapability.registerEnabled(applicationContext, registry, prefs)
        if (prefs.isPermissionOn(AgentPermission.SCREEN.name)) BrightnessCapability.registerEnabled(applicationContext, registry, prefs)
        if (prefs.isPermissionOn(AgentPermission.DND.name)) DndCapability.registerEnabled(applicationContext, registry, prefs)
        Timber.i("CompanionAccessibilityService connected, tools registered")
        if (STARTED_BY_USER) {
            try {
                val intent = Intent(this, com.inscode.zerotap.agent.ui.AgentMainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                STARTED_BY_USER = false
            } catch (e: Exception) {
                Timber.e(e, "Error opening AgentMainActivity after service connection")
            }
        }
    }

    /** Nothing is done per event; receiving them is what keeps the node cache of the service up to date. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        AgentApplication.instance.toolRegistry.clear()
        Timber.i("CompanionAccessibilityService destroyed, tools cleared")
        super.onDestroy()
    }

    /**
     * Reads the current screen state from the accessibility tree.
     *
     * @param maxDepthOverride depth to use instead of the user's setting (debug measurements)
     * @return a [ScreenState] representing the current screen content
     */
    fun readScreenState(maxDepthOverride: Int? = null): ScreenState {
        return screenReader.readScreenState(maxDepthOverride)
    }

    /** Text of the whole web page on screen, or null when there is none. */
    fun readWebPage(): String? = WebPageReader(this, screenReader::generateNodeId).read()

    /**
     * Executes a device action such as tap, swipe, click, type, or navigate.
     *
     * @param action the [AgentAction] to execute
     * @return an [ActionResult] indicating success or failure
     */
    fun executeAction(action: AgentAction): ActionResult {
        return actionExecutor.executeAction(action)
    }

    companion object {
        @Volatile
        var STARTED_BY_USER = false
        var instance: CompanionAccessibilityService? = null
    }
}
