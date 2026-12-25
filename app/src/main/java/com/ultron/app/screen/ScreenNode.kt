package com.ultron.app.screen

import android.graphics.Rect

/**
 * One element on the screen that the AI can see or act on.
 *
 * [index] is the position in the current screen summary. It is used by
 * findNodeByIndex() to find the matching accessibility node.
 */
data class ScreenNode(
    val index: Int,
    val text: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val viewId: String? = null,
    val bounds: Rect = Rect(),
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val focused: Boolean = false
) {
    /** Center of the element in screen pixels. */
    val centerX: Int get() = bounds.centerX()
    val centerY: Int get() = bounds.centerY()

    /**
     * One compact line for the AI, for example:
     * [3] text="Send" id=send class=Button bounds=(10,20,110,80) clickable
     *
     * Empty or null parts are left out. Newlines in labels are replaced with spaces.
     */
    fun toText(): String = buildString {
        append('[').append(index).append(']')

        val cleanText = text?.oneLine()
        if (!cleanText.isNullOrEmpty()) {
            append(" text=\"").append(cleanText).append('"')
        }

        val cleanDescription = contentDescription?.oneLine()
        if (!cleanDescription.isNullOrEmpty() && cleanDescription != cleanText) {
            append(" desc=\"").append(cleanDescription).append('"')
        }

        val cleanId = viewId?.oneLine()
        if (!cleanId.isNullOrEmpty()) {
            append(" id=").append(cleanId)
        }

        val cleanClass = className?.substringAfterLast('.')?.oneLine()
        if (!cleanClass.isNullOrEmpty()) {
            append(" class=").append(cleanClass)
        }

        append(" bounds=(")
            .append(bounds.left).append(',')
            .append(bounds.top).append(',')
            .append(bounds.right).append(',')
            .append(bounds.bottom).append(')')

        if (clickable) append(" clickable")
        if (editable) append(" editable")
        if (scrollable) append(" scrollable")
        if (focused) append(" focused")
    }

    private fun String.oneLine(): String = replace('\n', ' ').replace('\r', ' ').trim()
}
