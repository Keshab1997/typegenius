package com.keshabstudios.typegenius

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/**
 * Flutter settings/onboarding activity + the small native bridge the Dart
 * UI uses to open Android keyboard settings, show the input-method picker,
 * and request the microphone permission. The keyboard itself is
 * [TypeGeniusIME] (native, no Flutter engine needed while typing).
 */
class MainActivity : FlutterActivity() {

    private var pendingMicResult: MethodChannel.Result? = null

    private var micOnlyLaunch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleMicRequest(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleMicRequest(intent)
    }

    private fun handleMicRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) != true) return
        intent.removeExtra(EXTRA_REQUEST_MIC)
        if (isMicrophoneGranted()) return
        micOnlyLaunch = true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "isImeEnabled" -> result.success(isImeEnabled())
                    "isImeSelected" -> result.success(isImeSelected())
                    "openInputMethodSettings" -> {
                        startActivity(
                            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                        result.success(null)
                    }
                    "showKeyboardPicker" -> {
                        // showInputMethodPicker() is not public SDK API, so
                        // call it reflectively and fall back to Settings.
                        val shown = try {
                            inputMethodManager().javaClass
                                .getMethod("showInputMethodPicker")
                                .invoke(inputMethodManager())
                            true
                        } catch (_: Exception) {
                            false
                        }
                        if (!shown) {
                            startActivity(
                                Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                        result.success(null)
                    }
                    "isMicrophoneGranted" -> result.success(isMicrophoneGranted())
                    "requestMicrophonePermission" -> {
                        if (isMicrophoneGranted()) {
                            result.success(true)
                        } else {
                            pendingMicResult = result
                            requestPermissions(
                                arrayOf(Manifest.permission.RECORD_AUDIO),
                                REQUEST_MIC,
                            )
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            pendingMicResult?.success(granted)
            pendingMicResult = null
            if (micOnlyLaunch && grantResults.isNotEmpty()) {
                micOnlyLaunch = false
                // Permanently denied: Android shows no dialog, so open app settings.
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                    startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null),
                        ),
                    )
                }
                // Return to the app the user was typing in.
                finish()
            }
        }
    }

    private fun inputMethodManager(): InputMethodManager =
        getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

    private fun isImeEnabled(): Boolean =
        inputMethodManager().enabledInputMethodList.any { it.packageName == packageName }

    private fun isImeSelected(): Boolean {
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return current?.contains(packageName) == true
    }

    private fun isMicrophoneGranted(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val EXTRA_REQUEST_MIC = "com.keshabstudios.typegenius.REQUEST_MIC"
        private const val CHANNEL = "com.keshabstudios.typegenius/ime"
        private const val REQUEST_MIC = 4242
    }
}
