package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.inscode.zerotap.agent.api.ScreenState
import com.inscode.zerotap.agent.api.UiBounds
import com.inscode.zerotap.agent.api.UiNode
import timber.log.Timber
import java.security.MessageDigest

/**
 * Reads and parses the Android accessibility tree into structured [ScreenState] objects.
 *
 * Handles multi-window screen reading, system dialog detection, node hierarchy traversal,
 * and package filtering. Produces [UiNode] trees grouped by package name for consumption
 * by the agent orchestration layer.
 *
 * @param service the [AccessibilityService] instance used to access the accessibility tree
 * @param preferences source of the traversal depth chosen in the agent's settings
 */
class AccessibilityScreenReader(
    private val service: AccessibilityService,
    private val preferences: ScreenReaderPreferences
) {

    /**
     * Reads the current screen state from all relevant accessibility windows.
     *
     * Filters out the agent's own package, the main app package, system UI, and keyboard
     * packages. Groups nodes by package name and detects system dialogs (e.g., permission
     * controllers). Falls back to [AccessibilityService.getRootInActiveWindow] when the
     * windows API returns no results. Safe to call from several threads: a read keeps its
     * counters to itself.
     *
     * @return a [ScreenState] representing the current screen content
     */
    fun readScreenState(maxDepthOverride: Int? = null): ScreenState {
        val startedAt = SystemClock.elapsedRealtime()
        forgetCachedNodes()
        val walk = TreeWalk(maxDepthOverride ?: preferences.maxDepth)
        val state = readAllWindows(walk)
        lastNodes = walk.nodesById
        Timber.d("Screen read in %d ms: %s, %s", SystemClock.elapsedRealtime() - startedAt, state.packageName, walk)
        return state
    }

    /**
     * Drops the nodes Android keeps for the service, so the read asks the app itself. The cache only
     * follows the events an app sends, and an app that adds a bar without one leaves it out of date.
     * Reads that follow each other closely, to see whether a screen has calmed down, may share it:
     * asking the app for every node again takes a few hundred milliseconds.
     */
    private fun forgetCachedNodes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val now = SystemClock.elapsedRealtime()
        if (now - forgottenAt < CACHE_TRUSTED_MS) return
        forgottenAt = now
        service.clearCache()
    }

    private val drawnEditor = DrawnEditor(service)

    @Volatile private var forgottenAt = 0L

    /** The nodes of the last read under the IDs they were given. */
    @Volatile private var lastNodes: Map<String, AccessibilityNodeInfo> = emptyMap()

    /**
     * The node that the last read named [nodeId], when it is still on screen and says the same.
     * Finding it by going through the whole screen again took up to a second on a web page, and never
     * found one in a dialog still sliding in: the ID changes with the place. One without anything to
     * read must also be where it was, or it could belong to another row by now.
     */
    fun knownNode(nodeId: String): AccessibilityNodeInfo? {
        val node = lastNodes[nodeId] ?: return null
        val label = labelOf(node)
        if (!node.refresh() || !node.isVisibleToUser) return null
        return node.takeIf { generateNodeId(it) == nodeId || (label.isNotEmpty() && labelOf(it) == label) }
    }

    private fun labelOf(node: AccessibilityNodeInfo): String = "${node.text ?: ""}${node.contentDescription ?: ""}"

    private fun readAllWindows(walk: TreeWalk): ScreenState {
        try {
            val windows = service.windows.orEmpty().map { ScreenWindow(it, rootOf(it)) }
            if (windows.isEmpty()) return readActiveWindow(walk)
            val roots = rootsOf(windows)
            val packageGroups = linkedMapOf<String, MutableList<UiNode>>()
            readSystemDialogs(windows, walk, packageGroups)
            val hasSystemDialogs = packageGroups.isNotEmpty()
            var relevantRoots = roots.filter { isAppContent(it) && it.packageName != SYSTEM_UI }
            val usingSystemUi = relevantRoots.isEmpty() && !hasSystemDialogs
            if (usingSystemUi) relevantRoots = roots.filter { isAppContent(it) }
            relevantRoots.forEach { root ->
                walk.readWindow(root).forEach { (pkg, nodes) ->
                    if (usingSystemUi || pkg != SYSTEM_UI) packageGroups.getOrPut(pkg) { mutableListOf() }.addAll(nodes)
                }
            }
            if (packageGroups.isEmpty()) return ScreenState(packageName = "unknown")
            val primaryPkg = packageGroups.keys.firstOrNull { it != SYSTEM_DIALOG && it != SYSTEM_UI } ?: packageGroups.keys.first()
            if (isTypingWithoutField(windows, packageGroups)) drawnEditor.asNode()?.let { packageGroups.getValue(primaryPkg).add(it) }
            return ScreenState(
                packageName = primaryPkg,
                nodes = packageGroups[primaryPkg].orEmpty(),
                timestamp = System.currentTimeMillis(),
                packageGroups = packageGroups
            )
        } catch (e: Exception) {
            Timber.e(e, "Error reading screen state")
            return ScreenState(packageName = "error")
        }
    }

    /** Whether the keyboard is open although no field on the screen has the focus. */
    private fun isTypingWithoutField(windows: List<ScreenWindow>, groups: Map<String, List<UiNode>>): Boolean =
        windows.any { it.info.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } && groups.values.none { nodes -> nodes.any { it.isEditable && it.isFocused } }

    /** Root of [window]. An app that was too busy to answer is given a second chance. */
    private fun rootOf(window: AccessibilityWindowInfo): AccessibilityNodeInfo? {
        window.root?.let { return it }
        if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
        SystemClock.sleep(BUSY_APP_WAIT_MS)
        return window.root
    }

    /** The way to read when Android lists no windows. */
    private fun readActiveWindow(walk: TreeWalk): ScreenState {
        val root = service.rootInActiveWindow ?: return ScreenState(packageName = "unknown")
        val pkg = root.packageName?.toString() ?: "unknown"
        val nodes = walk.readWindow(root).values.flatten()
        return ScreenState(
            packageName = pkg,
            nodes = nodes,
            timestamp = System.currentTimeMillis(),
            packageGroups = if (nodes.isEmpty()) emptyMap() else mapOf(pkg to nodes)
        )
    }

    /** Roots of all windows; a window without one is stood in for by the node it is anchored to. */
    private fun rootsOf(windows: List<ScreenWindow>): List<AccessibilityNodeInfo> {
        val roots = windows.mapNotNull { it.root }.toMutableList()
        windows.filter { it.root == null && it.info.title != null }.forEach { window ->
            try {
                window.info.anchor?.let { roots.add(it) }
            } catch (e: Exception) {
                Timber.e(e, "Error processing window without root")
            }
        }
        val active = service.rootInActiveWindow
        if (active != null && roots.none { it.packageName == active.packageName }) roots.add(active)
        return roots
    }

    /** False for the agent, zerotap itself and the keyboard: none of them is what a task works on. */
    private fun isAppContent(root: AccessibilityNodeInfo): Boolean {
        val pkg = root.packageName?.toString()
        return pkg != service.packageName && pkg !in MAIN_APP_PACKAGES && !isKeyboardPackage(pkg)
    }

    /**
     * Generates a stable hash ID for an accessibility node based on its properties and bounds.
     *
     * @param node the accessibility node to generate an ID for
     * @return a 16-character hex string uniquely identifying the node
     */
    fun generateNodeId(node: AccessibilityNodeInfo): String {
        val properties = StringBuilder().apply {
            append(node.text ?: "")
            append(node.contentDescription ?: "")
            append(node.className ?: "")
            append(node.viewIdResourceName ?: "")
            append(node.windowId)
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            append(bounds.toString())
        }.toString()
        return MessageDigest.getInstance("SHA-256")
            .digest(properties.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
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

    /**
     * Reads system dialogs whose window gives no root (e.g. permission controllers): their content is
     * looked up by the dialog's title in the other windows, and a dialog found nowhere is at least named.
     */
    private fun readSystemDialogs(windows: List<ScreenWindow>, walk: TreeWalk, packageGroups: MutableMap<String, MutableList<UiNode>>) {
        windows.filter { it.root == null && it.info.title != null && (it.info.isActive || it.info.isFocused) }.forEach { dialog ->
            val title = dialog.info.title.toString()
            val nodes = windows.firstNotNullOfOrNull { window -> window.root?.let { findDialogContent(it, title, walk) } }
                ?: listOf(UiNode(text = title, contentDescription = "System dialog. ", className = "Dialog", bounds = UiBounds(0, 0, 0, 0)))
            packageGroups.getOrPut(SYSTEM_DIALOG) { mutableListOf() }.addAll(nodes)
        }
    }

    private fun findDialogContent(root: AccessibilityNodeInfo, title: String, walk: TreeWalk): List<UiNode>? {
        try {
            root.findAccessibilityNodeInfosByText(title).orEmpty().forEach { match ->
                var top = match
                repeat(DIALOG_PARENTS) { top = top.parent ?: return@repeat }
                val nodes = walk.readWindow(top).values.flatten()
                if (nodes.isNotEmpty()) return nodes
            }
        } catch (e: Exception) {
            Timber.e(e, "Error searching for dialog nodes")
        }
        return null
    }

    /** A window with its root asked for once: every ask is a call to another process. */
    private class ScreenWindow(val info: AccessibilityWindowInfo, val root: AccessibilityNodeInfo?)

    /**
     * One read of the screen, with the counters that keep it within limits. Never shared between
     * reads: two reads counting together used up one limit and both lost the end of the screen.
     */
    private inner class TreeWalk(private val maxDepth: Int) {
        private var visibleNodes = 0
        private var allNodes = 0
        private var depthLimitHits = 0
        private var nodeLimitHits = 0
        private var lostChildren = 0
        private var skippedParts = 0

        /** Every node that is part of the result. */
        val nodesById = HashMap<String, AccessibilityNodeInfo>()

        /** Nodes under [root] grouped by the app they belong to; the node limit is per window. */
        fun readWindow(root: AccessibilityNodeInfo): Map<String, List<UiNode>> {
            visibleNodes = 0
            allNodes = 0
            val groups = linkedMapOf<String, MutableList<UiNode>>()
            try {
                collect(root, Place()) { node, source -> groups.getOrPut(source.packageName?.toString() ?: "unknown") { mutableListOf() }.add(node) }
            } catch (e: Exception) {
                Timber.e(e, "Failed to read a window of %s", root.packageName)
            }
            return groups
        }

        /** Adds [node] with everything under it, or what is under it when the node itself says nothing. */
        private fun collect(node: AccessibilityNodeInfo, place: Place, add: (UiNode, AccessibilityNodeInfo) -> Unit) {
            if (isLimitReached(place.depth)) return
            allNodes++
            val isVisible = node.isVisibleToUser
            if (isVisible) visibleNodes++
            val inside = place.inside(node, isVisible)
            if (inside.isOutOfView) {
                skippedParts++
                return
            }
            val children = childrenOf(node)
            val isKept = (isVisible && isMeaningful(node, children)) || (children.isNotEmpty() && isContainer(node))
            val uiNode = if (isKept) createUiNodeInfo(node) else null
            if (uiNode == null) {
                children.forEach { collect(it, inside, add) }
                return
            }
            uiNode.nodeId?.let { nodesById.putIfAbsent(it, node) }
            val uiChildren = mutableListOf<UiNode>()
            children.forEach { child -> collect(child, inside) { childNode, _ -> uiChildren.add(childNode) } }
            add(uiNode.copy(children = uiChildren), node)
        }

        /** Children of [node]. One that does not come is asked for again after a refresh of its parent. */
        private fun childrenOf(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
            val children = List(node.childCount) { node.getChild(it) }
            if (null !in children) return children.filterNotNull()
            val fresh = if (node.refresh()) List(node.childCount) { node.getChild(it) } else children
            lostChildren += fresh.count { it == null }
            return fresh.filterNotNull()
        }

        private fun isLimitReached(depth: Int): Boolean {
            if (visibleNodes >= MAX_VISIBLE_NODES || allNodes >= MAX_NODES) nodeLimitHits++
            else if (depth >= maxDepth) depthLimitHits++
            else return false
            return true
        }

        override fun toString(): String = "nodes $visibleNodes/$allNodes, over depth $maxDepth: $depthLimitHits, over the node limit: $nodeLimitHits, lost children: $lostChildren, hidden parts skipped: $skippedParts"
    }

    /** Where in the tree a node is: how deep, whether on a web page, and under how many hidden elements in a row. */
    private data class Place(val depth: Int = 0, val isInWeb: Boolean = false, val hiddenLevels: Int = 0) {

        fun inside(node: AccessibilityNodeInfo, isVisible: Boolean) = Place(
            depth = depth + 1,
            isInWeb = isInWeb || node.className?.contains("WebView") == true,
            hiddenLevels = if (isVisible) 0 else hiddenLevels + 1
        )

        /**
         * Whether to go no deeper under a hidden element. Asking an app for what is out of view took
         * more than half of the time of a read, and on long web pages nearly all of it. What hangs on a
         * hidden element is not always hidden as well: a view inside of a Compose screen and a dialog
         * on a web page are not. All that was seen in real apps and pages was one level down.
         */
        val isOutOfView: Boolean get() = hiddenLevels > if (isInWeb) MAX_HIDDEN_WEB_LEVELS else MAX_HIDDEN_LEVELS
    }

    private fun isContainer(node: AccessibilityNodeInfo): Boolean =
        node.className?.contains("Layout") == true || node.className?.contains("ViewGroup") == true

    /**
     * Determines whether a visible node contains meaningful content worth including in the output:
     * text, a description, something to act on, or a container that groups such nodes. A container
     * can have a text of its own: Telegram draws a whole message in a ViewGroup.
     */
    private fun isMeaningful(node: AccessibilityNodeInfo, children: List<AccessibilityNodeInfo>): Boolean {
        if (node.className?.contains("TextView") == true) return true
        if (node.isClickable || node.isEditable) return true
        // The switch or the circle of a row that is tapped as a whole: only it says what is on or chosen
        if (node.isCheckable) return true
        if (isContainer(node)) return !node.text.isNullOrBlank() || isDescriptionUseful(node.contentDescription) || groupsMeaningfulNodes(children)
        return node.text != null || !node.contentDescription.isNullOrBlank()
    }

    /** True when at least two of the children would be meaningful to keep together. */
    private fun groupsMeaningfulNodes(children: List<AccessibilityNodeInfo>): Boolean =
        children.asSequence().filter { child ->
            child.isVisibleToUser && (
                !child.text.isNullOrBlank() || !child.contentDescription.isNullOrBlank() || child.isClickable || child.isEditable ||
                    child.className?.contains("TextView") == true || child.className?.contains("ImageView") == true
                )
        }.take(2).count() == 2

    private fun isDescriptionUseful(description: CharSequence?): Boolean =
        !description.isNullOrBlank() && description.length > 2 && !description.matches(DECORATION)

    /**
     * Extracts structured information from a single accessibility node into a [UiNode].
     * Handles layout containers differently (minimal info) vs interactive/content nodes (full info).
     *
     * @return a [UiNode] or null if the node has no meaningful content
     */
    private fun createUiNodeInfo(node: AccessibilityNodeInfo): UiNode? {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty && node.className == null && node.text == null && node.contentDescription == null) {
            return null
        }
        val isLayoutContainer = node.className?.contains("Layout") == true || node.className?.contains("ViewGroup") == true
        val resourceId = node.viewIdResourceName?.let { fullId ->
            fullId.substringAfterLast("/")
        }
        val shortClassName = node.className?.toString()?.substringAfterLast('.')
        val nodeId = generateNodeId(node)
        if (isLayoutContainer && !node.isClickable && !node.isEditable) {
            val contentDesc = node.contentDescription?.toString()
            return UiNode(
                id = resourceId,
                className = shortClassName,
                text = node.text?.toString()?.takeIf { it.isNotBlank() },
                contentDescription = if (isDescriptionUseful(contentDesc)) contentDesc else "",
                bounds = UiBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
                nodeId = nodeId,
                children = emptyList()
            )
        }
        val isFocused = node.isFocusable && node.isFocused
        val isSelected = node.isSelected
        val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                node.stateDescription?.toString()?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
        return UiNode(
            id = resourceId,
            className = shortClassName,
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString() ?: "",
            bounds = UiBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
            isClickable = node.isClickable,
            isScrollable = node.isScrollable,
            isEditable = node.isEditable,
            isChecked = node.isChecked,
            isEnabled = node.isEnabled,
            isFocused = isFocused,
            isSelected = isSelected,
            stateDescription = stateDesc,
            nodeId = nodeId,
            value = when {
                node.isEditable -> node.text?.toString()
                !node.isCheckable -> stateDesc
                // On is the flag "checked"; without a word for off, a switch in a row was left out as empty
                else -> OFF.takeUnless { node.isChecked }
            },
            children = emptyList()
        )
    }

    companion object {
        private const val MAX_VISIBLE_NODES = 1000
        private const val MAX_NODES = 4000
        private const val OFF = "off"
        private const val DIALOG_PARENTS = 5
        private const val MAX_HIDDEN_LEVELS = 2
        private const val MAX_HIDDEN_WEB_LEVELS = 3
        private const val BUSY_APP_WAIT_MS = 80L
        private const val CACHE_TRUSTED_MS = 1_000L
        private const val SYSTEM_UI = "com.android.systemui"
        private const val SYSTEM_DIALOG = "system.dialog"
        /** Dots and spaces used as a separator say nothing. */
        private val DECORATION = Regex("^[\\s.•…]+$")
        private const val MAIN_APP_PACKAGE = "com.inscode.zerotap"
        /** Debug builds also leave out the windows of the app's test builds. */
        private val MAIN_APP_PACKAGES = if (com.inscode.zerotap.agent.BuildConfig.DEBUG) setOf(MAIN_APP_PACKAGE, "$MAIN_APP_PACKAGE.poc", "$MAIN_APP_PACKAGE.next") else setOf(MAIN_APP_PACKAGE)
    }
}
