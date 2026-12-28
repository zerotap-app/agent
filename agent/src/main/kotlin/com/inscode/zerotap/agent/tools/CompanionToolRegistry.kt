package com.inscode.zerotap.agent.tools

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import timber.log.Timber

/**
 * Central registry for all companion-agent tools.
 *
 * Both the AIDL service (for the zerotap base app) and the MCP HTTP server
 * (for external clients such as Claude Code or Cursor) query this same registry.
 */
class CompanionToolRegistry {

    private val tools = mutableMapOf<String, CompanionTool>()

    /** Register a tool. Overwrites any existing tool with the same name. */
    fun register(tool: CompanionTool) {
        tools[tool.name] = tool
        Timber.d("Registered tool: ${tool.name}")
    }

    /** Remove a tool by name. No-op if the tool does not exist. */
    fun unregister(name: String) {
        tools.remove(name)
        Timber.d("Unregistered tool: $name")
    }

    /**
     * Return a JSON array describing every registered tool.
     *
     * Each element contains: name, description, inputSchema, category.
     */
    fun listToolsJson(): String {
        val array = buildJsonArray {
            for (tool in tools.values) {
                add(buildJsonObject {
                    put("name", tool.name)
                    put("description", tool.description)
                    put("inputSchema", tool.inputSchema)
                    put("category", tool.category)
                })
            }
        }
        return array.toString()
    }

    /** Execute a tool by name, returning an error result if the tool is missing or throws. */
    suspend fun callTool(name: String, arguments: JsonObject): CompanionToolResult {
        val tool = tools[name]
            ?: return CompanionToolResult(success = false, error = "Unknown tool: $name")
        return try {
            tool.execute(arguments)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoSuchElementException) {
            CompanionToolResult(success = false, error = "$name is missing: ${missing(tool, arguments).joinToString(", ").ifEmpty { "an argument" }}.")
        } catch (e: IllegalArgumentException) {
            // A number that is not one, or a list given as text
            CompanionToolResult(success = false, error = "The arguments of $name do not match its schema: ${reasonOf(e)}")
        } catch (e: Exception) {
            Timber.e(e, "Tool execution failed: $name")
            CompanionToolResult(success = false, error = e.message ?: "Unknown error")
        }
    }

    /** The first line, without the class names that mean nothing in a release build: "Element is not a JsonArray". */
    private fun reasonOf(e: IllegalArgumentException): String = e.message.orEmpty().lineSequence().first().replace(CLASS_NAME, "")

    /** What the tool's schema asks for and [arguments] lack; the reason is only for show. */
    private fun missing(tool: CompanionTool, arguments: JsonObject): List<String> =
        (tool.inputSchema["required"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }.filter { it !in arguments && it != "reason" }

    /** Serialize a [CompanionToolResult] to a JSON string. */
    fun callToolResultToJson(result: CompanionToolResult): String {
        return buildJsonObject {
            put("success", result.success)
            result.result?.let { put("result", it) }
            result.error?.let { put("error", it) }
        }.toString()
    }

    /** Every registered tool, in the order of registration. */
    fun all(): List<CompanionTool> = tools.values.toList()

    /** Return the names of all registered tools. */
    fun getToolNames(): List<String> = tools.keys.toList()

    /** Check whether a tool with the given name is registered. */
    fun hasTool(name: String): Boolean = name in tools

    /** Remove all registered tools. */
    fun clear() {
        tools.clear()
        Timber.d("All tools cleared")
    }

    private companion object {
        val CLASS_NAME = Regex("""(?<=Element )class \S+ """)
    }
}
