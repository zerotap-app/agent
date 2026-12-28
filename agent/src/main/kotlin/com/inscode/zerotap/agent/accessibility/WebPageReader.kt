package com.inscode.zerotap.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import timber.log.Timber

/**
 * The text of a whole web page, also of what is not scrolled into view: a browser describes all of
 * the page it has loaded. Scrolling through a news page and reading it screen by screen took 20
 * seconds, this takes one or two.
 */
class WebPageReader(private val service: AccessibilityService, private val nameOf: (AccessibilityNodeInfo) -> String) {

    /** The page on screen, one line for each paragraph, heading, table row or card. Null when there is none. */
    fun read(): String? {
        val startedAt = SystemClock.elapsedRealtime()
        val page = service.windows.orEmpty().mapNotNull { it.root }.mapNotNull { findPage(it) }.maxByOrNull(::areaOf) ?: return null
        val walk = Walk(deadline = startedAt + TIME_LIMIT_MS, nameOf)
        val lines = walk.read(page, 0).lines.map { it.replace(NOTE, "").replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }
        Timber.d("Web page read in %d ms: %d lines from %d nodes", SystemClock.elapsedRealtime() - startedAt, lines.size, walk.nodes)
        return withFoldedOnly(lines).joinToString("\n").take(MAX_CHARS)
    }

    /** A heading that can be clicked hides its text only when none follows it. */
    private fun withFoldedOnly(lines: List<String>): List<String> = lines.mapIndexed { i, line ->
        val hasText = i + 1 < lines.size && !lines[i + 1].startsWith(HEADING)
        if (hasText) line.replace(MAYBE_FOLDED, "") else line.replace(MAYBE_FOLDED, " [folded nid=$1]")
    }

    /** The first page under [node]. A view that holds one may count as hidden itself, but not several in a row. */
    private fun findPage(node: AccessibilityNodeInfo, depth: Int = 0, hiddenLevels: Int = 0): AccessibilityNodeInfo? {
        val hidden = if (node.isVisibleToUser) 0 else hiddenLevels + 1
        if (depth > MAX_PAGE_DEPTH || hidden > MAX_HIDDEN_LEVELS) return null
        if (hidden == 0 && node.className?.endsWith("WebView") == true) return node
        return (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let { findPage(it, depth + 1, hidden) } }
    }

    private fun areaOf(node: AccessibilityNodeInfo): Int = Rect().also(node::getBoundsInScreen).let { it.width() * it.height() }

    /** What a part of the page says. [isPiece]: a single text, which belongs on one line with the ones beside it. */
    private class Part(val lines: List<String>, val isPiece: Boolean)

    private class Walk(private val deadline: Long, private val nameOf: (AccessibilityNodeInfo) -> String) {
        var nodes = 0
            private set

        fun read(node: AccessibilityNodeInfo, depth: Int): Part {
            if (++nodes > MAX_NODES || depth > MAX_DEPTH || SystemClock.elapsedRealtime() > deadline) return NOTHING
            val own = textOf(node)
            val inner = joined((0 until node.childCount).mapNotNull(node::getChild).map { read(it, depth + 1) }.filter { it.lines.isNotEmpty() })
            val all = if (own == null || repeats(own, inner)) inner else if (inner.lines.isEmpty()) Part(listOf(own), isPiece = true) else Part(listOf(own) + inner.lines, isPiece = false)
            if (!isHeading(node) || all.lines.isEmpty()) return all
            val mark = if (opensOnClick(node)) " [folds nid=${nameOf(node)}]" else ""
            return Part(listOf(HEADING + all.lines.first().trim() + mark) + all.lines.drop(1), isPiece = false)
        }

        /**
         * Whether a click on this heading shows or hides the text under it, as on Wikipedia on a
         * phone, where an article is a list of headings at first. A browser does not say so of the
         * element; one that leads to another page has an address.
         */
        private fun opensOnClick(heading: AccessibilityNodeInfo): Boolean {
            val target = generateSequence(heading) { it.parent }.take(CLICK_LEVELS).firstOrNull { it.isClickable } ?: return false
            return target.extras?.containsKey(LINK_ADDRESS) != true
        }

        /** Android 8 does not say which texts are headings. */
        private fun isHeading(node: AccessibilityNodeInfo): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && node.isHeading

        /** A link is described by all of the texts inside it, which then follow once more. */
        private fun repeats(own: String, inner: Part): Boolean {
            if (inner.lines.isEmpty()) return false
            val pieces = inner.lines.flatMap { it.split(SEPARATOR) }.map(::lettersOf)
            val whole = lettersOf(own)
            return pieces.any { whole in it } || pieces.count { it in whole } * 2 > pieces.size
        }

        private fun lettersOf(text: String): String = text.filter { it.isLetterOrDigit() }

        private fun joined(parts: List<Part>): Part {
            if (parts.size == 1) return parts.single()
            val lines = mutableListOf<String>()
            val beside = mutableListOf<String>()
            fun endLine() { if (beside.isNotEmpty()) lines += oneLine(beside); beside.clear() }
            parts.forEach { part ->
                if (part.isPiece) beside += part.lines else { endLine(); lines += part.lines }
            }
            endLine()
            // "[", "3", "]": a note in the middle of a sentence, not a line of its own
            return Part(lines, isPiece = lines.size == 1 && lines[0].startsWith("[") && lines[0].endsWith("]"))
        }

        /** Pieces of a sentence carry their own spaces; the cells of a row and the texts of a card do not. */
        private fun oneLine(pieces: List<String>): String {
            if (pieces.first() == "[" && pieces.last() == "]") return pieces.joinToString("")
            val isSentence = pieces.zipWithNext().any { (a, b) -> a.last().isWhitespace() || b.first().isWhitespace() || b.first() in PUNCTUATION }
            return pieces.joinToString(if (isSentence) "" else SEPARATOR)
        }

        private fun textOf(node: AccessibilityNodeInfo): String? {
            val text = node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription?.takeIf { it.isNotBlank() } ?: return null
            // What a picture shows is said at length; a short one is a rating or an icon that means something.
            // One long word is the name of a file.
            val isPicture = node.className?.contains("Image") == true
            return text.toString().takeUnless { (isPicture || it.none(Char::isWhitespace)) && it.length > MAX_PICTURE_CHARS }
        }
    }

    private companion object {
        const val MAX_NODES = 6_000
        const val CLICK_LEVELS = 3
        const val HEADING = "# "
        /** Where Chrome keeps the address of a link. */
        const val LINK_ADDRESS = "AccessibilityNodeInfo.targetUrl"
        val MAYBE_FOLDED = Regex(""" \[folds nid=([0-9a-f]+)]""")
        const val MAX_DEPTH = 100
        const val MAX_PAGE_DEPTH = 40
        const val MAX_HIDDEN_LEVELS = 2
        const val MAX_CHARS = 80_000
        const val MAX_PICTURE_CHARS = 40
        const val TIME_LIMIT_MS = 6_000L
        const val SEPARATOR = " | "
        const val PUNCTUATION = ",.;:!?)]”’"
        val SPACES = Regex("\\s+")
        val NOTE = Regex("""\[\d{1,3}]""")
        val NOTHING = Part(emptyList(), isPiece = false)
    }
}
