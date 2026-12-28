package com.inscode.zerotap.agent.mcp

import com.inscode.zerotap.agent.BuildConfig
import com.inscode.zerotap.agent.api.mcp.McpAnswer
import com.inscode.zerotap.agent.api.mcp.McpPicture
import com.inscode.zerotap.agent.api.mcp.McpTool
import com.inscode.zerotap.agent.api.mcp.McpTools
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import kotlinx.serialization.json.JsonObject

/** The companion's own tools, for assistants that want to do every tap themselves. */
class CompanionMcpTools(private val registry: CompanionToolRegistry, private val preferences: McpServerPreferences) : McpTools {
    override val serverName = "zerotap-agent"
    override val serverVersion: String = BuildConfig.VERSION_NAME
    override val instructions =
        "These tools are the hands and eyes of an Android phone: read the screen with get_screen_state, act, then read it again. " +
            "Prefer click_node over tap_screen, and find_app before launch_app when the package name is not known."

    /** An empty selection means every tool: that is the default here. */
    override fun list(): List<McpTool> {
        val chosen = preferences.config.value.enabledTools
        return registry.all().filter { chosen.isEmpty() || it.name in chosen }.map(::describe)
    }

    override suspend fun call(name: String, arguments: JsonObject): McpAnswer {
        val result = registry.callTool(name, arguments)
        if (!result.success) return McpAnswer.error(result.error ?: "$name failed.")
        val text = result.result.orEmpty()
        return if (name == SCREENSHOT) McpAnswer("The screen as it is now.", picture = McpPicture(text, "image/jpeg")) else McpAnswer(text.ifEmpty { "Done." })
    }

    private fun describe(tool: CompanionTool) = McpTool(
        name = tool.name,
        title = tool.name.replace('_', ' ').replaceFirstChar(Char::uppercase),
        description = if (tool.name == SCREENSHOT) SCREENSHOT_ABOUT else tool.description,
        inputSchema = tool.inputSchema,
        readOnly = tool.name in ONLY_LOOK
    )

    private companion object {
        const val SCREENSHOT = "take_screenshot"

        /** zerotap itself gets the picture with its next message; over MCP it is part of the answer. */
        const val SCREENSHOT_ABOUT = "A picture of the current screen, for photos, maps, charts and games. Prefer get_screen_state when words are enough. " +
            "The picture is scaled down: multiply its coordinates by 100 / scale before using them in tap_screen."
        val ONLY_LOOK = setOf("get_screen_state", SCREENSHOT, "get_device_status", "find_app", "await_screen_change", "read_page")
    }
}
