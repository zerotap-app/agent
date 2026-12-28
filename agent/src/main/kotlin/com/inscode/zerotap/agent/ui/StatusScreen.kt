package com.inscode.zerotap.agent.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inscode.zerotap.agent.AgentApplication
import com.inscode.zerotap.agent.BuildConfig
import com.inscode.zerotap.agent.R

/** The app's own screen while the accessibility service is on: what AI may use, and through which app. */
@Composable
internal fun StatusScreen() {
    val context = LocalContext.current
    val app = AgentApplication.instance
    val toolbox = remember { AgentToolbox(context.applicationContext, app.toolRegistry, app.toolPreferences) }
    val isZerotapInstalled = remember { context.packageManager.getLaunchIntentForPackage(ZEROTAP_PACKAGE) != null }
    var areToolsOpen by remember { mutableStateOf(false) }
    Page(
        title = stringResource(R.string.app_name),
        bottom = { PrimaryButton(stringResource(if (isZerotapInstalled) R.string.open_zerotap else R.string.install_zerotap)) { openZerotap(context) } }
    ) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)) {
            Box(Modifier.padding(top = 7.dp, end = 10.dp).size(8.dp).clip(CircleShape).background(Ink.Good))
            Text(stringResource(if (isZerotapInstalled) R.string.status_on else R.string.status_on_alone), color = Ink.Muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
        LinkRow(stringResource(R.string.tools_title), stringResource(R.string.tools_about), stringResource(R.string.tools_count, toolbox.usable, toolbox.total)) { areToolsOpen = true }
        Hairline()
        McpServerRows(app.mcpPreferences, app.mcpServerManager, toolbox.usable)
        RowsTitle(stringResource(R.string.permissions_title))
        PermissionRows(toolbox)
        RowsTitle(stringResource(R.string.advanced_title))
        ScreenReadingRow(app.screenReaderPreferences)
        Text(stringResource(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE), color = Ink.Faint, fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 32.dp))
        QuietButton(RELEASES.removePrefix("https://"), Modifier.padding(start = 4.dp)) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))) }
    }
    if (areToolsOpen) ToolsSheet(toolbox) { areToolsOpen = false }
}

/** Opens the zerotap app, or its page in Google Play when it is not on this phone. */
private fun openZerotap(context: Context) =
    context.startActivity(context.packageManager.getLaunchIntentForPackage(ZEROTAP_PACKAGE) ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$ZEROTAP_PACKAGE")))

private const val ZEROTAP_PACKAGE = "com.inscode.zerotap"
private const val RELEASES = "https://github.com/zerotap-app/agent/releases"
