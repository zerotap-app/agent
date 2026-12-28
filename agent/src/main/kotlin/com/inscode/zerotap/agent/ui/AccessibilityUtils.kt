package com.inscode.zerotap.agent.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.text.TextUtils

/**
 * Determines whether restricted settings must be explicitly allowed before the
 * accessibility service can be enabled. This is required on Android 13+ (Tiramisu)
 * when the app was not installed from a trusted store (Google Play or Samsung Galaxy Store).
 *
 * @param context Application or activity context used to query the package installer.
 * @return `true` if the user must allow restricted settings, `false` otherwise.
 */
internal fun isRestrictedSettingsRequired(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    return try {
        val sourceInfo = context.packageManager.getInstallSourceInfo(context.packageName)
        val installer = sourceInfo.installingPackageName
        installer != "com.android.vending" && installer != "com.sec.android.app.samsungapps"
    } catch (_: Exception) {
        true
    }
}

/**
 * Checks whether [CompanionAccessibilityService][com.inscode.zerotap.agent.accessibility.CompanionAccessibilityService]
 * is currently enabled in the device accessibility settings.
 *
 * Uses [Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] to enumerate all enabled
 * services and match against the companion service component name.
 *
 * @param context Application or activity context used to access content resolver.
 * @return `true` if the companion accessibility service is enabled, `false` otherwise.
 */
internal fun checkAccessibilityEnabled(context: Context): Boolean {
    val enabledServicesSetting = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val serviceIdentifier = "${context.packageName}/com.inscode.zerotap.agent.accessibility.CompanionAccessibilityService"
    val colonSplitter = TextUtils.SimpleStringSplitter(':')
    colonSplitter.setString(enabledServicesSetting)
    while (colonSplitter.hasNext()) {
        val componentName = colonSplitter.next()
        if (componentName.equals(serviceIdentifier, ignoreCase = true)) {
            return true
        }
    }
    return false
}
