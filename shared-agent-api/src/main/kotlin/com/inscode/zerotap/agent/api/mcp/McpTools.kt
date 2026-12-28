package com.inscode.zerotap.agent.api.mcp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a phone app offers to other assistants over MCP. */
interface McpTools {
    val serverName: String
    val serverVersion: String

    /** Told to the assistant when it connects: how the tools are meant to be used together. */
    val instructions: String

    /** The tools the owner of the phone allows right now. */
    fun list(): List<McpTool>

    suspend fun call(name: String, arguments: JsonObject): McpAnswer
}

/** A tool as another assistant sees it. [readOnly] tools only look; the others can change something. */
data class McpTool(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonObject = NO_ARGUMENTS,
    val readOnly: Boolean = false
) {
    companion object {
        val NO_ARGUMENTS: JsonObject = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {})
        }
    }
}

/** What a tool gives back: words, a picture, or both. */
data class McpAnswer(val text: String?, val isError: Boolean = false, val picture: McpPicture? = null) {
    companion object {
        fun error(text: String): McpAnswer = McpAnswer(text, isError = true)
    }
}

/** A picture as MCP sends it, [data] in base64. */
data class McpPicture(val data: String, val mimeType: String)
