package com.keshabstudios.typegenius

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin proportional layout engine for the native TypeGenius IME.
 *
 * Deliberately free of Android framework imports so layout geometry can be
 * verified directly on the JVM across screen widths, densities, orientations,
 * and Short / Normal / Tall height settings.
 */
enum class HeightPreset(val label: String, val factor: Float) {
    SHORT("Short", 0.88f),
    NORMAL("Normal", 1.00f),
    TALL("Tall", 1.15f);

    fun next(): HeightPreset = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromFactor(factor: Float): HeightPreset = when {
            factor <= 0.93f -> SHORT
            factor >= 1.08f -> TALL
            else -> NORMAL
        }
    }
}

enum class KeyStyle {
    LETTER,
    NUMBER,
    SPECIAL,
    SHIFT,
    SPACE,
    ENTER,
    PUNCT,
}

enum class KeyIcon {
    NONE,
    SHIFT,
    BACKSPACE,
    EMOJI,
    GLOBE,
    ENTER,
}

enum class KeyAction {
    CHAR,
    SHIFT,
    BACKSPACE,
    SYMBOLS_TOGGLE,
    SYMBOLS_PAGE_TOGGLE,
    EMOJI,
    LANGUAGE,
    SPACE,
    ENTER,
}

data class KeySpec(
    val id: String,
    val label: String,
    val action: KeyAction = KeyAction.CHAR,
    val style: KeyStyle = KeyStyle.LETTER,
    val icon: KeyIcon = KeyIcon.NONE,
    val weight: Float = 1.0f,
    val hint: String = "",
    val alternates: List<String> = emptyList(),
    val contentDescription: String = label,
    val subLabel: String = "",
)

data class KeyFrame(
    val spec: KeySpec,
    val leftPx: Int,
    val widthPx: Int,
    val topPx: Int,
    val heightPx: Int,
) {
    val rightPx: Int get() = leftPx + widthPx
    val bottomPx: Int get() = topPx + heightPx
}

data class KeyboardMetrics(
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val density: Float,
    val heightFactor: Float,
    val heightPreset: HeightPreset,
    val numberRow: Boolean,
    val isLandscape: Boolean,
    val contentLeftPx: Int,
    val contentWidthPx: Int,
    val sidePadPx: Int,
    val hGapPx: Int,
    val vGapPx: Int,
    val topPadPx: Int,
    val bottomPadPx: Int,
    val cornerRadiusPx: Int,
    val toolbarHeightPx: Int,
    val numberRowHeightPx: Int,
    val rowHeightPx: Int,
    val letterKeyWidthPx: Int,
    val letterTextSp: Float,
    val numberTextSp: Float,
    val specialTextSp: Float,
    val spaceLabelSp: Float,
    val hintTextSp: Float,
    val toolbarIconSizePx: Int,
    val keyIconSizePx: Int,
) {
    val keyAreaHeightPx: Int
        get() {
            val numBlock = if (numberRow) numberRowHeightPx + vGapPx else 0
            return topPadPx + numBlock + (4 * rowHeightPx) + (3 * vGapPx) + bottomPadPx
        }

    val totalHeightPx: Int
        get() = toolbarHeightPx + keyAreaHeightPx
}

data class RowLayout(
    val keys: List<KeyFrame>,
    val rowHeightPx: Int,
    val leftOffsetPx: Int,
    val rightOffsetPx: Int,
    val totalRowWidthPx: Int,
)

object KeyboardLayoutEngine {

    private const val MIN_FACTOR = 0.85f
    private const val MAX_FACTOR = 1.35f
    private const val MAX_PHONE_KEYBOARD_WIDTH_DP = 580f

    // Bottom row weights sum to 10.0 so proportions match the 10-column QWERTY grid.
    const val WEIGHT_MODE_KEY = 1.36f
    const val WEIGHT_SMALL_KEY = 0.86f
    const val WEIGHT_SPACE_KEY = 3.84f
    const val WEIGHT_ENTER_KEY = 1.36f

    // Standard top-row digit hints shown subtly when the number row is hidden.
    private val QWERTY_DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val BN_DIGITS = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
    private val HI_DIGITS = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०")

    // Language switcher choices shown on long-press of Globe / Space (Gboard-style).
    val LANG_SWITCHER_ITEMS = listOf("English", "বাংলা (Abc)", "বাংলা (কখ)", "हिन्दी (Abc)", "हिन्दी (कख)")

    private val SYMBOL_ALTS = mapOf(
        "$" to listOf("₹", "৳", "€", "£", "¥", "¢"),
        "₹" to listOf("৳", "$", "€", "£", "¥"),
        "-" to listOf("–", "—", "·", "•"),
        "+" to listOf("±"),
        "/" to listOf("\\"),
        "(" to listOf("[", "{", "<"),
        ")" to listOf("]", "}", ">"),
        "@" to listOf("%"),
        "#" to listOf("~"),
        "\"" to listOf("“", "”", "«", "»"),
        "'" to listOf("‘", "’"),
        "!" to listOf("¡"),
        "?" to listOf("¿"),
        "*" to listOf("†", "‡", "★"),
        "." to listOf(",", "?", "!", "@", "#", ":", "-", "'", "/"),
        "," to listOf(";", ":", "…"),
        "0" to listOf("°", "ⁿ"),
        "1" to listOf("¹", "½", "⅓"),
        "2" to listOf("²", "⅔"),
        "3" to listOf("³", "¾"),
        "%" to listOf("‰"),
        "=" to listOf("≠", "≈", "≤", "≥"),
    )

    private fun dpToPx(dp: Float, density: Float): Int =
        max(1, (dp * density).roundToInt())

    fun computeMetrics(
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        heightFactor: Float,
        numberRow: Boolean,
        isLandscape: Boolean = false,
        oneHandedMode: OneHandedMode = OneHandedMode.OFF,
    ): KeyboardMetrics {
        val safeDensity = density.coerceAtLeast(0.75f)
        val safeWidth = screenWidthPx.coerceAtLeast(dpToPx(240f, safeDensity))
        val safeHeight = screenHeightPx.coerceAtLeast(dpToPx(320f, safeDensity))
        val clampedFactor = heightFactor.coerceIn(MIN_FACTOR, MAX_FACTOR)
        val preset = HeightPreset.fromFactor(clampedFactor)

        val widthDp = safeWidth / safeDensity
        val heightDp = safeHeight / safeDensity

        // On wide tablets/foldables, gently cap keyboard span so letter keys stay thumb-sized.
        // One-handed mode narrows portrait span to ~82% anchored LEFT or RIGHT with room for dock controls.
        val maxContentDp = if (isLandscape) 720f else MAX_PHONE_KEYBOARD_WIDTH_DP
        val baseContentDp = min(widthDp, maxContentDp)
        val useOneHanded = !isLandscape && oneHandedMode != OneHandedMode.OFF && widthDp >= 320f
        val contentWidthDp = if (useOneHanded) (baseContentDp * 0.82f).coerceAtLeast(270f) else baseContentDp
        val contentWidthPx = (contentWidthDp * safeDensity).roundToInt().coerceAtMost(safeWidth)
        val contentLeftPx = when {
            useOneHanded && oneHandedMode == OneHandedMode.LEFT -> 0
            useOneHanded && oneHandedMode == OneHandedMode.RIGHT -> (safeWidth - contentWidthPx).coerceAtLeast(0)
            else -> (safeWidth - contentWidthPx) / 2
        }

        val sidePadDp = when {
            contentWidthDp <= 340f -> 2.5f
            contentWidthDp < 460f -> 3.5f
            else -> 6.0f
        }
        val hGapDp = when {
            contentWidthDp <= 340f -> 3.0f
            contentWidthDp < 400f -> 4.0f
            contentWidthDp < 480f -> 5.0f
            else -> 6.0f
        }

        val sidePadPx = dpToPx(sidePadDp, safeDensity)
        val hGapPx = dpToPx(hGapDp, safeDensity)
        val cornerRadiusPx = dpToPx(
            when {
                contentWidthDp < 350f -> 5.5f
                else -> 6.5f
            },
            safeDensity,
        )

        // Base vertical dimensions (Gboard proportions). Every vertical slice scales
        // proportionally with heightFactor so Short / Normal / Tall affects the whole keyboard.
        val baseToolbarDp: Float
        val baseNumRowDp: Float
        val baseRowDp: Float
        val baseVGapDp: Float
        val baseTopPadDp: Float
        val baseBotPadDp: Float
        if (isLandscape) {
            baseToolbarDp = 36f
            baseNumRowDp = 30f
            baseRowDp = 38f
            baseVGapDp = 5f
            baseTopPadDp = 4f
            baseBotPadDp = 6f
        } else if (numberRow) {
            baseToolbarDp = 42f
            baseNumRowDp = 36f
            baseRowDp = 45f
            baseVGapDp = 7f
            baseTopPadDp = 5f
            baseBotPadDp = 9f
        } else {
            baseToolbarDp = 42f
            baseNumRowDp = 0f
            baseRowDp = 46f
            baseVGapDp = 7.5f
            baseTopPadDp = 6f
            baseBotPadDp = 9f
        }

        val rawTotalDp = (baseToolbarDp + baseTopPadDp +
            (if (numberRow) baseNumRowDp + baseVGapDp else 0f) +
            4f * baseRowDp + 3f * baseVGapDp + baseBotPadDp) * clampedFactor

        // Keep keyboard comfortable on shorter phones / split screen / landscape.
        val maxFraction = if (isLandscape) 0.52f else 0.44f
        val maxAllowedDp = heightDp * maxFraction
        val effectiveScale = if (rawTotalDp > maxAllowedDp && rawTotalDp > 0f) {
            clampedFactor * (maxAllowedDp / rawTotalDp)
        } else {
            clampedFactor
        }.coerceAtLeast(0.70f)

        val toolbarHeightPx = dpToPx(baseToolbarDp * effectiveScale, safeDensity)
        val numberRowHeightPx = if (numberRow) dpToPx(baseNumRowDp * effectiveScale, safeDensity) else 0
        val rowHeightPx = dpToPx(baseRowDp * effectiveScale, safeDensity)
        val vGapPx = dpToPx((baseVGapDp * effectiveScale).coerceIn(4f, 11f), safeDensity)
        val topPadPx = dpToPx((baseTopPadDp * effectiveScale).coerceIn(3f, 10f), safeDensity)
        val bottomPadPx = dpToPx((baseBotPadDp * effectiveScale).coerceIn(5f, 14f), safeDensity)

        val innerWidthPx = (contentWidthPx - 2 * sidePadPx).coerceAtLeast(100)
        val letterKeyWidthPx = ((innerWidthPx - 9 * hGapPx) / 10f).roundToInt().coerceAtLeast(1)

        // Typography scales softly with screen width and height so glyphs never crowd small keys.
        val widthFactor = (contentWidthDp / 393f).coerceIn(0.86f, 1.12f)
        val letterTextSp = (21.5f * widthFactor).coerceIn(18.5f, 24f)
        val numberTextSp = (16.5f * widthFactor).coerceIn(14.5f, 18.5f)
        val specialTextSp = (13.5f * widthFactor).coerceIn(12f, 15.5f)
        val spaceLabelSp = (12.5f * widthFactor).coerceIn(11f, 14f)
        val hintTextSp = (10f * widthFactor).coerceIn(8.5f, 11f)

        val toolbarIconSizePx = dpToPx((20f * effectiveScale.coerceIn(0.88f, 1.08f)), safeDensity)
        val keyIconSizePx = dpToPx((21f * effectiveScale.coerceIn(0.86f, 1.10f) * widthFactor.coerceIn(0.92f, 1.06f)), safeDensity)

        return KeyboardMetrics(
            screenWidthPx = safeWidth,
            screenHeightPx = safeHeight,
            density = safeDensity,
            heightFactor = clampedFactor,
            heightPreset = preset,
            numberRow = numberRow,
            isLandscape = isLandscape,
            contentLeftPx = contentLeftPx,
            contentWidthPx = contentWidthPx,
            sidePadPx = sidePadPx,
            hGapPx = hGapPx,
            vGapPx = vGapPx,
            topPadPx = topPadPx,
            bottomPadPx = bottomPadPx,
            cornerRadiusPx = cornerRadiusPx,
            toolbarHeightPx = toolbarHeightPx,
            numberRowHeightPx = numberRowHeightPx,
            rowHeightPx = rowHeightPx,
            letterKeyWidthPx = letterKeyWidthPx,
            letterTextSp = letterTextSp,
            numberTextSp = numberTextSp,
            specialTextSp = specialTextSp,
            spaceLabelSp = spaceLabelSp,
            hintTextSp = hintTextSp,
            toolbarIconSizePx = toolbarIconSizePx,
            keyIconSizePx = keyIconSizePx,
        )
    }

    /**
     * Distributes `totalAvailablePx` exactly across `weights` using largest-remainder
     * rounding so total sum == `totalAvailablePx` and equal-weight items differ by at most 1px.
     */
    fun distributeExact(weights: FloatArray, totalAvailablePx: Int): IntArray {
        val count = weights.size
        if (count == 0) return IntArray(0)
        val sumWeights = weights.sum().toDouble()
        val exact = DoubleArray(count) { i -> totalAvailablePx * (weights[i] / sumWeights) }
        val result = IntArray(count) { i -> exact[i].toInt() }
        var remainder = totalAvailablePx - result.sum()
        if (remainder > 0) {
            val order = (0 until count).sortedByDescending { exact[it] - result[it] }
            var idx = 0
            while (remainder > 0) {
                result[order[idx % count]]++
                remainder--
                idx++
            }
        }
        return result
    }

    /**
     * Computes exact frames for a full 10-column row (QWERTY row 1, number row,
     * symbol row 1 & 2, or weighted bottom row).
     * Guaranteed: leftOffsetPx + sum(widths) + gaps + rightOffsetPx == contentWidthPx.
     */
    fun layoutWeightedRow(
        specs: List<KeySpec>,
        metrics: KeyboardMetrics,
        rowHeightPx: Int,
        topPx: Int = 0,
    ): RowLayout {
        val gapsPx = (specs.size - 1).coerceAtLeast(0) * metrics.hGapPx
        val availablePx = (metrics.contentWidthPx - 2 * metrics.sidePadPx - gapsPx).coerceAtLeast(specs.size)
        val weights = FloatArray(specs.size) { specs[it].weight }
        val widths = distributeExact(weights, availablePx)
        val frames = ArrayList<KeyFrame>(specs.size)
        var x = metrics.sidePadPx
        for (i in specs.indices) {
            frames.add(KeyFrame(specs[i], x, widths[i], topPx, rowHeightPx))
            x += widths[i] + metrics.hGapPx
        }
        return RowLayout(
            keys = frames,
            rowHeightPx = rowHeightPx,
            leftOffsetPx = metrics.sidePadPx,
            rightOffsetPx = metrics.sidePadPx,
            totalRowWidthPx = metrics.contentWidthPx,
        )
    }

    /**
     * Computes exact frames for the staggered 9-key home row (A–L) where every key
     * has the EXACT SAME width as the 10-key QWERTY row above it, centered symmetrically.
     */
    fun layoutCenteredLetterRow(
        specs: List<KeySpec>,
        metrics: KeyboardMetrics,
        rowHeightPx: Int,
        topPx: Int = 0,
    ): RowLayout {
        val innerWidthPx = metrics.contentWidthPx - 2 * metrics.sidePadPx
        val keyW = metrics.letterKeyWidthPx
        val gapsPx = (specs.size - 1).coerceAtLeast(0) * metrics.hGapPx
        val keysTotalPx = specs.size * keyW + gapsPx
        val extraPx = (innerWidthPx - keysTotalPx).coerceAtLeast(0)
        val insetLeft = extraPx / 2
        val insetRight = extraPx - insetLeft

        val frames = ArrayList<KeyFrame>(specs.size)
        var x = metrics.sidePadPx + insetLeft
        for (spec in specs) {
            frames.add(KeyFrame(spec, x, keyW, topPx, rowHeightPx))
            x += keyW + metrics.hGapPx
        }
        return RowLayout(
            keys = frames,
            rowHeightPx = rowHeightPx,
            leftOffsetPx = metrics.sidePadPx + insetLeft,
            rightOffsetPx = metrics.sidePadPx + insetRight,
            totalRowWidthPx = metrics.contentWidthPx,
        )
    }

    /**
     * Computes exact frames for Row 3 (Shift / symbol-switch + 7 center keys + Backspace).
     * Every center letter/symbol key has the exact same width as Row 1 (`letterKeyWidthPx`);
     * the leftover width splits symmetrically between the left and right modifier keys.
     */
    fun layoutModifierRow(
        leftMod: KeySpec,
        middleSpecs: List<KeySpec>,
        rightMod: KeySpec,
        metrics: KeyboardMetrics,
        rowHeightPx: Int,
        topPx: Int = 0,
    ): RowLayout {
        val innerWidthPx = metrics.contentWidthPx - 2 * metrics.sidePadPx
        val keyW = metrics.letterKeyWidthPx
        val totalKeys = middleSpecs.size + 2
        val totalGapsPx = (totalKeys - 1) * metrics.hGapPx
        val middleTotalPx = middleSpecs.size * keyW
        val modTotalPx = (innerWidthPx - totalGapsPx - middleTotalPx).coerceAtLeast(2 * keyW)
        val leftW = modTotalPx / 2
        val rightW = modTotalPx - leftW

        val frames = ArrayList<KeyFrame>(totalKeys)
        var x = metrics.sidePadPx
        frames.add(KeyFrame(leftMod, x, leftW, topPx, rowHeightPx))
        x += leftW + metrics.hGapPx
        for (spec in middleSpecs) {
            frames.add(KeyFrame(spec, x, keyW, topPx, rowHeightPx))
            x += keyW + metrics.hGapPx
        }
        frames.add(KeyFrame(rightMod, x, rightW, topPx, rowHeightPx))
        return RowLayout(
            keys = frames,
            rowHeightPx = rowHeightPx,
            leftOffsetPx = metrics.sidePadPx,
            rightOffsetPx = metrics.sidePadPx,
            totalRowWidthPx = metrics.contentWidthPx,
        )
    }

    // --------------------------------------------------------- row builders

    fun numberRowSpecs(languageCode: String = "en"): List<KeySpec> =
        "1234567890".mapIndexed { idx, ch ->
            val s = ch.toString()
            val localDigit = when (languageCode) {
                "bn" -> BN_DIGITS[idx]
                "hi" -> HI_DIGITS[idx]
                else -> ""
            }
            val alts = if (localDigit.isNotEmpty()) {
                listOf(localDigit) + SYMBOL_ALTS[s].orEmpty()
            } else {
                SYMBOL_ALTS[s].orEmpty()
            }
            KeySpec(
                id = "num_$s",
                label = s,
                style = KeyStyle.NUMBER,
                hint = localDigit,
                alternates = alts,
                contentDescription = s,
            )
        }

    // ----------------------------- Native Hindi (direct Devanagari keys)

    private fun hiKey(id: String, label: String, alts: List<String> = emptyList(), hint: String = ""): KeySpec =
        KeySpec(
            id = "hi_$id",
            label = label,
            style = KeyStyle.LETTER,
            hint = hint,
            alternates = alts,
            contentDescription = label,
        )

    fun hiNativeRow1Specs(upper: Boolean, showDigitHints: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "ा" to listOf("आ", "अ"),
                "ि" to listOf("इ", "ी"),
                "ी" to listOf("ई"),
                "ु" to listOf("उ", "ू"),
                "ू" to listOf("ऊ", "ऋ", "ृ"),
                "े" to listOf("ए", "ै"),
                "ो" to listOf("ओ", "ौ"),
                "प" to listOf("फ", "प्र"),
                "र" to listOf("ड़", "ढ़", "्र"),
                "क" to listOf("ख", "क्ष", "क़"),
            )
        } else {
            listOf(
                "अ" to listOf("आ"),
                "आ" to listOf("ा"),
                "इ" to listOf("ई"),
                "ई" to listOf("ी"),
                "उ" to listOf("ऊ"),
                "ऊ" to listOf("ू"),
                "ए" to listOf("ऐ"),
                "ऐ" to listOf("ै"),
                "ओ" to listOf("औ"),
                "औ" to listOf("ौ"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            val digit = QWERTY_DIGITS[idx]
            val mergedAlts = if (showDigitHints) listOf(digit, HI_DIGITS[idx]) + alts else alts
            hiKey("r1_${if (upper) "u" else "l"}_$idx", label, mergedAlts, if (showDigitHints) digit else "")
        }
    }

    fun hiNativeRow2Specs(upper: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "्" to listOf("ँ", "ं", "ः", "ॐ"),
                "ब" to listOf("भ", "व"),
                "ह" to listOf("ः"),
                "ग" to listOf("घ", "ग़"),
                "द" to listOf("ध", "द्ध"),
                "ज" to listOf("झ", "ज्ञ", "ज़"),
                "त" to listOf("थ", "त्र"),
                "न" to listOf("ण", "ङ", "ञ"),
                "म" to listOf("ं", "ँ"),
            )
        } else {
            listOf(
                "फ" to listOf("फ़", "प"),
                "भ" to listOf("ब"),
                "घ" to listOf("ग"),
                "ध" to listOf("द"),
                "झ" to listOf("ज्ञ"),
                "थ" to listOf("त्र"),
                "ख" to listOf("ख़", "क्ष"),
                "छ" to listOf("च"),
                "ठ" to listOf("ट"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            hiKey("r2_${if (upper) "u" else "l"}_$idx", label, alts)
        }
    }

    fun hiNativeRow3MiddleSpecs(upper: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "ल" to listOf("व", "ळ"),
                "स" to listOf("श", "ष", "श्र"),
                "च" to listOf("छ"),
                "ट" to listOf("ठ", "ड", "ढ"),
                "य" to listOf("व", "़"),
                "व" to listOf("य"),
                "ं" to listOf("ँ", "ः", "ऋ", "ृ"),
            )
        } else {
            listOf(
                "ड" to listOf("ड़"),
                "ढ" to listOf("ढ़"),
                "ण" to listOf("ङ", "ञ"),
                "श" to listOf("श्र"),
                "ष" to listOf("क्ष"),
                "ऋ" to listOf("ृ"),
                "ः" to listOf("₹", "ॐ"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            hiKey("r3_${if (upper) "u" else "l"}_$idx", label, alts)
        }
    }

    // ----------------------------- Native Bengali (direct Bangla keys)

    private fun bnKey(id: String, label: String, alts: List<String> = emptyList(), hint: String = ""): KeySpec =
        KeySpec(
            id = "bn_$id",
            label = label,
            style = KeyStyle.LETTER,
            hint = hint,
            alternates = alts,
            contentDescription = label,
        )

    fun bnNativeRow1Specs(upper: Boolean, showDigitHints: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "া" to listOf("আ", "অ"),
                "ি" to listOf("ই", "ী"),
                "ী" to listOf("ঈ"),
                "ু" to listOf("উ", "ূ"),
                "ূ" to listOf("ঊ", "ঋ", "ৃ"),
                "ে" to listOf("এ", "ৈ"),
                "ো" to listOf("ও", "ৌ"),
                "প" to listOf("ফ", "প্র"),
                "র" to listOf("ড়", "ঢ়", "্র", "র্"),
                "ক" to listOf("খ", "ক্ষ", "ক্ত"),
            )
        } else {
            listOf(
                "অ" to listOf("আ"),
                "আ" to listOf("া"),
                "ই" to listOf("ঈ"),
                "ঈ" to listOf("ী"),
                "উ" to listOf("ঊ"),
                "ঊ" to listOf("ূ"),
                "এ" to listOf("ঐ"),
                "ঐ" to listOf("ৈ"),
                "ও" to listOf("ঔ"),
                "ঔ" to listOf("ৌ"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            val digit = QWERTY_DIGITS[idx]
            val bnDigit = BN_DIGITS[idx]
            val mergedAlts = if (showDigitHints) listOf(digit, bnDigit) + alts else alts
            bnKey(
                id = "r1_${if (upper) "u" else "l"}_$idx",
                label = label,
                alts = mergedAlts,
                hint = if (showDigitHints) digit else "",
            )
        }
    }

    fun bnNativeRow2Specs(upper: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "্" to listOf("ঁ", "ং", "ঃ", "ৎ"),
                "ব" to listOf("ভ", "্ব"),
                "হ" to listOf("ঃ"),
                "গ" to listOf("ঘ"),
                "দ" to listOf("ধ", "দ্ধ"),
                "জ" to listOf("ঝ", "জ্ঞ"),
                "ত" to listOf("থ", "ৎ", "ত্র"),
                "ন" to listOf("ণ", "ঙ", "ঞ", "ন্ত"),
                "ম" to listOf("ং", "ঁ"),
            )
        } else {
            listOf(
                "ফ" to listOf("প"),
                "ভ" to listOf("ভ্র"),
                "ঘ" to listOf("গ"),
                "ধ" to listOf("দ্ধ"),
                "ঝ" to listOf("জ্ঞ"),
                "থ" to listOf("ত্র", "স্থ"),
                "খ" to listOf("ক্ষ"),
                "ছ" to listOf("চ্চ", "চ্ছ"),
                "ঠ" to listOf("ট"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            bnKey(id = "r2_${if (upper) "u" else "l"}_$idx", label = label, alts = alts)
        }
    }

    fun bnNativeRow3MiddleSpecs(upper: Boolean): List<KeySpec> {
        val raw: List<Pair<String, List<String>>> = if (!upper) {
            listOf(
                "ল" to listOf("ড়", "ঢ়"),
                "স" to listOf("শ", "ষ", "স্ত", "স্থ"),
                "চ" to listOf("ছ"),
                "ট" to listOf("ঠ", "ড", "ঢ"),
                "য" to listOf("য়", "্য"),
                "ং" to listOf("ঃ", "ঙ", "ঞ"),
                "ঁ" to listOf("ৎ", "ঋ", "ৃ"),
            )
        } else {
            listOf(
                "ড" to listOf("ড়"),
                "ঢ" to listOf("ঢ়"),
                "ণ" to listOf("ঙ", "ঞ"),
                "শ" to listOf("শ্র"),
                "ষ" to listOf("ক্ষ"),
                "ৎ" to listOf("ঋ", "ৃ"),
                "ঃ" to listOf("য়", "৳"),
            )
        }
        return raw.mapIndexed { idx, (label, alts) ->
            bnKey(id = "r3_${if (upper) "u" else "l"}_$idx", label = label, alts = alts)
        }
    }

    fun letterRow1Specs(upper: Boolean, showDigitHints: Boolean, languageCode: String = "en"): List<KeySpec> =
        "qwertyuiop".mapIndexed { idx, ch ->
            val label = if (upper) ch.uppercase() else ch.toString()
            val digit = QWERTY_DIGITS[idx]
            val alts = if (showDigitHints) {
                if (languageCode == "bn") listOf(digit, BN_DIGITS[idx]) else listOf(digit)
            } else {
                emptyList()
            }
            KeySpec(
                id = "ltr_$ch",
                label = label,
                style = KeyStyle.LETTER,
                hint = if (showDigitHints) digit else "",
                alternates = alts,
                contentDescription = label,
            )
        }

    fun letterRow2Specs(upper: Boolean): List<KeySpec> =
        "asdfghjkl".map { ch ->
            val label = if (upper) ch.uppercase() else ch.toString()
            KeySpec(id = "ltr_$ch", label = label, style = KeyStyle.LETTER, contentDescription = label)
        }

    fun letterRow3MiddleSpecs(upper: Boolean): List<KeySpec> =
        "zxcvbnm".map { ch ->
            val label = if (upper) ch.uppercase() else ch.toString()
            KeySpec(id = "ltr_$ch", label = label, style = KeyStyle.LETTER, contentDescription = label)
        }

    fun shiftKeySpec(active: Boolean, capsLock: Boolean): KeySpec = KeySpec(
        id = "shift",
        label = "",
        action = KeyAction.SHIFT,
        style = KeyStyle.SHIFT,
        icon = KeyIcon.SHIFT,
        contentDescription = when {
            capsLock -> "Caps lock on"
            active -> "Shift on"
            else -> "Shift"
        },
    )

    fun backspaceKeySpec(): KeySpec = KeySpec(
        id = "backspace",
        label = "",
        action = KeyAction.BACKSPACE,
        style = KeyStyle.SPECIAL,
        icon = KeyIcon.BACKSPACE,
        contentDescription = "Backspace",
    )

    fun symbolPage1Rows(): Triple<List<KeySpec>, List<KeySpec>, Pair<KeySpec, List<KeySpec>>> {
        val row1 = numberRowSpecs().map { it.copy(style = KeyStyle.LETTER) }
        val row2 = listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/").map { s ->
            KeySpec(
                id = "sym1_$s",
                label = s,
                style = KeyStyle.LETTER,
                alternates = SYMBOL_ALTS[s].orEmpty(),
                contentDescription = s,
            )
        }
        val leftMod = KeySpec(
            id = "sym_page_2",
            label = "=\\<",
            action = KeyAction.SYMBOLS_PAGE_TOGGLE,
            style = KeyStyle.SPECIAL,
            contentDescription = "More symbols",
        )
        val row3Mid = listOf("*", "\"", "'", ":", ";", "!", "?").map { s ->
            KeySpec(
                id = "sym1_$s",
                label = s,
                style = KeyStyle.LETTER,
                alternates = SYMBOL_ALTS[s].orEmpty(),
                contentDescription = s,
            )
        }
        return Triple(row1, row2, leftMod to row3Mid)
    }

    fun symbolPage2Rows(): Triple<List<KeySpec>, List<KeySpec>, Pair<KeySpec, List<KeySpec>>> {
        val row1 = listOf("~", "`", "|", "•", "^", "°", "=", "÷", "×", "%").map { s ->
            KeySpec(
                id = "sym2_$s",
                label = s,
                style = KeyStyle.LETTER,
                alternates = SYMBOL_ALTS[s].orEmpty(),
                contentDescription = s,
            )
        }
        val row2 = listOf("₹", "£", "€", "¥", "{", "}", "\\", "<", ">", "©").map { s ->
            KeySpec(
                id = "sym2_$s",
                label = s,
                style = KeyStyle.LETTER,
                alternates = SYMBOL_ALTS[s].orEmpty(),
                contentDescription = s,
            )
        }
        val leftMod = KeySpec(
            id = "sym_page_1",
            label = "?123",
            action = KeyAction.SYMBOLS_PAGE_TOGGLE,
            style = KeyStyle.SPECIAL,
            contentDescription = "Basic symbols",
        )
        val row3Mid = listOf("[", "]", "®", "™", "±", "≈", "✓").map { s ->
            KeySpec(
                id = "sym2_$s",
                label = s,
                style = KeyStyle.LETTER,
                alternates = SYMBOL_ALTS[s].orEmpty(),
                contentDescription = s,
            )
        }
        return Triple(row1, row2, leftMod to row3Mid)
    }

    fun bottomRowSpecs(
        symbolsMode: Boolean,
        languageName: String,
        languageCode: String = "en",
        bnNative: Boolean = false,
        hiNative: Boolean = false,
        adaptiveSpaceBoost: Float = 0f,
    ): List<KeySpec> = listOf(
        KeySpec(
            id = "mode_toggle",
            label = when {
                symbolsMode && bnNative -> "কখ"
                symbolsMode && hiNative -> "कख"
                symbolsMode -> "ABC"
                bnNative -> "?১২৩"
                hiNative -> "?१२३"
                else -> "?123"
            },
            action = KeyAction.SYMBOLS_TOGGLE,
            style = KeyStyle.SPECIAL,
            weight = WEIGHT_MODE_KEY,
            contentDescription = if (symbolsMode) "Letters" else "Symbols and numbers",
        ),
        KeySpec(
            id = "comma",
            label = ",",
            action = KeyAction.CHAR,
            style = KeyStyle.PUNCT,
            weight = WEIGHT_SMALL_KEY,
            alternates = when (languageCode) {
                "bn" -> listOf("।", ";", ":", "…", "৳")
                "hi" -> listOf("।", ";", ":", "…", "₹")
                else -> SYMBOL_ALTS[","].orEmpty()
            },
            contentDescription = "Comma",
        ),
        KeySpec(
            id = "emoji",
            label = "",
            action = KeyAction.EMOJI,
            style = KeyStyle.SPECIAL,
            icon = KeyIcon.EMOJI,
            weight = WEIGHT_SMALL_KEY,
            contentDescription = "Emoji",
        ),
        KeySpec(
            id = "language",
            label = "",
            action = KeyAction.LANGUAGE,
            style = KeyStyle.SPECIAL,
            icon = KeyIcon.GLOBE,
            weight = WEIGHT_SMALL_KEY,
            alternates = LANG_SWITCHER_ITEMS,
            contentDescription = "Switch language",
        ),
        KeySpec(
            id = "space",
            label = languageName,
            action = KeyAction.SPACE,
            style = KeyStyle.SPACE,
            weight = WEIGHT_SPACE_KEY + adaptiveSpaceBoost.coerceIn(0f, 0.16f),
            alternates = LANG_SWITCHER_ITEMS,
            contentDescription = "Space, $languageName",
        ),
        KeySpec(
            id = "period",
            label = if (bnNative || hiNative) "।" else ".",
            action = KeyAction.CHAR,
            style = KeyStyle.PUNCT,
            weight = WEIGHT_SMALL_KEY,
            alternates = when {
                bnNative -> listOf(".", ",", "?", "!", "৳", "₹", "@", "#")
                hiNative -> listOf(".", ",", "?", "!", "₹", "@", "#")
                languageCode == "bn" || languageCode == "hi" -> listOf("।") + SYMBOL_ALTS["."].orEmpty()
                else -> SYMBOL_ALTS["."].orEmpty()
            },
            contentDescription = if (bnNative || hiNative) "Dari" else "Period",
        ),
        KeySpec(
            id = "enter",
            label = "",
            action = KeyAction.ENTER,
            style = KeyStyle.ENTER,
            icon = KeyIcon.ENTER,
            weight = WEIGHT_ENTER_KEY,
            contentDescription = "Enter",
        ),
    )

    /** Builds the complete positioned keyboard rows for rendering and geometry tests. */
    fun buildKeyboardRows(
        metrics: KeyboardMetrics,
        upper: Boolean = false,
        capsLock: Boolean = false,
        symbols: Boolean = false,
        symbolPage: Int = 1,
        languageName: String = "English",
        languageCode: String = "en",
        bnNative: Boolean = false,
        hiNative: Boolean = false,
        adaptiveSpaceBoost: Float = 0f,
    ): List<RowLayout> {
        val rows = ArrayList<RowLayout>(5)
        var y = metrics.topPadPx
        val useBnNative = !symbols && languageCode == "bn" && bnNative
        val useHiNative = !symbols && languageCode == "hi" && hiNative
        if (!symbols) {
            if (metrics.numberRow) {
                rows.add(layoutWeightedRow(numberRowSpecs(languageCode), metrics, metrics.numberRowHeightPx, y))
                y += metrics.numberRowHeightPx + metrics.vGapPx
            }
            when {
                useBnNative -> {
                    rows.add(layoutWeightedRow(bnNativeRow1Specs(upper, showDigitHints = !metrics.numberRow), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutCenteredLetterRow(bnNativeRow2Specs(upper), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutModifierRow(shiftKeySpec(active = upper, capsLock = capsLock), bnNativeRow3MiddleSpecs(upper), backspaceKeySpec(), metrics, metrics.rowHeightPx, y))
                }
                useHiNative -> {
                    rows.add(layoutWeightedRow(hiNativeRow1Specs(upper, showDigitHints = !metrics.numberRow), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutCenteredLetterRow(hiNativeRow2Specs(upper), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutModifierRow(shiftKeySpec(active = upper, capsLock = capsLock), hiNativeRow3MiddleSpecs(upper), backspaceKeySpec(), metrics, metrics.rowHeightPx, y))
                }
                else -> {
                    rows.add(layoutWeightedRow(letterRow1Specs(upper, showDigitHints = !metrics.numberRow, languageCode = languageCode), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutCenteredLetterRow(letterRow2Specs(upper), metrics, metrics.rowHeightPx, y))
                    y += metrics.rowHeightPx + metrics.vGapPx
                    rows.add(layoutModifierRow(shiftKeySpec(active = upper, capsLock = capsLock), letterRow3MiddleSpecs(upper), backspaceKeySpec(), metrics, metrics.rowHeightPx, y))
                }
            }
            y += metrics.rowHeightPx + metrics.vGapPx
        } else {
            val (row1, row2, row3Pair) = if (symbolPage == 2) symbolPage2Rows() else symbolPage1Rows()
            val totalAvail = metrics.keyAreaHeightPx - metrics.topPadPx - metrics.bottomPadPx - 3 * metrics.vGapPx
            val evenRowH = max(1, totalAvail / 4)
            val lastSymH = max(1, totalAvail - 3 * evenRowH)
            rows.add(layoutWeightedRow(row1, metrics, evenRowH, y))
            y += evenRowH + metrics.vGapPx
            rows.add(layoutWeightedRow(row2, metrics, evenRowH, y))
            y += evenRowH + metrics.vGapPx
            rows.add(layoutModifierRow(row3Pair.first, row3Pair.second, backspaceKeySpec(), metrics, evenRowH, y))
            y += evenRowH + metrics.vGapPx
            rows.add(
                layoutWeightedRow(
                    bottomRowSpecs(
                        symbolsMode = true,
                        languageName = languageName,
                        languageCode = languageCode,
                        bnNative = languageCode == "bn" && bnNative,
                        hiNative = languageCode == "hi" && hiNative,
                        adaptiveSpaceBoost = adaptiveSpaceBoost,
                    ),
                    metrics,
                    lastSymH,
                    y,
                ),
            )
            return rows
        }
        rows.add(
            layoutWeightedRow(
                bottomRowSpecs(
                    symbolsMode = false,
                    languageName = languageName,
                    languageCode = languageCode,
                    bnNative = useBnNative,
                    hiNative = useHiNative,
                    adaptiveSpaceBoost = adaptiveSpaceBoost,
                ),
                metrics,
                metrics.rowHeightPx,
                y,
            ),
        )
        return rows
    }

    /** Clean calculator-style 4x4 numpad for numeric, OTP, phone & datetime input fields. */
    fun buildNumpadRows(metrics: KeyboardMetrics, phoneMode: Boolean = false): List<RowLayout> {
        val totalAvail = metrics.keyAreaHeightPx - metrics.topPadPx - metrics.bottomPadPx - 3 * metrics.vGapPx
        val rowH = max(1, totalAvail / 4)
        val lastH = max(1, totalAvail - 3 * rowH)
        var y = metrics.topPadPx
        val out = ArrayList<RowLayout>(4)

        fun numKey(label: String, style: KeyStyle = KeyStyle.NUMBER, action: KeyAction = KeyAction.CHAR, icon: KeyIcon = KeyIcon.NONE, alts: List<String> = emptyList()) =
            KeySpec(
                id = "np_${label.ifEmpty { action.name }}",
                label = label,
                action = action,
                style = style,
                icon = icon,
                alternates = alts,
                weight = if (style == KeyStyle.NUMBER) 1.2f else 0.9f,
                contentDescription = label.ifEmpty { action.name },
            )

        val rowsSpec = if (phoneMode) {
            listOf(
                listOf(numKey("1"), numKey("2"), numKey("3"), numKey("-", KeyStyle.SPECIAL)),
                listOf(numKey("4"), numKey("5"), numKey("6"), numKey("+", KeyStyle.SPECIAL, alts = listOf("(", ")"))),
                listOf(numKey("7"), numKey("8"), numKey("9"), numKey("", KeyStyle.SPECIAL, KeyAction.BACKSPACE, KeyIcon.BACKSPACE)),
                listOf(numKey("*", KeyStyle.SPECIAL, alts = listOf(",", ";")), numKey("0", alts = listOf("+")), numKey("#", KeyStyle.SPECIAL), numKey("", KeyStyle.ENTER, KeyAction.ENTER, KeyIcon.ENTER)),
            )
        } else {
            listOf(
                listOf(numKey("1"), numKey("2"), numKey("3"), numKey("-", KeyStyle.SPECIAL)),
                listOf(numKey("4"), numKey("5"), numKey("6"), numKey(" ", KeyStyle.SPECIAL, KeyAction.SPACE)),
                listOf(numKey("7"), numKey("8"), numKey("9"), numKey("", KeyStyle.SPECIAL, KeyAction.BACKSPACE, KeyIcon.BACKSPACE)),
                listOf(numKey(".", KeyStyle.SPECIAL, alts = listOf(",")), numKey("0"), numKey("=", KeyStyle.SPECIAL, alts = listOf("+", "*", "/")), numKey("", KeyStyle.ENTER, KeyAction.ENTER, KeyIcon.ENTER)),
            )
        }

        for ((idx, specs) in rowsSpec.withIndex()) {
            val h = if (idx == 3) lastH else rowH
            out.add(layoutWeightedRow(specs, metrics, h, y))
            y += h + metrics.vGapPx
        }
        return out
    }
}
