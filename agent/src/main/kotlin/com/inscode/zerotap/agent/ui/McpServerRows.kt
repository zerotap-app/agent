package com.inscode.zerotap.agent.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.inscode.zerotap.agent.R
import com.inscode.zerotap.agent.mcp.McpServerManager
import com.inscode.zerotap.agent.mcp.McpServerPreferences

/** The MCP server's switch and, while it is on, what another AI app needs to connect. */
@Composable
internal fun McpServerRows(preferences: McpServerPreferences, manager: McpServerManager, toolCount: Int) {
    val config by preferences.config.collectAsState()
    val status by manager.status.collectAsState()
    val context = LocalContext.current
    var isAskingNotifications by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) preferences.updateEnabled(true) }
    val about = when {
        !config.enabled -> stringResource(R.string.mcp_about)
        status.isRunning -> stringResource(R.string.mcp_running, toolCount)
        else -> stringResource(R.string.mcp_starting)
    }
    SwitchRow(stringResource(R.string.mcp_title), about, config.enabled) { on ->
        if (on && needsNotifications(context)) isAskingNotifications = true else preferences.updateEnabled(on)
    }
    AnimatedVisibility(config.enabled) { Connection(manager.getServerUrl()?.let { "$it/mcp" }, config.port, config.accessToken) { preferences.regenerateToken() } }
    if (isAskingNotifications) AskDialog(
        stringResource(R.string.mcp_notifications_title), stringResource(R.string.mcp_notifications_about), stringResource(R.string.mcp_notifications_allow),
        onConfirm = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }, onDismiss = { isAskingNotifications = false }
    )
}

/** Android 13 and later keep the server's service alive only with a notification the user allows. */
private fun needsNotifications(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationManagerCompat.from(context).areNotificationsEnabled()

@Composable
private fun Connection(url: String?, port: Int, token: String, onNewToken: () -> Unit) {
    val context = LocalContext.current
    var isTokenShown by remember { mutableStateOf(false) }
    var isReplacing by remember { mutableStateOf(false) }
    var isGuideOpen by remember { mutableStateOf(false) }
    Column {
        Hairline()
        DetailRow(stringResource(R.string.mcp_address), url ?: stringResource(R.string.mcp_no_address), isCode = url != null) { if (url != null) CopyAction { copy(context, url) } }
        Hairline()
        DetailRow(stringResource(R.string.mcp_token), if (isTokenShown) token else masked(token), isCode = true) {
            ShowAction(isTokenShown) { isTokenShown = !isTokenShown }
            CopyAction { copy(context, token) }
            IconAction(Icons.Rounded.Refresh, stringResource(R.string.mcp_new_token)) { isReplacing = true }
        }
        Hairline()
        LinkRow(stringResource(R.string.mcp_guide), stringResource(R.string.mcp_guide_about)) { isGuideOpen = true }
    }
    if (isReplacing) AskDialog(
        stringResource(R.string.mcp_new_token_title), stringResource(R.string.mcp_new_token_about), stringResource(R.string.mcp_new_token_confirm), danger = true,
        onConfirm = onNewToken, onDismiss = { isReplacing = false }
    )
    if (isGuideOpen) Sheet(stringResource(R.string.mcp_guide), onDismiss = { isGuideOpen = false }) {
        val address = url ?: "http://<phone-ip>:$port/mcp"
        Example(stringResource(R.string.mcp_guide_code), stringResource(R.string.mcp_guide_code_about), token) { "claude mcp add --transport http zerotap-agent \\\n  $address \\\n  --header \"Authorization: Bearer $it\"" }
        Example(stringResource(R.string.mcp_guide_desktop), stringResource(R.string.mcp_guide_desktop_about), token) { desktopConfig(address, it) }
    }
}

/** A name with its value under it, and what can be done with the value. */
@Composable
private fun DetailRow(name: String, value: String, isCode: Boolean, actions: @Composable () -> Unit) = RowFrame {
    Column(Modifier.weight(1f)) {
        Text(name, color = Ink.Muted, fontSize = 14.sp, lineHeight = 19.sp)
        Text(value, color = Ink.White, fontSize = 15.sp, lineHeight = 21.sp, fontFamily = if (isCode) FontFamily.Monospace else null, modifier = Modifier.padding(top = 3.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) { actions() }
}

/** Text to paste into another app. The token in it is hidden until asked for, and copied in full. */
@Composable
private fun Example(name: String, about: String, token: String, textWith: (String) -> String) {
    val context = LocalContext.current
    var isShown by remember { mutableStateOf(false) }
    RowFrame {
        RowText(name, about)
        ShowAction(isShown) { isShown = !isShown }
        CopyAction { copy(context, textWith(token)) }
    }
    Text(
        textWith(if (isShown) token else masked(token)), color = Ink.White, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.05f)).padding(16.dp)
    )
}

@Composable
private fun ShowAction(isShown: Boolean, onClick: () -> Unit) =
    IconAction(if (isShown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(if (isShown) R.string.mcp_hide_token else R.string.mcp_show_token), onClick)

@Composable
private fun CopyAction(onClick: () -> Unit) = IconAction(Icons.Rounded.ContentCopy, stringResource(R.string.copy), onClick)

private fun desktopConfig(address: String, token: String): String = """
"zerotap": {
  "command": "npx",
  "args": [
    "mcp-remote",
    "$address",
    "--header",
    "Authorization: Bearer $token",
    "--allow-http"
  ]
}""".trimIndent()

private fun masked(token: String): String = if (token.length <= 7) token else token.take(3) + "••••••••" + token.takeLast(4)

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}
