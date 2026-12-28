package com.inscode.zerotap.agent.tools

import kotlinx.serialization.json.JsonObject

/**
 * Represents a single tool that can be invoked via AIDL or MCP.
 *
 * @param name Unique tool identifier (e.g. "click_node", "type_text").
 * @param description Human-readable description shown to LLM / caller.
 * @param inputSchema JSON Schema describing the expected [JsonObject] arguments.
 * @param category Logical grouping for the tool (default "accessibility").
 * @param execute Suspend function that performs the tool action and returns a [CompanionToolResult].
 */
data class CompanionTool(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
    val category: String = "accessibility",
    val execute: suspend (JsonObject) -> CompanionToolResult,
)

/**
 * Result returned after executing a [CompanionTool].
 */
data class CompanionToolResult(
    val success: Boolean,
    val result: String? = null,
    val error: String? = null,
)
