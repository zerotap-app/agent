package com.inscode.zerotap.agent.tools

import com.inscode.zerotap.agent.BuildConfig
import com.inscode.zerotap.agent.accessibility.CompanionAccessibilityService
import com.inscode.zerotap.agent.api.ActionResult
import com.inscode.zerotap.agent.api.AgentAction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.putJsonArray

/**
 * Registers the accessibility tools into a [CompanionToolRegistry].
 *
 * Each tool maps incoming JSON arguments to an [AgentAction], delegates execution to
 * [CompanionAccessibilityService], and wraps the result in a [CompanionToolResult].
 */
object AccessibilityToolsRegistrar {

    /** All accessibility tools, in display order. */
    fun allTools(): List<CompanionTool> = listOf(
        getScreenState(),
        getDeviceStatus(),
        clickNode(),
        longClickNode(),
        tapScreen(),
        longTapScreen(),
        swipeScreen(),
        dragAndDrop(),
        zoomScreen(),
        typeText(),
        submitText(),
        launchApp(),
        findApp(),
        navigateBack(),
        navigateHome(),
        navigateRecents(),
        showAllApps(),
        awaitScreenChange(),
        takeScreenshot(),
        readPage(),
    )

    fun registerAll(registry: CompanionToolRegistry) {
        allTools().forEach { registry.register(it) }
    }

    /** Register only tools that are enabled in preferences. */
    fun registerEnabled(registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        allTools().forEach { tool ->
            if (toolPreferences.isToolEnabled(tool.name)) {
                registry.register(tool)
            } else {
                registry.unregister(tool.name)
            }
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private fun executeAction(action: AgentAction): CompanionToolResult {
        val service = CompanionAccessibilityService.instance
            ?: return CompanionToolResult(success = false, error = "Accessibility service not running")
        return when (val result = service.executeAction(action)) {
            is ActionResult.Success -> CompanionToolResult(success = true, result = result.data ?: result.message)
            is ActionResult.Error -> CompanionToolResult(success = false, error = "${result.code}: ${result.message}")
        }
    }

    /** Build a JSON Schema object with the given required properties. Adds 'reason' to all tools. */
    private fun schema(
        required: List<String> = emptyList(),
        properties: JsonObject = buildJsonObject {},
        includeReason: Boolean = true,
    ): JsonObject = buildJsonObject {
        put("type", "object")
        val allProps = buildJsonObject {
            properties.forEach { (k, v) -> put(k, v) }
            if (includeReason) {
                put("reason", stringProp("Reason for performing this action"))
            }
        }
        put("properties", allProps)
        val allRequired = if (includeReason) required + "reason" else required
        if (allRequired.isNotEmpty()) {
            putJsonArray("required") { allRequired.forEach { add(JsonPrimitive(it)) } }
        }
    }

    private fun stringProp(description: String) = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    private fun intProp(description: String) = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }

    private fun numberProp(description: String) = buildJsonObject {
        put("type", "number")
        put("description", description)
    }

    // ── tool definitions ────────────────────────────────────────────────

    private fun clickNode() = CompanionTool(
        name = "click_node",
        description = "Click a UI element by its nid from get_screen_state output. Preferred over tap_screen for reliability. If click_node fails after 2 tries, switch to tap_screen using bounds coordinates.",
        inputSchema = schema(
            required = listOf("nid", "content"),
            properties = buildJsonObject {
                put("nid", stringProp("The nid attribute of the element to click (from get_screen_state output)"))
                put("content", stringProp("Content of the node being clicked (text, description, or class)"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.ClickNode(nodeId = args.getValue("nid").jsonPrimitive.content))
    }

    private fun longClickNode() = CompanionTool(
        name = "long_click_node",
        description = "Long-click (press and hold) a UI element by its nid from get_screen_state output. Use for context menus or actions that require holding.",
        inputSchema = schema(
            required = listOf("nid", "content"),
            properties = buildJsonObject {
                put("nid", stringProp("The nid attribute of the element to long-click (from get_screen_state output)"))
                put("content", stringProp("Content of the node being long-clicked"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.LongClickNode(nodeId = args.getValue("nid").jsonPrimitive.content))
    }

    private fun tapScreen() = CompanionTool(
        name = "tap_screen",
        description = "Tap at screen coordinates (x, y). Use as fallback when click_node fails, or for elements without nid. Calculate coordinates from the b (bounds) attribute in get_screen_state: x = (left+right)/2, y = (top+bottom)/2.",
        inputSchema = schema(
            required = listOf("x", "y", "content"),
            properties = buildJsonObject {
                put("x", intProp("X coordinate"))
                put("y", intProp("Y coordinate"))
                put("content", stringProp("Content of the item being tapped on"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.TapOnScreen(
            x = args.getValue("x").jsonPrimitive.int,
            y = args.getValue("y").jsonPrimitive.int,
        ))
    }

    private fun longTapScreen() = CompanionTool(
        name = "long_tap_screen",
        description = "Long-press at screen coordinates. Use for context menus or long-tap actions. Calculate coordinates from the b (bounds) attribute in get_screen_state.",
        inputSchema = schema(
            required = listOf("x", "y", "content"),
            properties = buildJsonObject {
                put("x", intProp("X coordinate"))
                put("y", intProp("Y coordinate"))
                put("content", stringProp("Content of the item being long-tapped"))
                put("duration_ms", intProp("Duration in milliseconds (default 1000)"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.LongTapOnScreen(
            x = args.getValue("x").jsonPrimitive.int,
            y = args.getValue("y").jsonPrimitive.int,
            durationMs = args["duration_ms"]?.jsonPrimitive?.longOrNull ?: 1000L,
        ))
    }

    private fun swipeScreen() = CompanionTool(
        name = "swipe_screen",
        description = "Swipe between two screen points. Use for scrolling (swipe up to scroll down) or horizontal navigation. Calculate coordinates from bounds in get_screen_state.",
        inputSchema = schema(
            required = listOf("start_x", "start_y", "end_x", "end_y"),
            properties = buildJsonObject {
                put("start_x", intProp("Start X coordinate"))
                put("start_y", intProp("Start Y coordinate"))
                put("end_x", intProp("End X coordinate"))
                put("end_y", intProp("End Y coordinate"))
                put("duration_ms", intProp("Swipe duration in milliseconds (default 300)"))
                put("hold_ms", intProp("Rest the finger at the end for this many milliseconds, so a list stops there instead of running on (default 0)"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.SwipeOnScreen(
            startX = args.getValue("start_x").jsonPrimitive.int,
            startY = args.getValue("start_y").jsonPrimitive.int,
            endX = args.getValue("end_x").jsonPrimitive.int,
            endY = args.getValue("end_y").jsonPrimitive.int,
            durationMs = args["duration_ms"]?.jsonPrimitive?.longOrNull ?: 300L,
            holdMs = args["hold_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
        ))
    }

    private fun dragAndDrop() = CompanionTool(
        name = "drag_and_drop",
        description = "Press and hold an item until it is picked up, carry it to another place and drop it there. Use to move or reorder things: app icons, widgets, list rows with a drag handle, cards, calendar events. Dropping an app icon on another icon makes a folder, on a folder adds it. Not for scrolling, sliders or the resize handles of a selected widget: use swipe_screen, also when holding only selects text. Calculate coordinates from bounds in get_screen_state; for a row with a drag handle start on the handle. Things shift while they are carried, so check on the next screen where the item landed and move it again if needed.",
        inputSchema = schema(
            required = listOf("start_x", "start_y", "end_x", "end_y", "content"),
            properties = buildJsonObject {
                put("start_x", intProp("X coordinate of the item"))
                put("start_y", intProp("Y coordinate of the item"))
                put("end_x", intProp("X coordinate of the place to drop it"))
                put("end_y", intProp("Y coordinate of the place to drop it"))
                put("content", stringProp("What is being moved, and where to"))
                put("duration_ms", intProp("How long carrying it takes in milliseconds (default 800)"))
                put("turn_page", stringProp("\"left\" or \"right\": carry the item over that edge first, so the home screen turns to the page beyond it, and drop it there at the end coordinates. Leave out to stay on this page"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.DragAndDrop(
            startX = args.getValue("start_x").jsonPrimitive.int,
            startY = args.getValue("start_y").jsonPrimitive.int,
            endX = args.getValue("end_x").jsonPrimitive.int,
            endY = args.getValue("end_y").jsonPrimitive.int,
            durationMs = args["duration_ms"]?.jsonPrimitive?.longOrNull ?: 800L,
            turnPage = args["turn_page"]?.jsonPrimitive?.contentOrNull,
        ))
    }

    private fun zoomScreen() = CompanionTool(
        name = "zoom_screen",
        description = "Zoom in or out with two fingers (pinch) around a point: maps, photos, documents, web pages, the camera. Choose a point in the middle of the map or picture, away from the edges and from panels lying over it.",
        inputSchema = schema(
            required = listOf("x", "y", "factor"),
            properties = buildJsonObject {
                put("x", intProp("X coordinate of the point to zoom around"))
                put("y", intProp("Y coordinate of the point to zoom around"))
                put("factor", numberProp("How much larger things should get: 2 is twice as large, 4 four times, 0.5 half as large (zoom out). From 0.125 to 8"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.Zoom(
            x = args.getValue("x").jsonPrimitive.int,
            y = args.getValue("y").jsonPrimitive.int,
            factor = args.getValue("factor").jsonPrimitive.float,
        ))
    }

    private fun typeText() = CompanionTool(
        name = "type_text",
        description = "Type text into the currently focused input field. First click on the input field using click_node or tap_screen, verify it has focus (focused attribute in screen state), then call type_text.",
        inputSchema = schema(
            required = listOf("text"),
            properties = buildJsonObject { put("text", stringProp("Text to type")) },
        ),
    ) { args ->
        executeAction(AgentAction.TypeText(text = args.getValue("text").jsonPrimitive.content))
    }

    private fun submitText() = CompanionTool(
        name = "submit_text",
        description = "Press Enter / IME action on the current input field. Use when there is no visible submit button in the UI, or to confirm search queries and form inputs.",
        inputSchema = schema(
            properties = buildJsonObject { put("text", stringProp("Optional text to set before submitting (default empty)")) },
        ),
    ) { args ->
        executeAction(AgentAction.SubmitText(text = args["text"]?.jsonPrimitive?.content ?: ""))
    }

    private fun launchApp() = CompanionTool(
        name = "launch_app",
        description = "Launch an app by its Android package name. If the package name is unknown, use find_app first to search by keyword.",
        inputSchema = schema(
            required = listOf("package_name"),
            properties = buildJsonObject { put("package_name", stringProp("Android package name (e.g. com.example.app)")) },
        ),
    ) { args ->
        executeAction(AgentAction.LaunchApp(packageName = args.getValue("package_name").jsonPrimitive.content))
    }

    private fun navigateBack() = CompanionTool(
        name = "navigate_back",
        description = "Press the back button",
        inputSchema = schema(),
    ) { _ ->
        executeAction(AgentAction.NavigateBack)
    }

    private fun navigateHome() = CompanionTool(
        name = "navigate_home",
        description = "Press the home button",
        inputSchema = schema(),
    ) { _ ->
        executeAction(AgentAction.NavigateHome)
    }

    private fun navigateRecents() = CompanionTool(
        name = "navigate_recents",
        description = "Open recent apps",
        inputSchema = schema(),
    ) { _ ->
        executeAction(AgentAction.NavigateRecents)
    }

    private fun showAllApps() = CompanionTool(
        name = "show_all_apps",
        description = "Show all installed apps",
        inputSchema = schema(),
    ) { _ ->
        executeAction(AgentAction.ShowAllApps)
    }

    private fun awaitScreenChange() = CompanionTool(
        name = "await_screen_change",
        description = "Wait for the screen content to change. Returns when new content is detected or timeout expires. Use after actions that trigger async updates (sending messages, loading pages).",
        inputSchema = schema(
            properties = buildJsonObject { put("timeout_ms", intProp("Maximum wait time in milliseconds (default 3000)")) },
        ),
    ) { args ->
        executeAction(AgentAction.AwaitScreenChange(
            timeoutMs = args["timeout_ms"]?.jsonPrimitive?.longOrNull ?: 3000L,
        ))
    }

    private fun takeScreenshot() = CompanionTool(
        name = "take_screenshot",
        description = "Capture a screenshot of the current screen. The captured image is delivered to you as an image attachment in the very next user message (NOT inside this tool's result — the tool result is only a short confirmation string). Inspect that following user message to see the image. Use this tool when text-based screen state from get_screen_state is insufficient — e.g. for photos, charts, maps, games, or graphical UI without standard accessibility nodes. Prefer get_screen_state when text is enough as screenshots use more tokens.",
        inputSchema = schema(
            properties = buildJsonObject {
                put("quality", intProp("JPEG quality 1-100 (default 70)"))
                put("scale", intProp("Scale percentage 1-100 (default 50)"))
            },
        ),
    ) { args ->
        executeAction(AgentAction.TakeScreenshot(
            quality = args["quality"]?.jsonPrimitive?.intOrNull ?: 70,
            scale = args["scale"]?.jsonPrimitive?.intOrNull ?: 50,
        ))
    }

    private fun readPage() = CompanionTool(
        name = "read_page",
        description = "Returns the text of the whole web page on screen, also of what is not scrolled into view, without scrolling. Only for web pages; use it instead of swiping through one. A line marked [folded nid=…] opens more text that is not listed yet: click_node that nid, then read the page again.",
        inputSchema = schema(),
    ) {
        val service = CompanionAccessibilityService.instance
        val text = service?.readWebPage()
        when {
            service == null -> CompanionToolResult(success = false, error = "Accessibility service not running")
            text.isNullOrEmpty() -> CompanionToolResult(success = false, error = "NO_PAGE: There is no web page with text on screen")
            else -> CompanionToolResult(success = true, result = text)
        }
    }

    private fun getScreenState() = CompanionTool(
        name = "get_screen_state",
        description = "Read the current UI hierarchy as structured text. Returns HTML-like nodes with attributes: txt (visible text), dsc (accessibility description), nid (node ID for click_node/long_click_node), b (bounds as left,top,right,bottom for tap_screen coordinates; present on elements you can act on \u2014 a node without it sits inside an interactive ancestor, click that ancestor by nid), and flags like clickable, scrollable, editable, focused, checked, selected. Always call this first to understand what is on screen before taking actions.",
        inputSchema = schema(includeReason = false),
        category = "observation",
    ) { args ->
        val service = CompanionAccessibilityService.instance
            ?: return@CompanionTool CompanionToolResult(success = false, error = "Accessibility service not running")
        // Debug builds accept a depth override so the depth setting can be compared on one screen.
        val depthOverride = if (BuildConfig.DEBUG) args["debug_max_depth"]?.jsonPrimitive?.intOrNull else null
        val screenState = service.readScreenState(depthOverride)
        val formatted = ScreenStateFormatter.format(screenState)
        CompanionToolResult(success = true, result = formatted)
    }

    private fun getDeviceStatus() = CompanionTool(
        name = "get_device_status",
        description = "Check whether the accessibility service is running and ready",
        inputSchema = schema(includeReason = false),
        category = "observation",
    ) { _ ->
        val service = CompanionAccessibilityService.instance
        val json = buildJsonObject {
            put("accessibility_enabled", service != null)
            put("ready", service != null)
            if (service == null) {
                put("reason", "Accessibility service not running")
            }
        }
        CompanionToolResult(success = true, result = json.toString())
    }

    private fun findApp() = CompanionTool(
        name = "find_app",
        description = "Find installed apps by keywords. Searches app names and package names. Provide multiple keyword variations for better results.",
        inputSchema = schema(
            required = listOf("keywords"),
            properties = buildJsonObject {
                put("keywords", buildJsonObject {
                    put("type", "array")
                    put("description", "Keywords to search for (e.g. [\"whatsapp\", \"whats app\"])")
                    put("items", buildJsonObject { put("type", "string") })
                })
            },
        ),
    ) { args ->
        val keywords = args["keywords"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.map { it.lowercase().trim() }
            ?.filter { it.isNotEmpty() }
            ?: return@CompanionTool CompanionToolResult(success = false, error = "Missing keywords")
        if (keywords.isEmpty()) {
            return@CompanionTool CompanionToolResult(success = false, error = "No valid keywords")
        }
        val context = CompanionAccessibilityService.instance?.applicationContext
            ?: return@CompanionTool CompanionToolResult(success = false, error = "No context available")
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_ALL)
            .filter { ri ->
                val pkg = ri.activityInfo.packageName.lowercase()
                val name = ri.loadLabel(pm).toString().lowercase()
                keywords.any { kw -> name.contains(kw) || pkg.contains(kw) }
            }
            .map { ri -> "${ri.loadLabel(pm)} (${ri.activityInfo.packageName})" }
            .distinct()
            .sorted()
            .take(10)
        if (apps.isEmpty()) {
            CompanionToolResult(success = true, result = "No apps found matching: ${keywords.joinToString(", ")}")
        } else {
            CompanionToolResult(success = true, result = "Found ${apps.size} app(s):\n${apps.joinToString("\n") { "- $it" }}")
        }
    }
}
