package com.inscode.zerotap.agent.api

import kotlinx.serialization.Serializable

@Serializable
data class ScreenState(
    val packageName: String,
    val activityName: String? = null,
    val nodes: List<UiNode> = emptyList(),
    val timestamp: Long = 0,
    val packageGroups: Map<String, List<UiNode>> = emptyMap()
)

@Serializable
data class UiNode(
    val id: String? = null,
    val className: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val bounds: UiBounds? = null,
    val isClickable: Boolean = false,
    val isScrollable: Boolean = false,
    val isEditable: Boolean = false,
    val isChecked: Boolean = false,
    val isEnabled: Boolean = true,
    val isFocused: Boolean = false,
    val isSelected: Boolean = false,
    val stateDescription: String? = null,
    val nodeId: String? = null,
    val value: String? = null,
    val children: List<UiNode> = emptyList()
)

@Serializable
data class UiBounds(val left: Int, val top: Int, val right: Int, val bottom: Int)
