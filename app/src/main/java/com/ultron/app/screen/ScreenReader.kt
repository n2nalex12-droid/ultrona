package com.ultron.app.screen

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Turns an accessibility node tree into a small flat list of [ScreenNode] items
 * that the AI can read.
 */
object ScreenReader {

    private const val MAX_DEPTH = 60
    private const val MAX_NODES = 120
    private const val MAX_OUTPUT_CHARS = 4000
    private const val MAX_VISITED_NODES = 4000

    /**
     * Walks [root] depth first and returns the useful nodes.
     *
     * A node is kept when it has text, a content description, or any action flag
     * (clickable, editable, scrollable). Empty layout containers are skipped, but their
     * children are still visited.
     *
     * The walk stops after 120 nodes or when the joined toText() output would pass
     * 4000 characters. Null root returns an empty list. Nodes are never recycled here.
     */
    fun readScreen(root: AccessibilityNodeInfo?): List<ScreenNode> {
        if (root == null) return emptyList()

        val kept = ArrayList<ScreenNode>()
        var outputLength = 0
        var visited = 0
        var stopped = false

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (stopped) return
            if (depth > MAX_DEPTH) return
            if (visited >= MAX_VISITED_NODES) {
                stopped = true
                return
            }
            if (kept.size >= MAX_NODES) {
                stopped = true
                return
            }
            visited++

            val text = runCatching { node.text?.toString() }.getOrNull()
            val description = runCatching { node.contentDescription?.toString() }.getOrNull()
            val clickable = runCatching { node.isClickable }.getOrDefault(false)
            val editable = runCatching { node.isEditable }.getOrDefault(false)
            val scrollable = runCatching { node.isScrollable }.getOrDefault(false)

            val hasContent = !text.isNullOrBlank() ||
                !description.isNullOrBlank() ||
                clickable ||
                editable ||
                scrollable

            if (hasContent) {
                val bounds = Rect()
                runCatching { node.getBoundsInScreen(bounds) }

                val candidate = ScreenNode(
                    index = kept.size,
                    text = text,
                    contentDescription = description,
                    className = runCatching { node.className?.toString() }.getOrNull(),
                    viewId = runCatching { node.viewIdResourceName }.getOrNull(),
                    bounds = Rect(bounds),
                    clickable = clickable,
                    editable = editable,
                    scrollable = scrollable,
                    focused = runCatching { node.isFocused }.getOrDefault(false)
                )

                val addedLength = candidate.toText().length + if (kept.isEmpty()) 0 else 1
                if (outputLength + addedLength > MAX_OUTPUT_CHARS) {
                    stopped = true
                    return
                }

                kept.add(candidate)
                outputLength += addedLength
                if (kept.size >= MAX_NODES) {
                    stopped = true
                    return
                }
            }

            val childCount = runCatching { node.childCount }.getOrDefault(0)
            for (i in 0 until childCount) {
                if (stopped) break
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                visit(child, depth + 1)
            }
        }

        visit(root, 0)
        return kept
    }
}
