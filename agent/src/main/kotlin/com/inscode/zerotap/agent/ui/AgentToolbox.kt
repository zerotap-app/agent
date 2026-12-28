package com.inscode.zerotap.agent.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.inscode.zerotap.agent.R
import com.inscode.zerotap.agent.tools.AccessibilityToolsRegistrar
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.ToolPreferences
import com.inscode.zerotap.agent.tools.capabilities.BrightnessCapability
import com.inscode.zerotap.agent.tools.capabilities.CallingCapability
import com.inscode.zerotap.agent.tools.capabilities.ContactsCapability
import com.inscode.zerotap.agent.tools.capabilities.DeviceSettingsTools
import com.inscode.zerotap.agent.tools.capabilities.DndCapability
import com.inscode.zerotap.agent.tools.capabilities.LocationCapability
import com.inscode.zerotap.agent.tools.capabilities.SmsCapability

/** What the user may allow on top of the accessibility service. Without [runtime] it is allowed on a page of Android's settings. */
internal enum class AgentPermission(@StringRes val title: Int, @StringRes val about: Int, val runtime: String?) {
    LOCATION(R.string.permission_location, R.string.permission_location_about, Manifest.permission.ACCESS_FINE_LOCATION),
    CONTACTS(R.string.permission_contacts, R.string.permission_contacts_about, Manifest.permission.READ_CONTACTS),
    SMS(R.string.permission_sms, R.string.permission_sms_about, Manifest.permission.SEND_SMS),
    CALLS(R.string.permission_calls, R.string.permission_calls_about, Manifest.permission.CALL_PHONE),
    SCREEN(R.string.permission_screen, R.string.permission_screen_about, null),
    DND(R.string.permission_dnd, R.string.permission_dnd_about, null);

    fun isGranted(context: Context): Boolean = when (this) {
        SCREEN -> Settings.System.canWrite(context)
        DND -> context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        else -> ContextCompat.checkSelfPermission(context, checkNotNull(runtime)) == PackageManager.PERMISSION_GRANTED
    }

    fun settingsPage(context: Context): Intent =
        if (this == DND) Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) else Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun tools(context: Context): List<CompanionTool> = when (this) {
        LOCATION -> LocationCapability.allTools(context)
        CONTACTS -> ContactsCapability.allTools(context)
        SMS -> SmsCapability.allTools(context)
        CALLS -> CallingCapability.allTools(context)
        SCREEN -> BrightnessCapability.allTools(context)
        DND -> DndCapability.allTools(context)
    }
}

/** Tools listed together; those behind a [permission] work only while it is on. */
internal class ToolGroup(@StringRes val title: Int, val tools: List<CompanionTool>, val permission: AgentPermission? = null)

/** Every tool of this app and whether AI may use it, as the screens show and change it. */
@Stable
internal class AgentToolbox(private val context: Context, private val registry: CompanionToolRegistry, private val preferences: ToolPreferences) {
    val permissions: List<AgentPermission> = AgentPermission.entries.filter { it != AgentPermission.SMS && it != AgentPermission.CALLS || context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) }
    val groups: List<ToolGroup> = listOf(
        ToolGroup(R.string.tools_screen, AccessibilityToolsRegistrar.allTools()), ToolGroup(R.string.tools_device, DeviceSettingsTools.allTools(context))
    ) + permissions.map { ToolGroup(it.title, it.tools(context), it) }
    private val allowed = mutableStateMapOf<AgentPermission, Boolean>().apply { permissions.forEach { put(it, it.isGranted(context) && preferences.isPermissionOn(it.name)) } }
    private val picked = mutableStateMapOf<String, Boolean>().apply { groups.flatMap { it.tools }.forEach { put(it.name, preferences.isToolEnabled(it.name)) } }

    val total: Int get() = groups.sumOf { it.tools.size }
    val usable: Int get() = groups.sumOf { group -> group.tools.count { isOn(it, group) } }

    fun isOn(permission: AgentPermission): Boolean = allowed[permission] == true

    fun isAvailable(group: ToolGroup): Boolean = group.permission == null || isOn(group.permission)

    fun isOn(tool: CompanionTool, group: ToolGroup): Boolean = isAvailable(group) && picked[tool.name] != false

    fun setTool(tool: CompanionTool, on: Boolean) {
        picked[tool.name] = on
        preferences.setToolEnabled(tool.name, on)
        if (on) registry.register(tool) else registry.unregister(tool.name)
    }

    /** Off takes only the tools away: Android's permission can be withdrawn in its settings alone. */
    fun setPermission(permission: AgentPermission, on: Boolean) {
        allowed[permission] = on
        // Remembered only as the user's own choice: without Android's permission there is nothing to switch off
        if (permission.isGranted(context)) preferences.setPermissionOn(permission.name, on)
        val tools = groups.first { it.permission == permission }.tools
        if (on) tools.filter { picked[it.name] != false }.forEach(registry::register) else tools.forEach { registry.unregister(it.name) }
    }
}

/** A switch for each permission. Turning one on asks Android for it first. */
@Composable
internal fun PermissionRows(toolbox: AgentToolbox) {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf<AgentPermission?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val permission = asked ?: return@rememberLauncherForActivityResult
        asked = null
        toolbox.setPermission(permission, granted)
        if (!granted) Toast.makeText(context, context.getString(R.string.permission_denied, context.getString(permission.title)), Toast.LENGTH_SHORT).show()
    }
    // Back from Android's settings, which say nothing about what was done there
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        asked?.takeIf { it.runtime == null }?.let { asked = null; toolbox.setPermission(it, it.isGranted(context)) }
    }
    toolbox.permissions.forEachIndexed { index, permission ->
        if (index > 0) Hairline()
        SwitchRow(stringResource(permission.title), stringResource(permission.about), toolbox.isOn(permission)) { on ->
            if (!on) return@SwitchRow toolbox.setPermission(permission, false)
            asked = permission
            if (permission.runtime != null) launcher.launch(permission.runtime) else context.startActivity(permission.settingsPage(context))
        }
    }
}

/** Every tool with a switch, by what it needs; the ones without their permission are greyed out. */
@Composable
internal fun ToolsSheet(toolbox: AgentToolbox, onDismiss: () -> Unit) = Sheet(stringResource(R.string.tools_title), onDismiss) {
    PageText(stringResource(R.string.tools_about_sheet))
    toolbox.groups.forEach { group ->
        RowsTitle(stringResource(group.title))
        group.tools.forEachIndexed { index, tool ->
            if (index > 0) Hairline()
            SwitchRow(tool.name, tool.description, toolbox.isOn(tool, group), enabled = toolbox.isAvailable(group), aboutLines = 1) { toolbox.setTool(tool, it) }
        }
    }
}
