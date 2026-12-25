package com.ultron.app.agent

import org.json.JSONObject
import java.util.Locale

/**
 * One action chosen by the AI.
 *
 * [target] is a screen element index (the number in ScreenNode.toText()).
 * [x] and [y] are screen pixels for taps, swipes, and similar gestures.
 */
data class Action(
    val action: String,
    val target: Int? = null,
    val text: String? = null,
    val x: Float? = null,
    val y: Float? = null,
    val appName: String? = null,
    val url: String? = null,
    val reason: String? = null
)

/**
 * Parses the JSON action objects that the AI sends.
 *
 * The parser accepts markdown fences and extra text around the JSON. It scans for
 * balanced {...} objects, so braces inside quoted strings do not confuse it.
 */
object ActionParser {

    val allowed: Set<String> = setOf(
        "tap",
        "long_press",
        "type_text",
        "scroll",
        "swipe",
        "back",
        "home",
        "open_app",
        "open_url",
        "read_screen",
        "wait",
        "reply",
        "confirm_needed",
        "done"
    )

    /**
     * Returns the first JSON object as an [Action], or null when there is no JSON object,
     * the JSON is invalid, "action" is missing, or "action" is not in [allowed].
     */
    fun parse(raw: String): Action? {
        val firstObject = extractJsonObjects(raw).firstOrNull() ?: return null
        return parseObject(firstObject)
    }

    /** Returns every valid allowed action in [raw], in the order it appears. */
    fun parseAll(raw: String): List<Action> {
        return extractJsonObjects(raw).mapNotNull { parseObject(it) }
    }

    /**
     * Finds every top-level balanced {...} block, ignoring markdown fences and text before
     * or after the objects. Braces inside strings and escaped quotes are handled.
     */
    private fun extractJsonObjects(raw: String): List<String> {
        val text = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```JSON", "", ignoreCase = true)
            .replace("```", "")

        val objects = ArrayList<String>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false

        for (i in text.indices) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }

                '}' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && start >= 0) {
                            objects.add(text.substring(start, i + 1))
                            start = -1
                        }
                    }
                }
            }
        }
        return objects
    }

    private fun parseObject(json: String): Action? {
        return try {
            val obj = JSONObject(json)
            val action = obj.stringOrNull("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (action.isEmpty() || action !in allowed) return null

            Action(
                action = action,
                target = obj.intOrNull("target"),
                text = obj.stringOrNull("text"),
                x = obj.doubleOrNull("x")?.toFloat(),
                y = obj.doubleOrNull("y")?.toFloat(),
                appName = obj.stringOrNull("appName"),
                url = obj.stringOrNull("url"),
                reason = obj.stringOrNull("reason")
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun JSONObject.stringOrNull(name: String): String? {
        if (!has(name) || isNull(name)) return null
        return when (val value = opt(name)) {
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> null
        }
    }

    private fun JSONObject.intOrNull(name: String): Int? {
        if (!has(name) || isNull(name)) return null
        return when (val value = opt(name)) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private fun JSONObject.doubleOrNull(name: String): Double? {
        if (!has(name) || isNull(name)) return null
        return when (val value = opt(name)) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
    }
}
