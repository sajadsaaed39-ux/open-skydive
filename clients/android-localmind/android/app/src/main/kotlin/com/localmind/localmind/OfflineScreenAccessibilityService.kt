package com.localmind.localmind

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Path
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class OfflineScreenAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: OfflineScreenAccessibilityService? = null

        fun isEnabled(context: android.content.Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(
                context,
                OfflineScreenAccessibilityService::class.java
            ).flattenToString()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }

    private var screenWidth = 0
    private var screenHeight = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        startForegroundNotification()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "open_skydive_offline",
                "OpenSkydive Offline",
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = "يعمل مساعد الشاشة المحلي في الخلفية"
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
            val notification = Notification.Builder(this, channel.id)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("OpenSkydive Offline")
                .setContentText("جاهز لمهامك المحلية")
                .setOngoing(true)
                .build()
            startForeground(3001, notification)
        }
    }

    fun captureScreen(result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            result.error("unsupported", "Android 12+ is required", null)
            return
        }

        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val buffer: HardwareBuffer = screenshot.hardwareBuffer
                    var hardwareBitmap: Bitmap? = null
                    var source: Bitmap? = null
                    var scaled: Bitmap? = null
                    try {
                        hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                        if (hardwareBitmap == null) {
                            result.error("capture", "Could not create bitmap", null)
                            return
                        }
                        source = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        if (source == null) {
                            result.error("capture", "Could not copy bitmap", null)
                            return
                        }
                        screenWidth = source.width
                        screenHeight = source.height

                        val edge = max(screenWidth, screenHeight)
                        val scale = if (edge > 1280) 1280f / edge.toFloat() else 1f
                        scaled = if (scale < 1f) {
                            Bitmap.createScaledBitmap(
                                source,
                                (screenWidth * scale).toInt().coerceAtLeast(1),
                                (screenHeight * scale).toInt().coerceAtLeast(1),
                                true
                            )
                        } else {
                            source
                        }

                        val dir = File(cacheDir, "screen_agent").apply { mkdirs() }
                        val file = File(dir, "screen-${System.currentTimeMillis()}.jpg")
                        FileOutputStream(file).use { output ->
                            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 78, output)) {
                                throw IllegalStateException("JPEG compression failed")
                            }
                        }
                        result.success(file.absolutePath)
                    } catch (error: Throwable) {
                        result.error("capture", error.message, null)
                    } finally {
                        if (scaled != null && scaled !== source) scaled.recycle()
                        if (source != null) source.recycle()
                        hardwareBitmap?.recycle()
                        buffer.close()
                    }
                }

                override fun onFailure(errorCode: Int) {
                    result.error("capture", "Android screenshot error $errorCode", null)
                }
            }
        )
    }

    fun tap(normalizedX: Double, normalizedY: Double): Boolean {
        if (!valid(normalizedX) || !valid(normalizedY) || screenWidth <= 0 || screenHeight <= 0) {
            return false
        }
        val x = (normalizedX * screenWidth).toFloat().coerceIn(0f, (screenWidth - 1).toFloat())
        val y = (normalizedY * screenHeight).toFloat().coerceIn(0f, (screenHeight - 1).toFloat())
        val path = Path().apply {
            moveTo(x, y)
            lineTo(min(x + 1f, (screenWidth - 1).toFloat()), y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 90))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(
        normalizedX1: Double,
        normalizedY1: Double,
        normalizedX2: Double,
        normalizedY2: Double
    ): Boolean {
        val coordinates = listOf(normalizedX1, normalizedY1, normalizedX2, normalizedY2)
        if (coordinates.any { !valid(it) } || screenWidth <= 0 || screenHeight <= 0) {
            return false
        }
        val x1 = (normalizedX1 * screenWidth).toFloat().coerceIn(0f, (screenWidth - 1).toFloat())
        val y1 = (normalizedY1 * screenHeight).toFloat().coerceIn(0f, (screenHeight - 1).toFloat())
        val x2 = (normalizedX2 * screenWidth).toFloat().coerceIn(0f, (screenWidth - 1).toFloat())
        val y2 = (normalizedY2 * screenHeight).toFloat().coerceIn(0f, (screenHeight - 1).toFloat())
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 500))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun typeText(text: String): Boolean {
        if (text.isBlank() || text.length > 500) return false
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!focused.isEditable || focused.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun containsPasswordField(): Boolean = containsPasswordField(rootInActiveWindow)

    private fun containsPasswordField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isPassword) return true
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            if (containsPasswordField(child)) return true
        }
        return false
    }

    private fun valid(value: Double): Boolean =
        value.isFinite() && value >= 0.0 && value <= 1.0
}
