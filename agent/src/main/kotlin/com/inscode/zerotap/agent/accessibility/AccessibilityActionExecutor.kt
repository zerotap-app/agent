package com.inscode.zerotap.agent.accessibility

import com.inscode.zerotap.agent.api.PresenceIndicators
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.inscode.zerotap.agent.api.ActionResult
import com.inscode.zerotap.agent.api.AgentAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.LinkedList
import kotlin.math.hypot

/**
 * Executes device actions (taps, swipes, text input, navigation, app launches, screenshots)
 * via the Android [AccessibilityService] API.
 *
 * Translates [AgentAction] sealed class instances into concrete accessibility operations
 * such as gesture dispatching, node-based clicks, text input, and global navigation actions.
 *
 * @param service the [AccessibilityService] instance used to dispatch gestures and perform actions
 * @param screenReader the [AccessibilityScreenReader] used for node ID generation during node lookup
 */
class AccessibilityActionExecutor(
    private val service: AccessibilityService,
    private val screenReader: AccessibilityScreenReader
) {

    private val typer = TextTyper(service)
    private val drawnEditor = DrawnEditor(service)

    /**
     * Dispatches the given [AgentAction] to the appropriate executor method.
     *
     * @param action the action to execute
     * @return an [ActionResult] indicating success or failure
     */
    fun executeAction(action: AgentAction): ActionResult {
        return when (action) {
            is AgentAction.NavigateBack -> {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                ActionResult.Success()
            }
            is AgentAction.NavigateHome -> {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                ActionResult.Success()
            }
            is AgentAction.NavigateRecents -> {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                ActionResult.Success()
            }
            is AgentAction.ShowAllApps -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
                } else {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                }
                ActionResult.Success()
            }
            is AgentAction.TapOnScreen -> executeTap(action.x, action.y)
            is AgentAction.LongTapOnScreen -> executeLongTap(action)
            is AgentAction.SwipeOnScreen -> executeSwipe(action)
            is AgentAction.DragAndDrop -> executeDrag(action)
            is AgentAction.Zoom -> executeZoom(action)
            is AgentAction.ClickNode -> executeClickNode(action.nodeId)
            is AgentAction.LongClickNode -> executeLongClickNode(action.nodeId)
            is AgentAction.TypeText -> executeTypeText(action.text)
            is AgentAction.SubmitText -> executeSubmitText()
            is AgentAction.LaunchApp -> executeLaunchApp(action.packageName)
            is AgentAction.AwaitScreenChange -> executeAwaitScreenChange(action.timeoutMs)
            is AgentAction.MoveFloatingWidget -> {
                ActionResult.Success("Widget lives in main app")
            }
            is AgentAction.TakeScreenshot -> executeTakeScreenshot(action.quality, action.scale)
        }
    }

    // -- Gesture actions --

    /**
     * Executes a tap gesture at the given screen coordinates.
     */
    private fun executeTap(x: Int, y: Int): ActionResult {
        val clickPath = Path()
        clickPath.moveTo(x.toFloat(), y.toFloat())
        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(
            GestureDescription.StrokeDescription(clickPath, 0, TAP_DURATION)
        )
        return dispatchGestureAndWait(gestureBuilder.build(), "tap")
    }

    /**
     * Executes a long tap gesture at the given screen coordinates.
     */
    private fun executeLongTap(tap: AgentAction.LongTapOnScreen): ActionResult {
        val clickPath = Path()
        clickPath.moveTo(tap.x.toFloat(), tap.y.toFloat())
        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(
            GestureDescription.StrokeDescription(clickPath, 0, tap.durationMs.coerceIn(MIN_LONG_TAP_MS, MAX_LONG_TAP_MS))
        )
        return dispatchGestureAndWait(gestureBuilder.build(), "long tap")
    }

    /**
     * Executes a swipe gesture between two screen coordinates.
     */
    private fun executeSwipe(swipe: AgentAction.SwipeOnScreen): ActionResult {
        val path = Path().apply { moveTo(swipe.startX.toFloat(), swipe.startY.toFloat()); lineTo(swipe.endX.toFloat(), swipe.endY.toFloat()) }
        val duration = swipe.durationMs.coerceIn(MIN_SWIPE_MS, MAX_SWIPE_MS)
        if (swipe.holdMs <= 0) return dispatchGestureAndWait(gestureOf(GestureDescription.StrokeDescription(path, 0, duration)), "swipe")
        // Two strokes of one touch: the finger rests before it lifts, so the list stops where it is
        // instead of running on
        val move = GestureDescription.StrokeDescription(path, 0, duration, true)
        val moved = dispatchGestureAndWait(gestureOf(move), "swipe")
        if (moved !is ActionResult.Success) return moved
        val rest = Path().apply { moveTo(swipe.endX.toFloat(), swipe.endY.toFloat()) }
        return dispatchGestureAndWait(gestureOf(move.continueStroke(rest, 0, swipe.holdMs.coerceAtMost(MAX_HOLD_MS), false)), "swipe")
    }

    /**
     * Executes a drag and drop: one touch that holds still until the item is picked up, carries it,
     * and rests before it lifts, because lists and home screens make room only under a still finger.
     */
    private fun executeDrag(drag: AgentAction.DragAndDrop): ActionResult {
        val aim = DropAim.at(service, drag.endX.toFloat(), drag.endY.toFloat(), drag.startX, drag.startY)
        val start = pathOf(drag.startX.toFloat(), drag.startY.toFloat())
        val pickUp = GestureDescription.StrokeDescription(start, 0, TAP_DURATION, true)
        val touched = dispatchGestureAndWait(gestureOf(pickUp), "drag")
        if (touched !is ActionResult.Success) return touched
        // A still finger makes no events, so Android calls such a stroke done at once: the holding is ours to time
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + PICK_UP_MS)
        val edgeX = when (drag.turnPage) {
            "left" -> 1f
            "right" -> service.resources.displayMetrics.widthPixels - 2f
            else -> null
        }
        val nudge = nudgeOf(drag)
        val nudged = pickUp.continueStroke(pathOf(drag.startX.toFloat(), drag.startY.toFloat()).apply { lineTo(nudge.first, nudge.second) }, 0, NUDGE_MS, true)
        val lifted = dispatchGestureAndWait(gestureOf(nudged), "drag")
        if (lifted !is ActionResult.Success) return lifted
        SystemClock.sleep(SHRINK_MS)
        val target = aim?.follow(drag.endX.toFloat(), drag.endY.toFloat()) ?: (drag.endX.toFloat() to drag.endY.toFloat())
        val stops = listOfNotNull(edgeX?.let { it to target.second }, target)
        var stroke = nudged
        var from = nudge
        stops.forEachIndexed { index, stop ->
            val way = pathOf(from.first, from.second).apply { lineTo(stop.first, stop.second) }
            stroke = stroke.continueStroke(way, 0, drag.durationMs.coerceIn(MIN_DRAG_MS, MAX_SWIPE_MS), true)
            val carried = dispatchGestureAndWait(gestureOf(stroke), "drag")
            if (carried !is ActionResult.Success) return carried
            if (index < stops.lastIndex) SystemClock.sleep(TURN_PAGE_MS)
            from = stop
        }
        return dispatchGestureAndWait(gestureOf(stroke.continueStroke(pathOf(from.first, from.second), 0, DROP_REST_MS, false)), "drag")
    }

    /** The first small move towards the target: home screens shrink only once a held item moves. */
    private fun nudgeOf(drag: AgentAction.DragAndDrop): Pair<Float, Float> {
        val wayX = (drag.endX - drag.startX).toFloat()
        val wayY = (drag.endY - drag.startY).toFloat()
        val share = (NUDGE_DP * service.resources.displayMetrics.density / hypot(wayX, wayY).coerceAtLeast(1f)).coerceAtMost(1f)
        return drag.startX + wayX * share to drag.startY + wayY * share
    }

    /** Executes a pinch around a point; more than two fingers reach in one go takes several. */
    private fun executeZoom(zoom: AgentAction.Zoom): ActionResult {
        val screen = service.resources.displayMetrics
        val pinches = PinchPath.plan(zoom.x, zoom.y, zoom.factor, screen.widthPixels, screen.heightPixels)
            ?: return ActionResult.Error("There is no room for two fingers around (${zoom.x}, ${zoom.y})", "INVALID_POINT")
        var result: ActionResult = ActionResult.Success()
        repeat(pinches.times) {
            result = dispatchGestureAndWait(pinchOf(pinches), "zoom")
            if (result !is ActionResult.Success) return result
        }
        return result
    }

    private fun pinchOf(pinch: PinchPath): GestureDescription = GestureDescription.Builder().apply {
        listOf(-1, 1).forEach { side ->
            val finger = pathOf(pinch.x + side * pinch.from, pinch.y - side * pinch.from).apply { lineTo(pinch.x + side * pinch.to, pinch.y - side * pinch.to) }
            addStroke(GestureDescription.StrokeDescription(finger, 0, PINCH_MS))
        }
    }.build()

    private fun pathOf(x: Float, y: Float): Path = Path().apply { moveTo(x, y) }

    private fun gestureOf(stroke: GestureDescription.StrokeDescription): GestureDescription = GestureDescription.Builder().addStroke(stroke).build()

    /**
     * Dispatches a gesture and blocks until completion using [CompletableDeferred].
     */
    private fun dispatchGestureAndWait(gesture: GestureDescription, actionName: String): ActionResult {
        return try {
            runBlocking {
                val success = CompletableDeferred<Boolean>()
                val isSent = service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription) {
                            if (!success.isCompleted) {
                                success.complete(true)
                            }
                        }
                        override fun onCancelled(gestureDescription: GestureDescription) {
                            if (!success.isCompleted) {
                                success.complete(false)
                            }
                        }
                    },
                    null
                )
                // Without a connection to the system nobody ever answers
                val result = isSent && withTimeoutOrNull(GESTURE_TIMEOUT_MS) { success.await() } == true
                if (result) {
                    ActionResult.Success("$actionName executed successfully")
                } else {
                    ActionResult.Error("Failed to execute $actionName gesture", "GESTURE_FAILED")
                }
            }
        } catch (e: Exception) {
            ActionResult.Error("Error executing $actionName: ${e.message}", "GESTURE_FAILED")
        }
    }

    // -- Node actions --

    /**
     * Clicks a node identified by its hash ID. Tries direct click, then clickable parent,
     * then falls back to a gesture tap at the node center.
     */
    private fun executeClickNode(nodeId: String): ActionResult {
        val target = findNode(nodeId)
            ?: return ActionResult.Error("Node with ID $nodeId not found", "NODE_NOT_FOUND")
        if (target.isClickable) {
            val success = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return if (success) ActionResult.Success("Successfully clicked node")
            else ActionResult.Error("Failed to click node", "CLICK_FAILED")
        }
        var parent = target.parent
        while (parent != null) {
            if (parent.isClickable) {
                val success = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return if (success) ActionResult.Success("Successfully clicked parent node")
                else ActionResult.Error("Failed to click parent node", "CLICK_FAILED")
            }
            parent = parent.parent
        }
        val rect = Rect()
        target.getBoundsInScreen(rect)
        return executeGestureTap(rect.centerX(), rect.centerY(), 1)
    }

    /**
     * Long-clicks a node identified by its hash ID. Tries direct long click, then
     * long-clickable parent, then falls back to a long press gesture.
     */
    private fun executeLongClickNode(nodeId: String): ActionResult {
        val target = findNode(nodeId)
            ?: return ActionResult.Error("Node with ID $nodeId not found", "NODE_NOT_FOUND")
        if (target.isLongClickable) {
            val success = target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            return if (success) ActionResult.Success("Successfully long clicked node")
            else ActionResult.Error("Failed to long click node", "LONG_CLICK_FAILED")
        }
        var parent = target.parent
        while (parent != null) {
            if (parent.isLongClickable) {
                val success = parent.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
                return if (success) ActionResult.Success("Successfully long clicked parent node")
                else ActionResult.Error("Failed to long click parent node", "LONG_CLICK_FAILED")
            }
            parent = parent.parent
        }
        val rect = Rect()
        target.getBoundsInScreen(rect)
        return executeGestureTap(rect.centerX(), rect.centerY(), LONG_CLICK_DURATION)
    }

    private fun findNode(nodeId: String): AccessibilityNodeInfo? = screenReader.knownNode(nodeId) ?: findNodeByIdAcrossWindows(nodeId)

    /**
     * Searches for a node by its hash ID across all accessibility windows using BFS.
     */
    private fun findNodeByIdAcrossWindows(targetId: String): AccessibilityNodeInfo? {
        val queue: LinkedList<AccessibilityNodeInfo> = LinkedList()
        service.windows.forEach { window ->
            window.root?.let { queue.add(it) }
        }
        service.rootInActiveWindow?.let { root ->
            if (!queue.contains(root)) {
                queue.add(root)
            }
        }
        while (queue.isNotEmpty()) {
            val node = queue.poll() ?: continue
            val nodeHash = screenReader.generateNodeId(node)
            if (nodeHash == targetId) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /**
     * Dispatches a gesture tap at given coordinates with specified duration.
     * Used as fallback for node click/long-click when no clickable node is found.
     */
    private fun executeGestureTap(x: Int, y: Int, durationMs: Long): ActionResult {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGestureAndWait(gesture, "click at ($x, $y)")
    }

    // -- Text input --

    /**
     * Types text into the currently focused editable field.
     */
    private fun executeTypeText(text: String): ActionResult {
        val field = awaitFocusedEditableNode()
            ?: return if (drawnEditor.type(text)) ActionResult.Success("Text typed at the cursor")
            else ActionResult.Error("No focused editable field found", "NO_FOCUS")
        val typed = typer.type(field, text)
        field.recycle()
        return if (typed) ActionResult.Success("Text typed successfully") else ActionResult.Error("Failed to type text", "SET_TEXT_FAILED")
    }

    /** The field a click has just focused may take a moment to say so. */
    private fun awaitFocusedEditableNode(): AccessibilityNodeInfo? {
        repeat(FOCUS_TRIES) { attempt ->
            if (attempt > 0) SystemClock.sleep(FOCUS_PAUSE_MS)
            findFocusedEditableNode()?.let { return it }
        }
        return null
    }

    /**
     * Submits the current text field (e.g., presses Enter/IME action).
     */
    private fun executeSubmitText(): ActionResult {
        val focusedNode = findFocusedEditableNode()
            ?: return if (drawnEditor.pressEnter()) ActionResult.Success("Enter pressed at the cursor") else ActionResult.Error("No focused editable field found", "NO_FOCUS")
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            focusedNode.performAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id,
                Bundle()
            )
        } else {
            val bundle = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    "${focusedNode.text}\n"
                )
            }
            focusedNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
        }
        focusedNode.recycle()
        return if (result) ActionResult.Success("Text submitted successfully")
        else ActionResult.Error("Failed to submit text field", "SUBMIT_FAILED")
    }

    /**
     * Finds the focused editable node across all relevant windows, skipping
     * the agent's own package and the main app package.
     */
    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val ownPackageName = service.packageName
        service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable && it.packageName != ownPackageName && it.packageName !in MAIN_APP_PACKAGES }
            ?.let { return it }
        val windowsList = service.windows ?: return null
        for (windowInfo in windowsList) {
            val rootNode = windowInfo.root ?: continue
            if (rootNode.packageName == ownPackageName || rootNode.packageName in MAIN_APP_PACKAGES) {
                rootNode.recycle()
                continue
            }
            val foundNode = findFocusedEditableNodeRecursive(rootNode)
            if (foundNode != null) {
                return foundNode
            } else {
                rootNode.recycle()
            }
        }
        return null
    }

    /**
     * Recursive helper to find a focused and editable node within a node tree.
     */
    private fun findFocusedEditableNodeRecursive(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isFocused && node.isEditable) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            val foundInChild = findFocusedEditableNodeRecursive(child)
            if (foundInChild != null) {
                return foundInChild
            }
        }
        return null
    }

    // -- App launch --

    /**
     * Launches an app by package name, with fallback strategies for common apps
     * and launcher activity queries.
     */
    private fun executeLaunchApp(packageName: String): ActionResult {
        try {
            val pm = service.applicationContext.packageManager
            val intent = pm.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                service.applicationContext.startActivity(intent)
                return ActionResult.Success("Launched $packageName")
            }
            val launched = tryLaunchAppFallback(packageName)
            return if (launched) ActionResult.Success("Launched $packageName using fallback method")
            else ActionResult.Error("App not found: $packageName", "APP_NOT_FOUND")
        } catch (e: Exception) {
            return ActionResult.Error("Failed to launch: ${e.message}", "LAUNCH_FAILED")
        }
    }

    /**
     * Attempts to launch an app using alternative methods when getLaunchIntentForPackage
     * returns null (e.g., Chrome via URL intent, Settings via action).
     */
    private fun tryLaunchAppFallback(packageName: String): Boolean {
        try {
            when (packageName.lowercase()) {
                "com.android.chrome" -> {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    service.applicationContext.startActivity(intent)
                    return true
                }
                "com.android.settings" -> {
                    val intent = Intent(Settings.ACTION_SETTINGS)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    service.applicationContext.startActivity(intent)
                    return true
                }
                else -> {
                    val queryIntent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        setPackage(packageName)
                    }
                    val resolveInfo = service.applicationContext.packageManager
                        .queryIntentActivities(queryIntent, 0)
                        .firstOrNull()
                    if (resolveInfo != null) {
                        val intent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            setClassName(resolveInfo.activityInfo.packageName, resolveInfo.activityInfo.name)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        service.applicationContext.startActivity(intent)
                        return true
                    }
                    return false
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error in launch app fallback for package: %s", packageName)
            return false
        }
    }

    // -- Await screen change --

    /**
     * Waits for the screen content to change by comparing content maps at dynamic intervals.
     * Returns success when a meaningful change is detected, or an error on timeout.
     */
    private fun executeAwaitScreenChange(timeoutMs: Long): ActionResult {
        try {
            val timeoutSeconds = (timeoutMs / 1000).toInt().coerceIn(1, 600)
            val initialMap = getScreenContentMap()
                ?: return ActionResult.Error("Could not capture initial screen content map", "SCREEN_READ_FAILED")
            val startTime = System.currentTimeMillis()
            val timeoutMillis = timeoutSeconds * 1000L
            while (System.currentTimeMillis() - startTime < timeoutMillis) {
                Thread.sleep(CHANGE_CHECK_MS)
                val currentMap = getScreenContentMap() ?: continue
                val changes = getContentChanges(initialMap, currentMap)
                if (changes.isNotEmpty()) {
                    val detectionTime = (System.currentTimeMillis() - startTime) / 1000
                    return ActionResult.Success("Screen change detected after ${detectionTime}s")
                }
            }
            val nextTimeout = getNextTimeout(timeoutSeconds)
            return ActionResult.Error(
                "No screen change after ${timeoutSeconds}s. If still waiting for the same thing, try ${nextTimeout}s timeout.",
                "TIMEOUT"
            )
        } catch (e: Exception) {
            return ActionResult.Error("Error waiting for screen change: ${e.message}", "AWAIT_FAILED")
        }
    }

    /**
     * Builds a simplified content map of the current screen for change detection.
     * Extracts meaningful text, content descriptions, and clickable elements,
     * filtering out ephemeral content like timestamps and progress indicators.
     */
    private fun getScreenContentMap(): Map<String, String>? {
        try {
            val ownPackageName = service.packageName
            val windowsList = service.windows
            if (windowsList.isNullOrEmpty()) return null
            val contentMap = mutableMapOf<String, String>()
            var elementIndex = 0
            for (windowInfo in windowsList) {
                if (windowInfo.root == null && windowInfo.title != null && (windowInfo.isActive || windowInfo.isFocused)) {
                    for (searchWindow in windowsList) {
                        val searchRoot = searchWindow.root ?: continue
                        try {
                            val titleText = windowInfo.title?.toString() ?: continue
                            val foundNodes = searchRoot.findAccessibilityNodeInfosByText(titleText)
                            if (!foundNodes.isNullOrEmpty()) {
                                for (node in foundNodes) {
                                    var currentNode = node
                                    var depth = 0
                                    while (currentNode.parent != null && depth < 5) {
                                        currentNode = currentNode.parent
                                        depth++
                                    }
                                    elementIndex = collectMeaningfulContent(currentNode, contentMap, elementIndex)
                                }
                                foundNodes.forEach { it.recycle() }
                                break
                            }
                        } catch (e: Exception) {
                            Timber.e(e, "Error searching for dialog nodes")
                        }
                    }
                    if (contentMap.isEmpty()) {
                        val titleText = getMeaningfulText(windowInfo.title?.toString())
                        if (titleText != null) {
                            contentMap["dialog_text_$elementIndex"] = titleText
                            elementIndex++
                        }
                    }
                }
            }
            for (windowInfo in windowsList) {
                val rootNode = windowInfo.root ?: continue
                val rootPkg = rootNode.packageName?.toString()
                if (rootPkg == ownPackageName || rootPkg in MAIN_APP_PACKAGES) {
                    rootNode.recycle()
                    continue
                }
                if (rootPkg == "com.android.systemui") {
                    rootNode.recycle()
                    continue
                }
                if (isKeyboardPackage(rootPkg)) {
                    rootNode.recycle()
                    continue
                }
                elementIndex = collectMeaningfulContent(rootNode, contentMap, elementIndex)
                rootNode.recycle()
            }
            val activeRoot = service.rootInActiveWindow
            if (activeRoot != null) {
                val activePkg = activeRoot.packageName?.toString()
                val alreadyCovered = windowsList.any { it.root?.packageName == activePkg }
                if (!alreadyCovered && activePkg != ownPackageName && activePkg != "com.android.systemui") {
                    elementIndex = collectMeaningfulContent(activeRoot, contentMap, elementIndex)
                }
                activeRoot.recycle()
            }
            if (contentMap.isEmpty()) {
                for (windowInfo in windowsList) {
                    val rootNode = windowInfo.root ?: continue
                    val rootPkg = rootNode.packageName?.toString()
                    if (rootPkg == ownPackageName || rootPkg in MAIN_APP_PACKAGES) {
                        rootNode.recycle()
                        continue
                    }
                    if (isKeyboardPackage(rootPkg)) {
                        rootNode.recycle()
                        continue
                    }
                    elementIndex = collectMeaningfulContent(rootNode, contentMap, elementIndex)
                    rootNode.recycle()
                }
            }
            return if (contentMap.isEmpty()) null else contentMap
        } catch (e: Exception) {
            Timber.e(e, "Error generating screen content map")
            return null
        }
    }

    /**
     * Recursively collects meaningful text content, descriptions, and clickable elements
     * from an accessibility node tree.
     */
    private fun collectMeaningfulContent(
        node: AccessibilityNodeInfo,
        contentMap: MutableMap<String, String>,
        elementIndex: Int
    ): Int {
        var currentIndex = elementIndex
        if (!node.isVisibleToUser) {
            return currentIndex
        }
        // Someone typing or coming online is not the change a wait is for; skip it and what it holds
        if (PresenceIndicators.matches(node.text?.toString()) || PresenceIndicators.matches(node.contentDescription?.toString())) {
            return currentIndex
        }
        val meaningfulText = getMeaningfulText(node.text?.toString())
        val meaningfulDesc = getMeaningfulText(node.contentDescription?.toString())
        if (meaningfulText != null) {
            contentMap["text_$currentIndex"] = meaningfulText
            currentIndex++
        }
        if (meaningfulDesc != null && meaningfulDesc != meaningfulText) {
            contentMap["desc_$currentIndex"] = meaningfulDesc
            currentIndex++
        }
        if (node.isClickable && node.className != null) {
            val clickableKey = "clickable_$currentIndex"
            val textForClickable = meaningfulText ?: meaningfulDesc
            val className = node.className?.toString()?.substringAfterLast('.') ?: ""
            val clickableValue = "$className${if (textForClickable != null) ":$textForClickable" else ""}"
            contentMap[clickableKey] = clickableValue
            currentIndex++
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                currentIndex = collectMeaningfulContent(child, contentMap, currentIndex)
                child.recycle()
            }
        }
        return currentIndex
    }

    /**
     * Extracts meaningful text from content, filtering out ephemeral/temporary content.
     */
    private fun getMeaningfulText(content: String?): String? {
        if (content.isNullOrBlank()) return null
        val trimmed = content.trim()
        if (isEphemeralContent(trimmed)) return null
        if (trimmed.length < 2) return null
        return trimmed
    }

    /**
     * Compares two content maps and returns a list of change descriptions.
     */
    private fun getContentChanges(
        oldMap: Map<String, String>,
        newMap: Map<String, String>
    ): List<String> {
        val changes = mutableListOf<String>()
        oldMap.keys.subtract(newMap.keys).forEach { key ->
            changes.add("REMOVED: $key = '${oldMap[key]}'")
        }
        newMap.keys.subtract(oldMap.keys).forEach { key ->
            changes.add("ADDED: $key = '${newMap[key]}'")
        }
        oldMap.keys.intersect(newMap.keys).forEach { key ->
            val oldValue = oldMap[key]
            val newValue = newMap[key]
            if (oldValue != newValue) {
                changes.add("CHANGED: $key = '$oldValue' -> '$newValue'")
            }
        }
        return changes
    }

    /**
     * Checks if content is ephemeral (loading indicators, timestamps, progress)
     * and should be ignored for change detection.
     */
    private fun isEphemeralContent(content: String): Boolean {
        val trimmed = content.trim().lowercase()
        return when {
            trimmed == "..." -> true
            trimmed == "\u2022\u2022\u2022\u2022" -> true
            trimmed == "\u2026" -> true
            trimmed.matches(Regex("^[.\u2022\u2026]{1,5}$")) -> true
            trimmed.matches(Regex("^\\d{1,2}:\\d{2}\\s*(am|pm)?$")) -> true
            trimmed.matches(Regex("^\\d{1,2}:\\d{2}:\\d{2}$")) -> true
            trimmed.matches(Regex("^\\d+%$")) -> true
            trimmed.matches(Regex("^\\d+/\\d+$")) -> true
            trimmed.length == 1 && trimmed.matches(Regex("[^a-zA-Z0-9]")) -> true
            trimmed.isEmpty() -> true
            else -> false
        }
    }

    /**
     * Suggests the next timeout based on a progressive strategy.
     */
    private fun getNextTimeout(current: Int): Int = when {
        current < 5 -> 6
        current < 9 -> 10
        else -> 30
    }

    /**
     * Checks whether a package name belongs to a known keyboard/input method.
     */
    private fun isKeyboardPackage(packageName: String?): Boolean {
        return packageName?.contains("inputmethod") == true ||
            packageName == "com.google.android.inputmethod.latin" ||
            packageName == "com.samsung.android.honeyboard" ||
            packageName == "com.touchtype.swiftkey"
    }

    // -- Screenshot --

    /**
     * Captures a screenshot, scales it, and returns it as a base64-encoded JPEG.
     * Requires API 30+.
     */
    private fun executeTakeScreenshot(quality: Int, scale: Int): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ActionResult.Error("Screenshot requires API 30+", "API_LEVEL")
        }
        return try {
            val bitmap = runBlocking { captureScreenshotSync() }
                ?: return ActionResult.Error("Failed to capture screenshot", "CAPTURE_FAILED")
            val scaledBitmap = scaleBitmap(bitmap, scale)
            val base64 = bitmapToBase64Jpeg(scaledBitmap, quality)
            if (scaledBitmap !== bitmap) scaledBitmap.recycle()
            bitmap.recycle()
            ActionResult.Success(message = "Screenshot captured", data = base64)
        } catch (e: Exception) {
            Timber.e(e, "Screenshot failed")
            ActionResult.Error("Screenshot failed: ${e.message}", "SCREENSHOT_ERROR")
        }
    }

    /**
     * Captures a screenshot synchronously using the accessibility service API.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureScreenshotSync(): android.graphics.Bitmap? {
        val deferred = CompletableDeferred<android.graphics.Bitmap?>()
        service.takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            service.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val hBuffer = result.hardwareBuffer
                    if (hBuffer == null) {
                        deferred.complete(null)
                        return
                    }
                    val hwBitmap = android.graphics.Bitmap.wrapHardwareBuffer(
                        hBuffer,
                        result.colorSpace ?: android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
                    )
                    val swBitmap = hwBitmap?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    hBuffer.close()
                    hwBitmap?.recycle()
                    deferred.complete(swBitmap)
                }
                override fun onFailure(errorCode: Int) {
                    deferred.complete(null)
                }
            }
        )
        return deferred.await()
    }

    private fun scaleBitmap(bitmap: android.graphics.Bitmap, scalePercent: Int): android.graphics.Bitmap {
        if (scalePercent >= 100) return bitmap
        val newWidth = (bitmap.width * scalePercent / 100f).toInt().coerceAtLeast(1)
        val newHeight = (bitmap.height * scalePercent / 100f).toInt().coerceAtLeast(1)
        return android.graphics.Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    private fun bitmapToBase64Jpeg(bitmap: android.graphics.Bitmap, quality: Int): String {
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), stream)
        return android.util.Base64.encodeToString(stream.toByteArray(), android.util.Base64.NO_WRAP)
    }

    companion object {
        private const val FOCUS_TRIES = 5
        private const val FOCUS_PAUSE_MS = 120L
        /** As long as a finger's tap. Held for longer, two of them are no double tap. */
        private const val TAP_DURATION = 80L
        /** Well above the longest single stroke. */
        private const val GESTURE_TIMEOUT_MS = 15_000L
        private const val MIN_LONG_TAP_MS = 500L
        private const val MAX_LONG_TAP_MS = 10_000L
        private const val MIN_SWIPE_MS = 50L
        private const val MAX_SWIPE_MS = 3_000L
        private const val MAX_HOLD_MS = 500L
        /** On top of the phone's own long press time, which users can lengthen in the settings. */
        private const val PICK_UP_MS = 250L
        private const val MIN_DRAG_MS = 300L
        private const val NUDGE_DP = 24f
        private const val NUDGE_MS = 100L
        /** Home screens take about this long to shrink under a held item. */
        private const val SHRINK_MS = 400L
        /** Longer over a folder opens it, and the item lands beside it. */
        private const val DROP_REST_MS = 300L
        /** Home screens turn the page when an icon stays at the edge for about half a second. */
        private const val TURN_PAGE_MS = 900L
        private const val PINCH_MS = 500L
        private const val CHANGE_CHECK_MS = 400L
        private const val LONG_CLICK_DURATION = 1000L
        private const val MAIN_APP_PACKAGE = "com.inscode.zerotap"
        /** Debug builds also leave out the windows of the app's test builds. */
        private val MAIN_APP_PACKAGES = if (com.inscode.zerotap.agent.BuildConfig.DEBUG) setOf(MAIN_APP_PACKAGE, "$MAIN_APP_PACKAGE.poc", "$MAIN_APP_PACKAGE.next") else setOf(MAIN_APP_PACKAGE)
    }
}
