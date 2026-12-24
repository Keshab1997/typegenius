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
 * Typing feedback helper: crisp haptics (10–40ms configurable strength) plus the
 * optional key click sound.
 *
 * Typing is the hottest path in the whole IME — [tap] runs on every single
 * keystroke — so the system service lookups ([Vibrator], [AudioManager]) and the
 * `hasVibrator()` / `hasAmplitudeControl()` probes are resolved once per app
 * [Context] and cached. After the first key, [tap] does no binder IPC and no
 * object allocation beyond the vibration itself.
 *
 * All calls fail soft: any exception (missing service, permission revoked,
 * vibrator gone) is swallowed and we fall back to `View.performHapticFeedback`,
 * which the platform implements without needing the VIBRATE permission.
 */
object ImeFeedback {

    /** Resolved services for one application context. */
    private class Services(
        val vibrator: Vibrator?,
        val hasVibrator: Boolean,
        val hasAmplitudeControl: Boolean,
        val audio: AudioManager?,
    )

    /** One cached entry per application Context instance. */
    private var cachedAppContext: Context? = null
    private var cached: Services? = null

    /** Cached [VibrationEffect]s, keyed by duration+amplitude (max 31 entries). */
    private val effectCache = HashMap<Int, VibrationEffect>(8)

    /** Standard key-press sound id, resolved once. */
    private val SOUND_EFFECT = AudioManager.FX_KEYPRESS_STANDARD

    /**
     * Key-tap feedback. Signature and behaviour are unchanged from the original
     * implementation; only the internals are cached and the haptic curve is
     * amplitude-scaled on API 29+.
     */
    fun tap(context: Context, view: View?, haptics: Boolean, strengthMs: Int, sound: Boolean) {
        if (!haptics && !sound) return
        val services = servicesFor(context)
        if (haptics) {
            vibrateTap(services, view, strengthMs)
        }
        if (sound) {
            playKeyClick(services)
        }
    }

    /**
     * Slightly firmer haptic for "structural" keys (shift, backspace, enter,
     * space). Optional helper: scales the configured strength up by 25%, never
     * past the 40ms ceiling, so feedback stays within the user's setting.
     */
    fun special(context: Context, view: View?, haptics: Boolean, strengthMs: Int, sound: Boolean) {
        tap(
            context = context,
            view = view,
            haptics = haptics,
            strengthMs = ((strengthMs.coerceIn(10, 40)) * 1.25f).toInt().coerceIn(10, 40),
            sound = sound,
        )
    }

    // --------------------------------------------------------------- internals

    private fun servicesFor(context: Context): Services {
        // applicationContext is stable for the process lifetime, so this cache
        // is hit on every keystroke after the first one.
        val app = context.applicationContext ?: context
        val existing = cached
        if (existing != null && cachedAppContext === app) return existing
        val vibrator = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) {
            null
        }
        val audio = try {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (_: Exception) {
            null
        }
        val resolved = Services(
            vibrator = vibrator,
            hasVibrator = try {
                vibrator?.hasVibrator() == true
            } catch (_: Exception) {
                false
            },
            hasAmplitudeControl = try {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    vibrator?.hasAmplitudeControl() == true
            } catch (_: Exception) {
                false
            },
            audio = audio,
        )
        cachedAppContext = app
        cached = resolved
        return resolved
    }

    private fun vibrateTap(services: Services, view: View?, strengthMs: Int) {
        val vibrator = services.vibrator
        var vibrated = false
        if (vibrator != null && services.hasVibrator) {
            val ms = strengthMs.coerceIn(10, 40).toLong()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // API 29+: scale the amplitude with the configured strength so a
                    // 10ms tap feels like a tick and a 40ms tap feels firm, instead
                    // of every strength vibrating at the same default amplitude.
                    val effect = if (services.hasAmplitudeControl) {
                        oneShotEffect(ms, amplitudeFor(ms))
                    } else {
                        // No amplitude control: the platform's own tick is crisper
                        // than a flat default-amplitude one-shot.
                        VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    }
                    vibrator.vibrate(effect)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(oneShotEffect(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(ms)
                }
                vibrated = true
            } catch (_: Exception) {
            }
        }
        if (!vibrated) {
            try {
                view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            } catch (_: Exception) {
            }
        }
    }

    private fun playKeyClick(services: Services) {
        try {
            // Streams honour the system "touch sounds" setting themselves, so no
            // extra gating is needed here.
            services.audio?.playSoundEffect(SOUND_EFFECT)
        } catch (_: Exception) {
        }
    }

    /**
     * Amplitude for a [ms] tap on devices with amplitude control: 10ms -> ~55,
     * 40ms -> ~200. Keeps the full 10–40ms range perceptually distinct while
     * staying well below a jarring full-amplitude buzz.
     */
    private fun amplitudeFor(ms: Long): Int {
        val t = ((ms - 10L) / 30f).coerceIn(0f, 1f)
        return (55f + t * 145f).toInt().coerceIn(1, 255)
    }

    /** Returns a cached one-shot effect; allocates at most once per (ms, amplitude). */
    private fun oneShotEffect(ms: Long, amplitude: Int): VibrationEffect {
        val key = ((ms.toInt() and 0xFF) shl 8) or (amplitude and 0xFF)
        effectCache[key]?.let { return it }
        val effect = VibrationEffect.createOneShot(ms, amplitude)
        // 31 durations x at most 255 amplitudes can occur; keep the map tiny.
        if (effectCache.size > 32) effectCache.clear()
        effectCache[key] = effect
        return effect
    }
}
