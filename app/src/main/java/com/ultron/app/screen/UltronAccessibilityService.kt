package com.ultron.app.screen

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads the active screen and performs actions for Ultron.
 *
 * The service is declared in AndroidManifest.xml with the accessibility service
 * config in res/xml/accessibility_service_config.xml.
 *
 * All public helpers are safe when no window is active: they return null, false,
 * or an empty list instead of throwing.
 */
class UltronAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are not needed. The screen is read on demand.
    }

    override fun onInterrupt() {
        // No feedback to interrupt.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------------
    // Screen reading
    // ---------------------------------------------------------------------

    /** Returns the useful nodes on the current screen, in the same order the AI sees them. */
    fun screenText(): List<ScreenNode> {
        return ScreenReader.readScreen(safeRoot())
    }

    /**
     * Returns the accessibility node that has [index] in [screenText], or null.
     *
     * The walk mirrors ScreenReader: same depth-first order, same keep rule, same depth
     * and visited limits. ScreenReader.readScreen() is used first to confirm that the
     * index exists inside its node and character limits.
     */
    fun findNode(index: Int): AccessibilityNodeInfo? {
        if (index < 0) return null
        val root = safeRoot() ?: return null
        val summary = ScreenReader.readScreen(root)
        if (index >= summary.size) return null

        var nextIndex = 0
        var visited = 0
        var found: AccessibilityNodeInfo? = null

        fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > MAX_DEPTH || visited >= MAX_VISITED_NODES) return false
            visited++

            if (hasContent(node)) {
                if (nextIndex == index) {
                    found = node
                    return true
                }
                nextIndex++
            }

            val childCount = runCatching { node.childCount }.getOrDefault(0)
            for (i in 0 until childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                if (visit(child, depth + 1)) return true
            }
            return false
        }

        visit(root, 0)
        return found
    }

    /**
     * Returns the first node (depth first) whose text or content description contains
     * [text], ignoring case. Returns null for a blank query or no match.
     */
    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        val query = text.trim()
        if (query.isEmpty()) return null
        val root = safeRoot() ?: return null

        var visited = 0
        var found: AccessibilityNodeInfo? = null

        fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > MAX_DEPTH || visited >= MAX_VISITED_NODES) return false
            visited++

            val label = runCatching { node.text?.toString() }.getOrNull()
            val description = runCatching { node.contentDescription?.toString() }.getOrNull()
            if (label?.contains(query, ignoreCase = true) == true ||
                description?.contains(query, ignoreCase = true) == true
            ) {
                found = node
                return true
            }

            val childCount = runCatching { node.childCount }.getOrDefault(0)
            for (i in 0 until childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                if (visit(child, depth + 1)) return true
            }
            return false
        }

        visit(root, 0)
        return found
    }

    // ---------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------

    /**
     * Taps the node with [index]. If that node is not clickable, the click goes to the
     * nearest clickable parent. Returns false when the node is missing or no clickable
     * node exists.
     */
    fun tap(index: Int): Boolean {
        val node = findNode(index) ?: return false
        val target = clickableSelfOrParent(node) ?: return false
        return runCatching {
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
    }

    /** Long-presses the node with [index], using the nearest clickable parent if needed. */
    fun longPress(index: Int): Boolean {
        val node = findNode(index) ?: return false
        val target = clickableSelfOrParent(node) ?: return false
        return runCatching {
            target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
        }.getOrDefault(false)
    }

    /** Replaces the text of the node with [index]. */
    fun setText(index: Int, text: String): Boolean {
        val node = findNode(index) ?: return false
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return runCatching {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        }.getOrDefault(false)
    }

    /** Scrolls the node with [index] forward (down) or backward (up). */
    fun scroll(index: Int, forward: Boolean): Boolean {
        val node = findNode(index) ?: return false
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return runCatching { node.performAction(action) }.getOrDefault(false)
    }

    /** Performs the system Back action. */
    fun globalBack(): Boolean {
        return runCatching {
            performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }.getOrDefault(false)
    }

    /** Performs the system Home action. */
    fun globalHome(): Boolean {
        return runCatching {
            performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }.getOrDefault(false)
    }

    // ---------------------------------------------------------------------
    // Internal helpers
    // ---------------------------------------------------------------------

    private fun safeRoot(): AccessibilityNodeInfo? {
        return runCatching { rootInActiveWindow }.getOrNull()
    }

    /** Same keep rule as ScreenReader: non-empty labels or any action flag. */
    private fun hasContent(node: AccessibilityNodeInfo): Boolean {
        val text = runCatching { node.text?.toString() }.getOrNull()
        val description = runCatching { node.contentDescription?.toString() }.getOrNull()
        return !text.isNullOrBlank() ||
            !description.isNullOrBlank() ||
            runCatching { node.isClickable }.getOrDefault(false) ||
            runCatching { node.isEditable }.getOrDefault(false) ||
            runCatching { node.isScrollable }.getOrDefault(false)
    }

    /** Walks up from [node] to the first clickable node, including [node] itself. */
    private fun clickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var levels = 0
        while (current != null && levels < MAX_PARENT_LEVELS) {
            val candidate = current
            if (runCatching { candidate.isClickable }.getOrDefault(false)) {
                return candidate
            }
            val parent = runCatching { candidate.parent }.getOrNull() ?: return null
            if (parent == candidate) return null
            current = parent
            levels++
        }
        return null
    }

    companion object {
        private const val MAX_DEPTH = 60
        private const val MAX_VISITED_NODES = 4000
        private const val MAX_PARENT_LEVELS = 20

        @Volatile
        private var instance: UltronAccessibilityService? = null

        /** True when the user has turned on the Ultron accessibility service. */
        fun isRunning(): Boolean = instance != null

        /** Returns the running service, or null when it is not enabled. */
        fun get(): UltronAccessibilityService? = instance
    }
}
