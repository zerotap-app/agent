package com.inscode.zerotap.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inscode.zerotap.agent.R
import com.inscode.zerotap.agent.accessibility.ScreenReaderPreferences

/** How deep the agent reads each app's layout. It is looked up on every screen read, so a change applies to the next step. */
@Composable
internal fun ScreenReadingRow(preferences: ScreenReaderPreferences) {
    var depth by remember { mutableIntStateOf(preferences.maxDepth) }
    RowFrame { RowText(stringResource(R.string.screen_reading_title), stringResource(R.string.screen_reading_description, ScreenReaderPreferences.DEFAULT_MAX_DEPTH)) }
    Row(Modifier.padding(horizontal = 8.dp)) {
        ScreenReaderPreferences.DEPTH_OPTIONS.forEach { option -> DepthOption(option, option == depth) { preferences.maxDepth = option; depth = option } }
    }
}

@Composable
private fun DepthOption(depth: Int, isSelected: Boolean, onSelect: () -> Unit) = Column(
    Modifier.semantics { role = Role.RadioButton; selected = isSelected }.pressable(onClick = onSelect).width(IntrinsicSize.Max).padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally
) {
    Text(depth.toString(), color = if (isSelected) Ink.White else Ink.Muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(2.dp).background(if (isSelected) Ink.White else Color.Transparent))
}
