package com.localmind.localmind

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.accessibilityservice.AccessibilityService
import android.view.WindowManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/**
 * Main activity for LocalMind.
 *
 * Extends the v2 embedding FlutterActivity. The v1 embedding was removed from
 * Flutter, so importing `io.flutter.app.FlutterActivity` (v1) fails the build
 * with "use of deleted Android v1 embedding".
 *
 * It also owns the `com.localmind.localmind/secure_screen` channel, the only
 * reason this class is not empty: while the app's lock is on, notes must not
 * be captured into screenshots or the recents thumbnail, and that is a window
 * flag only native code can set.
 */
class MainActivity : FlutterActivity() {

    private val secureScreenChannel = "com.localmind.localmind/secure_screen"
    private val screenAgentChannel = "com.localmind.localmind/screen_agent"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, secureScreenChannel)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "enableSecure" -> {
                        applySecure(true)
                        result.success(null)
                    }
                    "disableSecure" -> {
                        applySecure(false)
                        result.success(null)
                    }
                    "openSecuritySettings" -> {
                        // Fail-closed screen escape hatch: send the user to the
                        // system settings where a screen lock can be set.
                        try {
                            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                            result.success(null)
                        } catch (e: ActivityNotFoundException) {
                            result.error("no_settings_activity", e.message, null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, screenAgentChannel)
            .setMethodCallHandler { call, channelResult ->
                val service = OfflineScreenAccessibilityService.instance
                when (call.method) {
                    "isEnabled" -> channelResult.success(
                        service != null && OfflineScreenAccessibilityService.isEnabled(this)
                    )
                    "openSettings" -> {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        channelResult.success(null)
                    }
                    "hasPassword" -> channelResult.success(
                        service?.containsPasswordField() ?: false
                    )
                    "capture" -> {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            channelResult.error("unsupported", "Android 12+ is required", null)
                        } else if (service == null) {
                            channelResult.error("disabled", "Accessibility service is disabled", null)
                        } else {
                            service.captureScreen(channelResult)
                        }
                    }
                    "tap" -> {
                        val x = (call.argument<Double>("x") ?: -1.0)
                        val y = (call.argument<Double>("y") ?: -1.0)
                        channelResult.success(service?.tap(x, y) ?: false)
                    }
                    "swipe" -> {
                        val x1 = (call.argument<Double>("x1") ?: -1.0)
                        val y1 = (call.argument<Double>("y1") ?: -1.0)
                        val x2 = (call.argument<Double>("x2") ?: -1.0)
                        val y2 = (call.argument<Double>("y2") ?: -1.0)
                        channelResult.success(service?.swipe(x1, y1, x2, y2) ?: false)
                    }
                    "back" -> channelResult.success(
                        service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
                    )
                    "home" -> channelResult.success(
                        service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
                    )
                    "type" -> {
                        val text = call.argument<String>("text")
                        channelResult.success(if (text == null) false else service?.typeText(text) ?: false)
                    }
                    else -> channelResult.notImplemented()
                }
            }
    }

    /**
     * FLAG_SECURE keeps this window out of screenshots and screen recordings.
     * On API 33+ the recents thumbnail is a separate opt-out, so toggle both.
     */
    private fun applySecure(enabled: Boolean) {
        runOnUiThread {
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setRecentsScreenshotEnabled(!enabled)
            }
        }
    }
}
