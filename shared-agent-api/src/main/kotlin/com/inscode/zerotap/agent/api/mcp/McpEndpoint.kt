package com.inscode.zerotap.agent.api.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest

/** What to send back over HTTP; no [body] means an empty answer. */
data class McpReply(val status: Int, val body: String? = null)

/**
 * The MCP server of a phone app, without the HTTP part: one JSON-RPC message in, one answer out.
 *
 * It keeps nothing between two requests and gives out no session id, so any number of assistants
 * can use the phone side by side, and none has to connect again after the app was restarted.
 *
 * @param token the access key every request must carry; read each time, since it can be renewed.
 */
class McpEndpoint(private val tools: McpTools, private val token: () -> String) {

    /** Answers one POST. [authorization] is the request's `Authorization` header. */
    suspend fun answer(authorization: String?, body: String): McpReply {
        val message = runCatching { json.parseToJsonElement(body) }.getOrNull()
            ?: return McpReply(BAD_REQUEST, failure(JsonNull, PARSE_ERROR, "This is not JSON.").toString())
        if (!isAllowed(authorization)) return refuse(message)
        val answers = if (message is JsonArray) message.mapNotNull { answerOne(it) } else listOfNotNull(answerOne(message))
        return when {
            answers.isEmpty() -> McpReply(ACCEPTED)
            message is JsonArray -> McpReply(OK, JsonArray(answers).toString())
            else -> McpReply(OK, answers.single().toString())
        }
    }

    private fun isAllowed(authorization: String?): Boolean {
        val given = authorization?.takeIf { it.startsWith(BEARER, ignoreCase = true) }?.drop(BEARER.length)?.trim() ?: return false
        val expected = token()
        return expected.isNotEmpty() && MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())
    }

    /**
     * A wrong key is an HTTP 401. Only a tool call gets the reason as its result: the key was
     * renewed while the assistant was connected, and this way it can tell its user what to do.
     */
    private fun refuse(message: JsonElement): McpReply {
        val request = message as? JsonObject
        val id = request?.get("id") ?: JsonNull
        if (request?.text("method") != "tools/call") return McpReply(UNAUTHORIZED, failure(id, NOT_ALLOWED, WRONG_KEY).toString())
        return McpReply(OK, success(id) { putAnswer(McpAnswer.error(WRONG_KEY)) }.toString())
    }

    /** Null for a notification, which gets no answer. */
    private suspend fun answerOne(message: JsonElement): JsonObject? {
        val request = message as? JsonObject ?: return failure(JsonNull, INVALID_REQUEST, "A request must be a JSON object.")
        val id = request["id"]?.takeIf { it !is JsonNull } ?: return null
        val params = request["params"] as? JsonObject ?: JsonObject(emptyMap())
        return when (val method = request.text("method")) {
            "initialize" -> initialize(id, params.text("protocolVersion"))
            "ping" -> success(id) {}
            "tools/list" -> success(id) { putJsonArray("tools") { tools.list().forEach { add(describe(it)) } } }
            "tools/call" -> call(id, params)
            else -> failure(id, METHOD_NOT_FOUND, "Method not found: $method")
        }
    }

    private fun initialize(id: JsonElement, asked: String?): JsonObject = success(id) {
        put("protocolVersion", if (asked in VERSIONS) asked else VERSIONS.first())
        putJsonObject("capabilities") { putJsonObject("tools") { put("listChanged", false) } }
        putJsonObject("serverInfo") { put("name", tools.serverName); put("version", tools.serverVersion) }
        put("instructions", tools.instructions)
    }

    private fun describe(tool: McpTool): JsonObject = buildJsonObject {
        put("name", tool.name)
        put("title", tool.title)
        put("description", tool.description)
        put("inputSchema", tool.inputSchema)
        putJsonObject("annotations") { put("title", tool.title); put("readOnlyHint", tool.readOnly) }
    }

    private suspend fun call(id: JsonElement, params: JsonObject): JsonObject {
        val name = params.text("name") ?: return failure(id, INVALID_PARAMS, "The name of the tool is missing.")
        if (tools.list().none { it.name == name }) return failure(id, INVALID_PARAMS, "There is no tool \"$name\", or it is switched off on the phone.")
        val answer = try {
            tools.call(name, params["arguments"] as? JsonObject ?: JsonObject(emptyMap()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            McpAnswer.error("$name failed: ${e.message ?: e.javaClass.simpleName}")
        }
        return success(id) { putAnswer(answer) }
    }

    private fun JsonObjectBuilder.putAnswer(answer: McpAnswer) {
        putJsonArray("content") {
            answer.text?.let { addJsonObject { put("type", "text"); put("text", it) } }
            answer.picture?.let { addJsonObject { put("type", "image"); put("data", it.data); put("mimeType", it.mimeType) } }
        }
        put("isError", answer.isError)
    }

    private fun success(id: JsonElement, result: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", buildJsonObject(result))
    }

    private fun failure(id: JsonElement, code: Int, message: String): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") { put("code", code); put("message", message) }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        /** Versions of the protocol whose requests look the same to this server, newest first. */
        val VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
        const val BEARER = "Bearer "
        const val WRONG_KEY = "The access key is missing or was renewed. Copy the current one from the MCP server page on the phone into this assistant's settings, then connect again."

        const val OK = 200
        const val ACCEPTED = 202
        const val BAD_REQUEST = 400
        const val UNAUTHORIZED = 401

        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602
        const val NOT_ALLOWED = -32001
    }
}
