package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.hypot

/**
 * Keeps a drop on target when the screen shrinks under a held item, as home screens do.
 *
 * Remembers the element nearest to the target before the item is picked up. Once it is held, the place and
 * the size of that element tell where the target went. While its size stays the same, nothing is changed.
 */
internal class DropAim private constructor(private val service: AccessibilityService, private val mark: AccessibilityNodeInfo, private val before: Rect) {

    fun follow(x: Float, y: Float): Pair<Float, Float> {
        val now = currentBounds() ?: return x to y
        val scale = now.width().toFloat() / before.width()
        if (now.isEmpty || scale !in MIN_SCALE..MAX_SCALE) return x to y
        return now.exactCenterX() + (x - before.exactCenterX()) * scale to now.exactCenterY() + (y - before.exactCenterY()) * scale
    }

    /** A home screen hides its icons from accessibility while one is held; the flag shows them all the same. */
    private fun currentBounds(): Rect? {
        val usual = service.serviceInfo?.flags ?: return null
        setFlags(usual or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS)
        return try {
            if (mark.refresh()) boundsOf(mark) else null
        } finally {
            setFlags(usual)
        }
    }

    private fun setFlags(value: Int) {
        service.serviceInfo = service.serviceInfo?.apply { flags = value }
    }

    companion object {
        private const val MIN_SCALE = 0.4f
        private const val MAX_SCALE = 0.97f
        private const val TOP_EDGE = 0.09f

        /** Returns null when there is nothing to go by, or for the top edge, where home screens put "Remove". */
        fun at(service: AccessibilityService, x: Float, y: Float, startX: Int, startY: Int): DropAim? {
            if (y < service.resources.displayMetrics.heightPixels * TOP_EDGE) return null
            val items = service.rootInActiveWindow?.let(::leavesOf).orEmpty().map { it to boundsOf(it) }.filterNot { (_, bounds) -> bounds.isEmpty }
            val (mark, before) = items.filterNot { (_, bounds) -> bounds.contains(startX, startY) }
                .minByOrNull { (_, bounds) -> hypot(bounds.exactCenterX() - x, bounds.exactCenterY() - y) } ?: return null
            return DropAim(service, mark, before)
        }

        private fun leavesOf(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
            val children = (0 until node.childCount).mapNotNull { node.getChild(it) }.filter { it.isVisibleToUser }
            return if (children.isEmpty()) listOf(node) else children.flatMap(::leavesOf)
        }

        private fun boundsOf(node: AccessibilityNodeInfo): Rect = Rect().also(node::getBoundsInScreen)
    }
}
