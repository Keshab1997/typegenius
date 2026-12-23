package com.keshabstudios.typegenius

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
        private const val CHANNEL = "com.keshabstudios.typegenius/ime"
        private const val REQUEST_MIC = 4242
    }
}
