package com.inscode.zerotap.agent.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.inscode.zerotap.agent.R
import com.inscode.zerotap.agent.accessibility.CompanionAccessibilityService

/** The first screen: what the accessibility service does and what happens to the data. Nothing goes on without the user's yes. */
@Composable
internal fun ConsentScreen(onConsent: () -> Unit, onCancel: () -> Unit) {
    var isAccepted by remember { mutableStateOf(false) }
    Page(
        title = stringResource(R.string.consent_title),
        bottom = {
            AcceptRow(isAccepted) { isAccepted = it }
            PrimaryButton(stringResource(R.string.consent_continue), enabled = isAccepted, onClick = onConsent)
            QuietButton(stringResource(R.string.cancel), Modifier.padding(top = 4.dp), onClick = onCancel)
        }
    ) {
        PageText(stringResource(R.string.consent_about))
        RowsTitle(stringResource(R.string.consent_data_title))
        PageText(stringResource(R.string.consent_data))
        RowsTitle(stringResource(R.string.consent_responsibility_title))
        PageText(stringResource(R.string.consent_responsibility))
        RowsTitle(stringResource(R.string.consent_uses_title))
        USES.forEachIndexed { index, use ->
            if (index > 0) Hairline()
            RowFrame { RowText(stringResource(use)) }
        }
    }
}

@Composable
private fun AcceptRow(isAccepted: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().toggleable(isAccepted, role = Role.Checkbox, onValueChange = onChange).padding(top = 4.dp, bottom = 16.dp)) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(24.dp).clip(shape).background(if (isAccepted) Color.White else Color.Transparent).border(1.5.dp, if (isAccepted) Color.White else Ink.Muted, shape), contentAlignment = Alignment.Center
    ) { if (isAccepted) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp)) }
    Text(stringResource(R.string.consent_accept), color = Ink.White, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
}

/** The steps to turn the service on. Android wants all three when the app did not come from a store, and only the last one otherwise. */
private enum class SetupStep(@StringRes val title: Int, @StringRes val about: Int, val todo: List<Int>, @StringRes val action: Int) {
    TRY(R.string.setup_try_title, R.string.setup_try_about, listOf(R.string.setup_open_accessibility, R.string.setup_tap_agent, R.string.setup_close_notice, R.string.setup_come_back), R.string.setup_open_accessibility),
    ALLOW(R.string.setup_allow_title, R.string.setup_allow_about, listOf(R.string.setup_open_info, R.string.setup_tap_dots, R.string.setup_choose_allow, R.string.setup_confirm, R.string.setup_come_back), R.string.setup_open_info),
    TURN_ON(R.string.setup_on_title, R.string.setup_on_about, listOf(R.string.setup_open_accessibility, R.string.setup_tap_agent, R.string.setup_turn_on), R.string.setup_open_accessibility)
}

/** Leads through turning the service on. Coming back from Android's settings moves on to the next step. */
@Composable
internal fun ActivationScreen(activity: Activity, needsRestrictedSettings: Boolean) {
    var step by rememberSaveable { mutableStateOf(if (needsRestrictedSettings) SetupStep.TRY else SetupStep.TURN_ON) }
    var hasLeft by rememberSaveable { mutableStateOf(false) }
    var isStuck by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hasLeft = true }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!hasLeft) return@LifecycleEventEffect
        hasLeft = false
        if (step != SetupStep.TURN_ON) step = SetupStep.entries[step.ordinal + 1]
        else if (needsRestrictedSettings && !checkAccessibilityEnabled(activity)) isStuck = true
    }
    Page(
        title = stringResource(step.title), eyebrow = if (needsRestrictedSettings) stringResource(R.string.setup_step, step.ordinal + 1, SetupStep.entries.size) else stringResource(R.string.app_name),
        bottom = {
            PrimaryButton(stringResource(step.action)) { open(step, activity) }
            if (step.ordinal > 0 && needsRestrictedSettings) QuietButton(stringResource(R.string.back), Modifier.padding(top = 4.dp)) { step = SetupStep.entries[step.ordinal - 1] }
        }
    ) {
        PageText(stringResource(step.about), Modifier.padding(bottom = 8.dp))
        step.todo.forEachIndexed { index, text ->
            if (index > 0) Hairline()
            StepRow(index + 1, stringResource(text))
        }
    }
    if (isStuck) Sheet(stringResource(R.string.setup_stuck_title), onDismiss = { isStuck = false }) {
        PageText(stringResource(R.string.setup_stuck_about))
        PrimaryButton(stringResource(R.string.setup_stuck_action), modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) { isStuck = false; step = SetupStep.ALLOW }
    }
}

private fun open(step: SetupStep, activity: Activity) {
    if (step == SetupStep.ALLOW) return activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))
    CompanionAccessibilityService.STARTED_BY_USER = true
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    // Where the phone supports it, the settings open with this service in view
    if (step == SetupStep.TURN_ON) "${activity.packageName}/${CompanionAccessibilityService::class.java.name}".let {
        intent.putExtra(SHOWN_SERVICE, it).putExtra(":settings:show_fragment_args", Bundle().apply { putString(SHOWN_SERVICE, it) })
    }
    activity.startActivity(intent)
}

private val USES = listOf(R.string.consent_use_read, R.string.consent_use_touch, R.string.consent_use_navigate, R.string.consent_use_type, R.string.consent_use_launch)
private const val SHOWN_SERVICE = ":settings:fragment_args_key"
