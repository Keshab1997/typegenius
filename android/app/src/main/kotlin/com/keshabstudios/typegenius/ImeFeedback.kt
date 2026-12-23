package com.keshabstudios.typegenius

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Clean feedback helper supporting custom haptic vibration duration (10–40ms)
 * via VibrationEffect on API 26+ with safe fallback to View.performHapticFeedback.
 */
object ImeFeedback {

    fun tap(context: Context, view: View?, haptics: Boolean, strengthMs: Int, sound: Boolean) {
        if (haptics) {
            val ms = strengthMs.coerceIn(10, 40).toLong()
            var vibrated = false
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(ms)
                    }
                    vibrated = true
                }
            } catch (_: Exception) {
            }
            if (!vibrated) {
                try {
                    view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                } catch (_: Exception) {
                }
            }
        }
        if (sound) {
            try {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audio?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
            } catch (_: Exception) {
            }
        }
    }
}
