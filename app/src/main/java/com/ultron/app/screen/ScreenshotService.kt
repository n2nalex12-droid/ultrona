package com.ultron.app.screen

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Takes a screenshot through the running accessibility service (Android 11 / API 30 and up)
 * and saves it as a PNG in the app cache.
 *
 * Below API 30, or when the accessibility service is not running, capture() returns null.
 */
object ScreenshotService {

    private const val TIMEOUT_MS = 5_000L
    private const val PNG_QUALITY = 90

    /**
     * Captures the default display and returns the saved file, or null on any failure,
     * timeout, missing service, or unsupported Android version. Never throws.
     */
    suspend fun capture(context: Context): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

        return try {
            val service = UltronAccessibilityService.get() ?: return null
            val appContext = context.applicationContext
            val mainExecutor = ContextCompat.getMainExecutor(appContext)
            val directory = File(appContext.cacheDir, "screen").also { it.mkdirs() }

            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    val callback = object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val buffer = try {
                                screenshot.hardwareBuffer
                            } catch (_: Throwable) {
                                null
                            }

                            if (buffer == null) {
                                if (continuation.isActive) continuation.resume(null)
                                return
                            }

                            var result: File? = null
                            try {
                                if (continuation.isActive) {
                                    val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                    val software = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                    wrapped?.recycle()
                                    if (software != null) {
                                        try {
                                            result = savePng(directory, software)
                                        } finally {
                                            software.recycle()
                                        }
                                    }
                                }
                            } catch (_: Throwable) {
                                result = null
                            } finally {
                                runCatching { buffer.close() }
                            }

                            if (continuation.isActive) continuation.resume(result)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    }

                    try {
                        service.takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
                    } catch (_: Throwable) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** Saves [bitmap] as shot_<time>.png in [directory]. Returns null on failure. */
    private fun savePng(directory: File, bitmap: Bitmap): File? {
        return try {
            if (!directory.exists() && !directory.mkdirs()) return null
            val file = File(directory, "shot_${System.currentTimeMillis()}.png")
            val saved = FileOutputStream(file).use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
            }
            if (saved) {
                file
            } else {
                file.delete()
                null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
