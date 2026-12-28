package com.inscode.zerotap.agent.tools

import com.inscode.zerotap.agent.api.ScreenState
import com.inscode.zerotap.agent.api.UiNode

/**
 * Formats [ScreenState] into an HTML-like text representation for LLM consumption.
 *
 * Each UI node is rendered as a self-closing or container tag with relevant attributes,
 * nested under an `<app>` element keyed by package name.
 *
 * The serialized screen dominates the size of every agent request — it is re-sent on each
 * step — so two things are deliberately left out:
 *
 * 1. **Pure structural containers.** A `Layout`/`ViewGroup` carrying no text, description
 *    or interaction flag exists only to position its children. Its children are emitted in
 *    its place, which removes both an opening and a closing tag per container.
 * 2. **Bounds that cannot be acted on.** A node that is not interactive itself but sits inside
 *    a clickable or editable one is reached by clicking that ancestor (`click_node` on it clicks
 *    the ancestor), so it does not need its own coordinates. Only a clickable or editable
 *    ancestor counts: inside a merely scrollable one, such as a chat list, a node's position
 *    still says something (which side a message bubble is on), so it keeps its bounds.
 */
object ScreenStateFormatter {

    fun format(screenState: ScreenState): String {
        val sb = StringBuilder()
        if (screenState.packageGroups.isNotEmpty()) {
            for ((pkg, nodes) in screenState.packageGroups) {
                sb.append("<app package=\"").append(escapeAttr(pkg)).append("\">\n")
                for (node in nodes) {
                    formatNode(node, sb, indent = 1, hasClickableAncestor = false)
                }
                sb.append("</app>\n")
            }
        } else {
            sb.append("<app package=\"").append(escapeAttr(screenState.packageName)).append("\">\n")
            for (node in screenState.nodes) {
                formatNode(node, sb, indent = 1, hasClickableAncestor = false)
            }
            sb.append("</app>\n")
        }
        return sb.toString().trimEnd('\n')
    }

    private fun formatNode(
        node: UiNode,
        sb: StringBuilder,
        indent: Int,
        hasClickableAncestor: Boolean
    ) {
        val interactive = node.isInteractive()
        if (node.isStructuralOnly()) {
            // Positioning-only wrapper: emit what it contains, not the wrapper itself.
            for (child in node.children) {
                formatNode(child, sb, indent, hasClickableAncestor)
            }
            return
        }

        val prefix = "  ".repeat(indent)
        val tagName = node.className?.substringAfterLast('.') ?: "View"
        sb.append(prefix).append('<').append(tagName)
        // Blank values carry nothing but cost characters on every node of every request.
        node.text?.takeIf { it.isNotBlank() }?.let { sb.append(" txt=\"").append(escapeAttr(it)).append('"') }
        node.contentDescription?.takeIf { it.isNotBlank() }?.let { sb.append(" dsc=\"").append(escapeAttr(it)).append('"') }
        node.nodeId?.let { sb.append(" nid=\"").append(escapeAttr(it)).append('"') }
        if (node.isClickable) sb.append(" clickable")
        if (node.isScrollable) sb.append(" scrollable")
        if (node.isEditable) sb.append(" editable")
        if (node.isChecked) sb.append(" checked")
        if (node.isFocused) sb.append(" focused")
        if (node.isSelected) sb.append(" selected")
        if (interactive && !node.isEnabled) sb.append(" disabled")
        if (interactive || !hasClickableAncestor) {
            node.bounds?.let { b ->
                sb.append(" b=\"").append(b.left).append(',').append(b.top)
                    .append(',').append(b.right).append(',').append(b.bottom).append('"')
            }
        }
        node.value?.takeIf { it.isNotBlank() }?.let { sb.append(" val=\"").append(escapeAttr(it)).append('"') }
        if (node.children.isEmpty()) {
            sb.append(" />\n")
        } else {
            sb.append(">\n")
            val childHasClickableAncestor = hasClickableAncestor || node.isClickable || node.isEditable
            for (child in node.children) {
                formatNode(child, sb, indent + 1, childHasClickableAncestor)
            }
            sb.append(prefix).append("</").append(tagName).append(">\n")
        }
    }

    private fun UiNode.isInteractive(): Boolean =
        isClickable || isScrollable || isEditable

    /**
     * True for a node that carries no information of its own and only groups children.
     * A childless one is dropped entirely: with nothing to describe and nothing to act on,
     * it is noise.
     */
    private fun UiNode.isStructuralOnly(): Boolean {
        if (isInteractive() || isChecked || isFocused || isSelected) return false
        if (!text.isNullOrBlank()) return false
        if (!contentDescription.isNullOrBlank()) return false
        if (!value.isNullOrBlank()) return false
        return true
    }

    private fun escapeAttr(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("\n", "&#10;")
            .replace("\r", "&#13;")
    }
}
