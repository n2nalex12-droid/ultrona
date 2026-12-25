package com.ultron.app.agent

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Path
import android.net.Uri
import android.os.Build
import com.ultron.app.screen.UltronAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Runs one [Action] and returns a short log line for the chat.
 *
 * Screen actions go through the running [UltronAccessibilityService]. App and URL
 * actions use the Android package manager and intent system.
 */
class ActionExecutor(private val context: Context) {

    data class Result(
        val ok: Boolean,
        val message: String,
        val finished: Boolean = false,
        val needsConfirm: Boolean = false
    )

    suspend fun execute(action: Action): Result {
        return try {
            when (action.action.trim().lowercase(Locale.ROOT)) {
                "tap" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    val index = action.target
                        ?: return Result(false, "tap needs a target element index")
                    if (service.tap(index)) {
                        Result(true, "Tapped element $index")
                    } else {
                        Result(false, "Could not tap element $index")
                    }
                }

                "long_press" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    val index = action.target
                        ?: return Result(false, "long_press needs a target element index")
                    if (service.longPress(index)) {
                        Result(true, "Long-pressed element $index")
                    } else {
                        Result(false, "Could not long-press element $index")
                    }
                }

                "type_text" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    val index = action.target
                        ?: return Result(false, "type_text needs a target field index")
                    val text = action.text
                        ?: return Result(false, "type_text needs text")
                    if (service.setText(index, text)) {
                        Result(true, "Typed text into element $index")
                    } else {
                        Result(false, "Could not type into element $index")
                    }
                }

                "scroll" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    val index = action.target
                        ?: return Result(false, "scroll needs a scrollable element index")
                    val forward = !action.text.equals("up", ignoreCase = true)
                    if (service.scroll(index, forward)) {
                        Result(true, if (forward) "Scrolled down" else "Scrolled up")
                    } else {
                        Result(false, "Could not scroll element $index")
                    }
                }

                "swipe" -> swipe(action)

                "back" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    if (service.globalBack()) {
                        Result(true, "Pressed Back")
                    } else {
                        Result(false, "Could not press Back")
                    }
                }

                "home" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    if (service.globalHome()) {
                        Result(true, "Pressed Home")
                    } else {
                        Result(false, "Could not press Home")
                    }
                }

                "open_app" -> openApp(action)

                "open_url" -> openUrl(action)

                "read_screen" -> {
                    val service = UltronAccessibilityService.get()
                        ?: return Result(false, SERVICE_OFF)
                    val text = service.screenText().joinToString("\n") { it.toText() }
                    Result(true, text)
                }

                "wait" -> {
                    delay(WAIT_MS)
                    Result(true, "Waited $WAIT_MS ms")
                }

                "reply" -> {
                    Result(true, action.text.orEmpty())
                }

                "confirm_needed" -> {
                    Result(
                        ok = true,
                        message = action.reason?.takeIf { it.isNotBlank() }
                            ?: action.text?.takeIf { it.isNotBlank() }
                            ?: "Please confirm this action.",
                        needsConfirm = true
                    )
                }

                "done" -> {
                    Result(
                        ok = true,
                        message = action.reason?.takeIf { it.isNotBlank() } ?: "Done",
                        finished = true
                    )
                }

                else -> Result(false, "Unknown action")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result(false, t.message?.takeIf { it.isNotBlank() } ?: "Action failed")
        }
    }

    /**
     * Swipes from the middle of the screen to (x, y) when both coordinates are given.
     * Without coordinates it swipes up from the middle of the screen.
     */
    private suspend fun swipe(action: Action): Result {
        val service = UltronAccessibilityService.get()
            ?: return Result(false, SERVICE_OFF)
        val metrics = service.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)

        val startX = width / 2f
        val startY = height / 2f
        val hasCoordinates = action.x != null && action.y != null
        val endX = action.x ?: startX
        val endY = action.y ?: (startY - height * 0.30f).coerceAtLeast(1f)

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, SWIPE_DURATION_MS))
            .build()

        val dispatched = withContext(Dispatchers.Main.immediate) {
            runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }
        if (!dispatched) return Result(false, "Could not swipe")

        delay(SWIPE_DURATION_MS + 50L)
        return if (hasCoordinates) {
            Result(true, "Swiped to (${endX.toInt()}, ${endY.toInt()})")
        } else {
            Result(true, "Swiped up")
        }
    }

    /**
     * First tries action.appName as a package name. If that misses, it searches launchable
     * apps for a label that matches ignoring case.
     */
    private fun openApp(action: Action): Result {
        val name = action.appName?.trim().orEmpty()
        if (name.isEmpty()) return Result(false, "open_app needs an app name")

        val packageManager = context.packageManager
        var launchIntent: Intent? = runCatching {
            packageManager.getLaunchIntentForPackage(name)
        }.getOrNull()

        if (launchIntent == null) {
            val matchedPackage = findPackageByLabel(packageManager, name)
            if (matchedPackage != null) {
                launchIntent = runCatching {
                    packageManager.getLaunchIntentForPackage(matchedPackage)
                }.getOrNull()
            }
        }

        val intent = launchIntent ?: return Result(false, "App not found: $name")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        return if (launched) {
            Result(true, "Opened $name")
        } else {
            Result(false, "Could not open $name")
        }
    }

    private fun findPackageByLabel(packageManager: PackageManager, name: String): String? {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching {
            queryLauncherActivities(packageManager, launcherIntent)
        }.getOrDefault(emptyList())

        return activities.firstOrNull { info ->
            val label = runCatching { info.loadLabel(packageManager).toString() }.getOrNull().orEmpty()
            label.equals(name, ignoreCase = true)
        }?.activityInfo?.packageName
    }

    @Suppress("DEPRECATION")
    private fun queryLauncherActivities(packageManager: PackageManager, intent: Intent): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            packageManager.queryIntentActivities(intent, 0)
        }
    }

    /** Opens action.url in the browser. Adds https:// when the URL has no scheme. */
    private fun openUrl(action: Action): Result {
        val raw = action.url?.trim().orEmpty()
        if (raw.isEmpty()) return Result(false, "open_url needs a URL")

        val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(raw)
        val finalUrl = if (hasScheme) raw else "https://$raw"

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Result(true, "Opened $finalUrl")
        } catch (t: Throwable) {
            Result(false, "Could not open URL: ${t.message ?: "no browser available"}")
        }
    }

    private companion object {
        const val SERVICE_OFF = "Accessibility service is off"
        const val WAIT_MS = 800L
        const val SWIPE_DURATION_MS = 300L
    }
}
