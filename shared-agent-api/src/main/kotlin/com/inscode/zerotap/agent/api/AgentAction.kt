package com.inscode.zerotap.agent.api

import kotlinx.serialization.Serializable

@Serializable
sealed class AgentAction {
    @Serializable data class ClickNode(val nodeId: String) : AgentAction()
    @Serializable data class LongClickNode(val nodeId: String) : AgentAction()
    @Serializable data class TapOnScreen(val x: Int, val y: Int) : AgentAction()
    @Serializable data class LongTapOnScreen(val x: Int, val y: Int, val durationMs: Long = 1000) : AgentAction()
    @Serializable data class SwipeOnScreen(val startX: Int, val startY: Int, val endX: Int, val endY: Int, val durationMs: Long = 300, val holdMs: Long = 0) : AgentAction()
    /** Picks up what lies under the start by holding it there, carries it to the end and drops it. [turnPage] ("left", "right"): over that edge, onto the next page. */
    @Serializable data class DragAndDrop(val startX: Int, val startY: Int, val endX: Int, val endY: Int, val durationMs: Long = 800, val turnPage: String? = null) : AgentAction()
    /** Two fingers around a point: a [factor] of 2 shows things twice as large, 0.5 half as large. */
    @Serializable data class Zoom(val x: Int, val y: Int, val factor: Float) : AgentAction()
    @Serializable data class TypeText(val text: String) : AgentAction()
    @Serializable data class SubmitText(val text: String) : AgentAction()
    @Serializable data class LaunchApp(val packageName: String) : AgentAction()
    @Serializable data object NavigateBack : AgentAction()
    @Serializable data object NavigateHome : AgentAction()
    @Serializable data object NavigateRecents : AgentAction()
    @Serializable data object ShowAllApps : AgentAction()
    @Serializable data class AwaitScreenChange(val timeoutMs: Long = 3000) : AgentAction()
    @Serializable data class MoveFloatingWidget(val position: String) : AgentAction()
    @Serializable data class TakeScreenshot(
        val reason: String = "",
        val quality: Int = 70,
        val scale: Int = 50
    ) : AgentAction()
}
