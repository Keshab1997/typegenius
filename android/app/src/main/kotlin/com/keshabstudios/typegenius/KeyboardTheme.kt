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
)

object KeyboardTheme {

    private const val DEFAULT_SETTINGS_ACCENT = 0xFF8B5CF6.toInt()

    fun palette(isDark: Boolean, configuredAccent: Int = DEFAULT_SETTINGS_ACCENT): KeyboardPalette {
        val aiAccent = if (configuredAccent == DEFAULT_SETTINGS_ACCENT) {
            if (isDark) 0xFFA78BFA.toInt() else 0xFF7C3AED.toInt()
        } else {
            configuredAccent
        }
        val enterBg = if (configuredAccent == DEFAULT_SETTINGS_ACCENT) {
            if (isDark) 0xFF7C3AED.toInt() else 0xFF7C3AED.toInt()
        } else {
            configuredAccent
        }
        val enterFg = contrastOn(enterBg)

        return if (isDark) {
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
                secondaryText = 0xFFBDC1C6.toInt(),
                aiAccent = aiAccent,
                aiTintBg = withAlpha(aiAccent, 0x29),
                aiTintPressedBg = withAlpha(aiAccent, 0x42),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.85f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x33),
                dividerColor = 0x24FFFFFF,
                cardBg = 0xFF2A2B2F.toInt(),
                chipBg = 0xFF303134.toInt(),
                chipPressedBg = 0xFF434549.toInt(),
                iconRippleBg = 0x1FFFFFFF,
                popupBg = 0xFF484B50.toInt(),
                popupStroke = 0x26FFFFFF,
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
                specialKeyShadow = 0xFFB8BEC9.toInt(),
                mainText = 0xFF202124.toInt(),
                secondaryText = 0xFF5F6368.toInt(),
                aiAccent = aiAccent,
                aiTintBg = withAlpha(aiAccent, 0x1F),
                aiTintPressedBg = withAlpha(aiAccent, 0x33),
                enterKeyBg = enterBg,
                enterKeyPressedBg = adjustBrightness(enterBg, 0.86f),
                enterIconColor = enterFg,
                shiftActiveBg = withAlpha(aiAccent, 0x26),
                dividerColor = 0x1F202124,
                cardBg = 0xFFFFFFFF.toInt(),
                chipBg = 0xFFFFFFFF.toInt(),
                chipPressedBg = 0xFFE4E7EE.toInt(),
                iconRippleBg = 0x16202124,
                popupBg = 0xFFFFFFFF.toInt(),
                popupStroke = 0x1F202124,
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
    ): Drawable {
        val shadow = roundedRect(shadowColor, radiusPx)
        val face = roundedRect(fillColor, radiusPx)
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

    fun toolbarButtonBg(palette: KeyboardPalette, radiusPx: Float, tinted: Boolean = false): Drawable {
        val normal = if (tinted) palette.aiTintBg else Color.TRANSPARENT
        val pressed = if (tinted) palette.aiTintPressedBg else palette.iconRippleBg
        return statefulRounded(normal, pressed, radiusPx)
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
