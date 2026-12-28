package com.inscode.zerotap.agent.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.inscode.zerotap.agent.R

/**
 * Main activity for the zerotap companion agent app.
 *
 * Hosts the [AgentApp] composable which manages navigation between the consent,
 * activation, and status screens based on user preferences and accessibility
 * service state.
 */
class AgentMainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AgentApp(activity = this)
        }
    }
}

// Inter font family matching main zerotap app
private val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal)
)

/**
 * Root composable for the companion agent app.
 *
 * Manages navigation between three screens based on consent and accessibility state:
 * - [ConsentScreen] when the user has not yet given accessibility consent
 * - [ActivationScreen] when consent is given but the service is not enabled
 * - [StatusScreen] when the service is active
 */
@Composable
private fun AgentApp(activity: AgentMainActivity) {
    val prefs = activity.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE)
    var consentGiven by remember { mutableStateOf(prefs.getBoolean(KEY_CONSENT, false)) }
    var isAccessibilityEnabled by remember { mutableStateOf(checkAccessibilityEnabled(activity)) }
    val needsRestrictedSettings = remember { isRestrictedSettingsRequired(activity) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isAccessibilityEnabled = checkAccessibilityEnabled(activity) }
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black, background = Color.Black, surface = Color.Black),
        typography = Typography(bodyLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 16.sp))
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when {
                !consentGiven -> ConsentScreen(onConsent = { prefs.edit().putBoolean(KEY_CONSENT, true).apply(); consentGiven = true }, onCancel = activity::finish)
                !isAccessibilityEnabled -> ActivationScreen(activity, needsRestrictedSettings)
                else -> StatusScreen()
            }
        }
    }
}

private const val KEY_CONSENT = "accessibility_consent_given"
