package com.keshabstudios.typegenius

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import kotlin.math.roundToInt

/**
 * Gboard-inspired color tokens and lightweight drawable builders.
 * Zero thick borders, zero harsh gradients, crisp pressed-state feedback,
 * subtle bottom key depth in dark mode and soft elevation lip in light mode.
 */
data class KeyboardPalette(
    val isDark: Boolean,
    val keyboardBg: Int,
    val normalKeyBg: Int,
    val normalKeyPressedBg: Int,
    val normalKeyShadow: Int,
    val specialKeyBg: Int,
    val specialKeyPressedBg: Int,
    val specialKeyShadow: Int,
    val mainText: Int,
    val secondaryText: Int,
    val aiAccent: Int,
    /** [aiAccent] nudged to WCAG AA for use as *text/glyph* on key surfaces. */
    val aiAccentText: Int,
    val aiTintBg: Int,
    val aiTintPressedBg: Int,
    val enterKeyBg: Int,
    val enterKeyPressedBg: Int,
    val enterIconColor: Int,
    val shiftActiveBg: Int,
    val dividerColor: Int,
    val cardBg: Int,
    val chipBg: Int,
    val chipPressedBg: Int,
    val iconRippleBg: Int,
    val popupBg: Int,
    val popupStroke: Int,
    val keyBorderColor: Int = 0,
)

object KeyboardTheme {

    private const val DEFAULT_SETTINGS_ACCENT = 0xFF8B5CF6.toInt()

    fun palette(
        isDark: Boolean,
        configuredAccent: Int = DEFAULT_SETTINGS_ACCENT,
        amoledDark: Boolean = false,
        keyBorders: Boolean = false,
        themePreset: String = "default",
    ): KeyboardPalette {
        val presetAccent = when (themePreset) {
            "ocean" -> 0xFF0EA5E9.toInt()
            "sunset" -> 0xFFF43F5E.toInt()
            "forest" -> 0xFF10B981.toInt()
            else -> configuredAccent
        }
        val useAmoled = isDark && (amoledDark || themePreset == "amoled")
        val aiAccent = if (presetAccent == DEFAULT_SETTINGS_ACCENT) {
            // Dark: 0xFFBCA5FE keeps the purple identity but reaches WCAG AA on
            // the normal key face (3.85 -> 4.96:1). Light purple already passes.
            if (isDark) 0xFFBCA5FE.toInt() else 0xFF7C3AED.toInt()
        } else {
            presetAccent
        }
        val enterBg = if (presetAccent == DEFAULT_SETTINGS_ACCENT) {
            0xFF7C3AED.toInt()
        } else {
            presetAccent
        }
        val enterFg = contrastOn(enterBg)
        // Readable form of the accent for glyphs/labels painted on key surfaces.
        // Computed once per palette build (never in the key draw path) so the
        // keycap painter can just read a token.
        val shiftFaceBg = if (isDark) {
            blendWithAlpha(withAlpha(aiAccent, SHIFT_ACTIVE_TINT_DARK), specialKeyFor(themePreset, useAmoled))
        } else {
            blendWithAlpha(withAlpha(aiAccent, SHIFT_ACTIVE_TINT_LIGHT), SPECIAL_KEY_LIGHT)
        }
        val accentText = readableAccent(
            accent = aiAccent,
            text = if (isDark) 0xFFFFFFFF.toInt() else 0xFF202124.toInt(),
            backgrounds = intArrayOf(
                // Every surface an accent glyph or accent label can land on.
                shiftFaceBg,
                if (isDark) 0xFF3C4043.toInt() else 0xFFFFFFFF.toInt(),
                if (isDark) specialKeyFor(themePreset, useAmoled) else SPECIAL_KEY_LIGHT,
                if (isDark) keyboardBgFor(themePreset, useAmoled) else KEYBOARD_BG_LIGHT,
                if (isDark) 0xFF52565A.toInt() else 0xFFE6E8EE.toInt(),
            ),
        )

        if (isDark && themePreset == "ocean") {
            return KeyboardPalette(
                isDark = true,
                keyboardBg = 0xFF0F172A.toInt(),
                normalKeyBg = 0xFF1E293B.toInt(),
                normalKeyPressedBg = 0xFF334155.toInt(),
                normalKeyShadow = 0xFF020617.toInt(),
                specialKeyBg = 0xFF172033.toInt(),
                specialKeyPressedBg = 0xFF28354C.toInt(),
                specialKeyShadow = 0xFF020617.toInt(),
                mainText = 0xFFF8FAFC.toInt(),
                // Tuned for WCAG AA on the pressed key face (4.04 -> 5.08:1).
                secondaryText = 0xFFAAB7C7.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x2B),
                aiTintPressedBg = withAlpha(aiAccent, 0x45),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x33),
                dividerColor = 0x26FFFFFF,
                cardBg = 0xFF172033.toInt(),
                chipBg = 0xFF1E293B.toInt(),
                chipPressedBg = 0xFF334155.toInt(),
                iconRippleBg = 0x22FFFFFF,
                popupBg = 0xFF273449.toInt(),
                popupStroke = 0x28FFFFFF,
                keyBorderColor = if (keyBorders) 0x2EFFFFFF else 0,
            )
        }
        if (isDark && themePreset == "forest") {
            return KeyboardPalette(
                isDark = true,
                keyboardBg = 0xFF0C1A16.toInt(),
                normalKeyBg = 0xFF172E28.toInt(),
                normalKeyPressedBg = 0xFF234239.toInt(),
                normalKeyShadow = 0xFF040B09.toInt(),
                specialKeyBg = 0xFF11231E.toInt(),
                specialKeyPressedBg = 0xFF1C352E.toInt(),
                specialKeyShadow = 0xFF040B09.toInt(),
                mainText = 0xFFECFDF5.toInt(),
                secondaryText = 0xFF94BDB0.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x2B),
                aiTintPressedBg = withAlpha(aiAccent, 0x45),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x33),
                dividerColor = 0x24FFFFFF,
                cardBg = 0xFF11231E.toInt(),
                chipBg = 0xFF172E28.toInt(),
                chipPressedBg = 0xFF234239.toInt(),
                iconRippleBg = 0x22FFFFFF,
                popupBg = 0xFF213C34.toInt(),
                popupStroke = 0x28FFFFFF,
                keyBorderColor = if (keyBorders) 0x2EFFFFFF else 0,
            )
        }
        if (isDark && themePreset == "sunset") {
            return KeyboardPalette(
                isDark = true,
                keyboardBg = 0xFF1C1318.toInt(),
                normalKeyBg = 0xFF2D1F27.toInt(),
                normalKeyPressedBg = 0xFF422E39.toInt(),
                normalKeyShadow = 0xFF0B0609.toInt(),
                specialKeyBg = 0xFF24181F.toInt(),
                specialKeyPressedBg = 0xFF36242E.toInt(),
                specialKeyShadow = 0xFF0B0609.toInt(),
                mainText = 0xFFFFF1F2.toInt(),
                secondaryText = 0xFFC7A4B0.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x2B),
                aiTintPressedBg = withAlpha(aiAccent, 0x45),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                // Lower tint on this (warm, saturated) preset so the accent shift
                // glyph keeps WCAG AA contrast against its own active background.
                shiftActiveBg = withAlpha(aiAccent, 0x22),
                dividerColor = 0x2EFFFFFF,
                cardBg = 0xFF24181F.toInt(),
                chipBg = 0xFF2D1F27.toInt(),
                chipPressedBg = 0xFF422E39.toInt(),
                iconRippleBg = 0x22FFFFFF,
                popupBg = 0xFF3B2832.toInt(),
                popupStroke = 0x28FFFFFF,
                keyBorderColor = if (keyBorders) 0x2EFFFFFF else 0,
            )
        }

        return if (useAmoled) {
            KeyboardPalette(
                isDark = true,
                keyboardBg = 0xFF000000.toInt(),
                normalKeyBg = 0xFF18181B.toInt(),
                normalKeyPressedBg = 0xFF2D2D32.toInt(),
                normalKeyShadow = 0xFF000000.toInt(),
                specialKeyBg = 0xFF0F0F12.toInt(),
                specialKeyPressedBg = 0xFF222226.toInt(),
                specialKeyShadow = 0xFF000000.toInt(),
                mainText = 0xFFFFFFFF.toInt(),
                secondaryText = 0xFFA1A1AA.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x2B),
                aiTintPressedBg = withAlpha(aiAccent, 0x45),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x33),
                dividerColor = 0x24FFFFFF,
                cardBg = 0xFF121215.toInt(),
                chipBg = 0xFF18181B.toInt(),
                chipPressedBg = 0xFF2D2D32.toInt(),
                iconRippleBg = 0x22FFFFFF,
                popupBg = 0xFF26262B.toInt(),
                popupStroke = if (keyBorders) 0x30FFFFFF else 0x22FFFFFF,
                keyBorderColor = if (keyBorders) 0x2EFFFFFF else 0,
            )
        } else if (isDark) {
            KeyboardPalette(
                isDark = true,
                keyboardBg = 0xFF202124.toInt(),
                normalKeyBg = 0xFF3C4043.toInt(),
                normalKeyPressedBg = 0xFF52565A.toInt(),
                normalKeyShadow = 0xFF141517.toInt(),
                specialKeyBg = 0xFF303134.toInt(),
                specialKeyPressedBg = 0xFF434549.toInt(),
                specialKeyShadow = 0xFF141517.toInt(),
                mainText = 0xFFFFFFFF.toInt(),
                // Tuned for WCAG AA on the *pressed* key face (4.09 -> 4.77:1)
                // while staying a clear step below pure white primary text.
                secondaryText = 0xFFCCD0D4.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x29),
                aiTintPressedBg = withAlpha(aiAccent, 0x42),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x33),
                dividerColor = 0x2EFFFFFF,
                cardBg = 0xFF2A2B2F.toInt(),
                chipBg = 0xFF303134.toInt(),
                chipPressedBg = 0xFF434549.toInt(),
                iconRippleBg = 0x1FFFFFFF,
                popupBg = 0xFF484B50.toInt(),
                popupStroke = 0x33FFFFFF,
                keyBorderColor = if (keyBorders) 0x30FFFFFF else 0,
            )
        } else {
            KeyboardPalette(
                isDark = false,
                keyboardBg = 0xFFF0F1F5.toInt(),
                normalKeyBg = 0xFFFFFFFF.toInt(),
                normalKeyPressedBg = 0xFFE6E8EE.toInt(),
                normalKeyShadow = 0xFFC8CDD6.toInt(),
                specialKeyBg = 0xFFD9DCE3.toInt(),
                specialKeyPressedBg = 0xFFC6CBD5.toInt(),
                specialKeyShadow = 0xFFB0B6C2.toInt(),
                mainText = 0xFF202124.toInt(),
                // Tuned for WCAG AA on the grey special-key face (4.41 -> 5.25:1).
                secondaryText = 0xFF52585D.toInt(),
                aiAccent = aiAccent,
                aiAccentText = accentText,
                aiTintBg = withAlpha(aiAccent, 0x1F),
                aiTintPressedBg = withAlpha(aiAccent, 0x33),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.86f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x1F),
                dividerColor = 0x29202124,
                cardBg = 0xFFFFFFFF.toInt(),
                chipBg = 0xFFFFFFFF.toInt(),
                chipPressedBg = 0xFFE4E7EE.toInt(),
                iconRippleBg = 0x16202124,
                popupBg = 0xFFFFFFFF.toInt(),
                popupStroke = 0x2E202124,
                keyBorderColor = if (keyBorders) 0x2E202124 else 0,
            )
        }
    }

    fun roundedRect(color: Int, radiusPx: Float, strokeColor: Int = 0, strokeWidthPx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
            if (strokeColor != 0 && strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }

    /**
     * Keycap background with subtle bottom lip shadow (crisp in light mode, restrained in dark mode).
     */
    fun keyCapDrawable(
        fillColor: Int,
        shadowColor: Int,
        radiusPx: Float,
        shadowHeightPx: Int,
        borderColor: Int = 0,
        borderWidthPx: Int = 0,
    ): Drawable {
        val shadow = roundedRect(shadowColor, radiusPx)
        val face = roundedRect(fillColor, radiusPx, borderColor, borderWidthPx)
        return LayerDrawable(arrayOf(shadow, face)).apply {
            setLayerInset(0, 0, shadowHeightPx, 0, 0)
            setLayerInset(1, 0, 0, 0, shadowHeightPx)
        }
    }

    fun statefulRounded(
        normalColor: Int,
        pressedColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidthPx: Int = 0,
    ): Drawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            roundedRect(pressedColor, radiusPx, strokeColor, strokeWidthPx),
        )
        addState(
            intArrayOf(),
            roundedRect(normalColor, radiusPx, strokeColor, strokeWidthPx),
        )
    }

    /**
     * Like [statefulRounded], but with an extra `state_activated` layer so a
     * toggle (shift, language switch, active panel) can show a distinct, crisp
     * background while it is on. Purely additive: existing call sites that use
     * [statefulRounded] keep working unchanged.
     */
    fun statefulRoundedActivated(
        normalColor: Int,
        pressedColor: Int,
        activatedColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidthPx: Int = 0,
    ): Drawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_activated, android.R.attr.state_pressed),
            roundedRect(pressedColor, radiusPx, strokeColor, strokeWidthPx),
        )
        addState(
            intArrayOf(android.R.attr.state_activated),
            roundedRect(activatedColor, radiusPx, strokeColor, strokeWidthPx),
        )
        addState(
            intArrayOf(android.R.attr.state_pressed),
            roundedRect(pressedColor, radiusPx, strokeColor, strokeWidthPx),
        )
        addState(
            intArrayOf(),
            roundedRect(normalColor, radiusPx, strokeColor, strokeWidthPx),
        )
    }

    fun toolbarButtonBg(palette: KeyboardPalette, radiusPx: Float, tinted: Boolean = false): Drawable {
        val normal = if (tinted) palette.aiTintBg else Color.TRANSPARENT
        val pressed = if (tinted) palette.aiTintPressedBg else palette.iconRippleBg
        return statefulRounded(normal, pressed, radiusPx)
    }

    /**
     * Alpha (0..255) of the accent tint used for an *active* shift key. Kept
     * moderate on purpose: a heavier tint would drop the accent glyph below the
     * WCAG AA threshold against its own background.
     */
    private const val SHIFT_ACTIVE_TINT_DARK = 0x33
    private const val SHIFT_ACTIVE_TINT_LIGHT = 0x26
    private val SPECIAL_KEY_LIGHT = 0xFFD9DCE3.toInt()

    private val KEYBOARD_BG_LIGHT = 0xFFF0F1F5.toInt()

    /** The keyboard background a dark palette will use, by preset. */
    private fun keyboardBgFor(themePreset: String, amoled: Boolean): Int = when {
        amoled -> 0xFF000000.toInt()
        themePreset == "ocean" -> 0xFF0F172A.toInt()
        themePreset == "forest" -> 0xFF0C1A16.toInt()
        themePreset == "sunset" -> 0xFF1C1318.toInt()
        else -> 0xFF202124.toInt()
    }

    /** The special-key face colour a dark palette will use, by preset. */
    private fun specialKeyFor(themePreset: String, amoled: Boolean): Int = when {
        amoled -> 0xFF0F0F12.toInt()
        themePreset == "ocean" -> 0xFF172033.toInt()
        themePreset == "forest" -> 0xFF11231E.toInt()
        themePreset == "sunset" -> 0xFF24181F.toInt()
        else -> 0xFF303134.toInt()
    }

    /**
     * Composites [fg] (whose alpha carries the tint strength) over [bg] and
     * returns the resulting opaque colour.
     */
    fun blendWithAlpha(fg: Int, bg: Int): Int {
        val a = Color.alpha(fg) / 255f
        return mix(bg, fg, a)
    }

    /**
     * Returns [accent] pulled toward [text] until it reaches WCAG AA (4.5:1)
     * against every colour in [backgrounds]. Used to derive an accent that is
     * legible as *text or a glyph* — a raw accent tuned for fills often is not.
     */
    fun readableAccent(accent: Int, text: Int, backgrounds: IntArray): Int {
        fun passes(c: Int) = backgrounds.all { contrastRatio(c, it) >= MIN_STATUS_CONTRAST }
        if (passes(accent)) return accent
        var step = 0.06f
        var best = accent
        while (step <= 1f) {
            val candidate = mix(accent, text, step)
            best = candidate
            if (passes(candidate)) return candidate
            step += 0.06f
        }
        return best
    }

    // ------------------------------------------------------- status colours
    //
    // Success / warning / danger semantic tokens, mirrored from the Flutter
    // AppPalette (lib/core/theme/app_theme.dart) so the keyboard and the app
    // speak the same colour language. The raw tokens are tuned for app surfaces
    // and do NOT always reach WCAG AA on a keyboard key face — especially in
    // light mode, where warning-on-white is only 2.15:1 — so status text must
    // go through statusColor()/statusTint() below rather than being painted raw.

    const val STATUS_SUCCESS = 0xFF10B981.toInt()
    const val STATUS_WARNING = 0xFFF59E0B.toInt()
    const val STATUS_DANGER = 0xFFF43F5E.toInt()

    /** Minimum contrast ratio used for status text (WCAG AA, body size). */
    private const val MIN_STATUS_CONTRAST = 4.5

    /**
     * Readable status colour for [palette].
     *
     * Returns [base] (one of the STATUS_* tokens) when it already reaches
     * [MIN_STATUS_CONTRAST] against [background] — the default card/chip surface
     * — otherwise walks the colour toward the palette's text colour in small
     * steps until it does. Light mode therefore gets darkened greens/ambers/reds
     * (success 2.54:1 -> AA, warning 2.15:1 -> AA) while dark mode keeps the
     * vivid token unchanged.
     */
    fun statusColor(
        palette: KeyboardPalette,
        base: Int,
        background: Int = palette.cardBg,
    ): Int {
        if (contrastRatio(base, background) >= MIN_STATUS_CONTRAST) return base
        val target = palette.mainText
        var step = 0.08f
        var best = base
        while (step <= 1f) {
            val candidate = mix(base, target, step)
            best = candidate
            if (contrastRatio(candidate, background) >= MIN_STATUS_CONTRAST) return candidate
            step += 0.08f
        }
        return best
    }

    /** Readable success colour for [palette]. */
    fun successColor(palette: KeyboardPalette, background: Int = palette.cardBg): Int =
        statusColor(palette, STATUS_SUCCESS, background)

    /** Readable warning colour for [palette]. */
    fun warningColor(palette: KeyboardPalette, background: Int = palette.cardBg): Int =
        statusColor(palette, STATUS_WARNING, background)

    /** Readable danger colour for [palette]. */
    fun dangerColor(palette: KeyboardPalette, background: Int = palette.cardBg): Int =
        statusColor(palette, STATUS_DANGER, background)

    /**
     * Background tint for a status pill. Kept low-alpha so the readable
     * [statusColor] label painted on top of it keeps its contrast.
     */
    fun statusTint(palette: KeyboardPalette, base: Int): Int =
        withAlpha(base, if (palette.isDark) 0x33 else 0x1F)

    /** Straight-line RGB mix of [from] toward [to]; t in 0f..1f. */
    fun mix(from: Int, to: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * k).roundToInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * k).roundToInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * k).roundToInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * k).roundToInt()
        return Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    /** WCAG 2.1 relative luminance (sRGB, gamma corrected). */
    fun relativeLuminance(color: Int): Double {
        val r = linearize(Color.red(color))
        val g = linearize(Color.green(color))
        val b = linearize(Color.blue(color))
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** WCAG 2.1 contrast ratio between two opaque colours (1.0 .. 21.0). */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun linearize(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)

    private fun adjustBrightness(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).roundToInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).roundToInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun contrastOn(bg: Int): Int {
        val r = Color.red(bg) / 255.0
        val g = Color.green(bg) / 255.0
        val b = Color.blue(bg) / 255.0
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return if (luminance > 0.56) 0xFF1A1525.toInt() else 0xFFFFFFFF.toInt()
    }
}
