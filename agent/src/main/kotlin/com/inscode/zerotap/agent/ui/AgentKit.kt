package com.inscode.zerotap.agent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inscode.zerotap.agent.R

/*
 * The look of the zerotap app, as much of it as this app needs: black, white
 * and greys, rows between hairlines, one main action at the bottom.
 */

internal object Ink {
    val White = Color(0xFFF5F5F7)
    val Muted = Color(0xFF8E8E96)
    val Faint = Color(0xFF65656D)
    val Raised = Color(0xFF141416)
    val Menu = Color(0xFF1E1E21)
    val Hairline = Color.White.copy(alpha = 0.08f)
    val Danger = Color(0xFFFF6961)
    val Good = Color(0xFF34C759)
}

/** A page of rows under a large title; [bottom] stays at the lower edge. */
@Composable
internal fun Page(title: String, eyebrow: String? = null, bottom: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 36.dp)) {
                if (eyebrow != null) Text(eyebrow, color = Ink.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp))
                Text(title, color = Ink.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, modifier = Modifier.padding(horizontal = 20.dp))
                content()
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))))
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = bottom)
    }
}

/** Plain words: what a page is for, or why something is so. */
@Composable
internal fun PageText(text: String, modifier: Modifier = Modifier) = Text(text, color = Ink.Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp))

@Composable
internal fun RowsTitle(text: String) = Text(text, color = Ink.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp))

@Composable
internal fun Hairline() = Box(Modifier.padding(start = 20.dp).fillMaxWidth().height(1.dp).background(Ink.Hairline))

/** Opens something; its present value stands before the arrow. */
@Composable
internal fun LinkRow(title: String, about: String? = null, value: String? = null, onClick: () -> Unit) = RowFrame(Modifier.rowPressable(onClick = onClick)) {
    RowText(title, about)
    if (value != null) Text(value, color = Ink.Muted, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Ink.Faint, modifier = Modifier.padding(start = 6.dp).size(20.dp))
}

/** Something to turn on or off. */
@Composable
internal fun SwitchRow(title: String, about: String? = null, on: Boolean, enabled: Boolean = true, aboutLines: Int = Int.MAX_VALUE, onChange: (Boolean) -> Unit) {
    val state = stringResource(if (on) R.string.state_on else R.string.state_off)
    RowFrame(Modifier.semantics { stateDescription = state }.rowPressable(enabled, Role.Switch) { onChange(!on) }.graphicsLayer { alpha = if (enabled) 1f else DISABLED }) {
        RowText(title, about, aboutLines)
        Toggle(on, Modifier.padding(start = 14.dp))
    }
}

/** One step of a few to follow. */
@Composable
internal fun StepRow(number: Int, text: String) = RowFrame {
    Text(number.toString(), color = Ink.Faint, fontSize = 16.sp, modifier = Modifier.width(30.dp))
    RowText(text)
}

@Composable
internal fun RowFrame(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().then(modifier).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
internal fun RowScope.RowText(title: String, about: String? = null, aboutLines: Int = Int.MAX_VALUE) = Column(Modifier.weight(1f)) {
    Text(title, color = Ink.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp)
    if (about != null) Text(about, color = Ink.Muted, fontSize = 14.sp, lineHeight = 19.sp, maxLines = aboutLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
}

@Composable
private fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = 0.16f), tween(SWAP_MS), label = "track")
    val knob by animateColorAsState(if (on) Color.Black else Ink.White, tween(SWAP_MS), label = "knob")
    val at by animateDpAsState(if (on) 23.dp else 3.dp, spring(dampingRatio = 0.86f, stiffness = 420f), label = "knob_at")
    Box(modifier.size(width = 50.dp, height = 30.dp).clip(CircleShape).background(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = at).size(24.dp).clip(CircleShape).background(knob))
    }
}

/** The one main action of a page or a sheet. */
@Composable
internal fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().height(56.dp).pressable(enabled, scale = 0.97f, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.clip(RoundedCornerShape(16.dp)).background(Color.White),
    contentAlignment = Alignment.Center
) { Text(text, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }

/** A secondary action: words only. */
@Composable
internal fun QuietButton(text: String, modifier: Modifier = Modifier, color: Color = Ink.Muted, onClick: () -> Unit) =
    Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = modifier.pressable(scale = 0.96f, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp))

@Composable
internal fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit) =
    Icon(icon, contentDescription = description, tint = Ink.Muted, modifier = Modifier.pressable(scale = 0.86f, onClick = onClick).padding(11.dp).size(20.dp))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Raised,
    dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.3f)) }
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(title, color = Ink.White, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp))
        content()
    }
}

/** Asks before something with an effect that is not obvious. */
@Composable
internal fun AskDialog(title: String, text: String, confirm: String, danger: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) = Dialog(onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink.Menu).padding(start = 22.dp, end = 12.dp, top = 22.dp, bottom = 10.dp)) {
        Text(title, color = Ink.White, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 10.dp))
        Text(text, color = Ink.Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp, end = 10.dp))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
            QuietButton(stringResource(R.string.cancel), onClick = onDismiss)
            QuietButton(confirm, color = if (danger) Ink.Danger else Ink.White) { onDismiss(); onConfirm() }
        }
    }
}

/** Gives under the finger and springs back, without a ripple. */
internal fun Modifier.pressable(enabled: Boolean = true, scale: Float = 0.94f, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shown by animateFloatAsState(if (pressed) scale else 1f, if (pressed) tween(110) else spring(dampingRatio = 0.55f, stiffness = 600f), label = "press")
    graphicsLayer { scaleX = shown; scaleY = shown }.clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

/** A row that lights up while pressed. */
internal fun Modifier.rowPressable(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val light by animateFloatAsState(if (pressed) 0.07f else 0f, tween(if (pressed) 60 else 240), label = "row_press")
    background(Color.White.copy(alpha = light)).clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

private const val SWAP_MS = 180
private const val DISABLED = 0.45f
