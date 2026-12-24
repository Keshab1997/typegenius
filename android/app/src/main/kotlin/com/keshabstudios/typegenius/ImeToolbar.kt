package com.keshabstudios.typegenius

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Top toolbar and suggestion strip views. */

/**
 * One toolbar action.
 *
 * The touch target is always at least 44dp wide where the strip height allows
 * (Android accessibility minimum) while the drawn pill stays visually compact,
 * so the strip keeps a light, Gboard-like look without sacrificing reach.
 */
internal fun TypeGeniusIME.iconButton(
    icon: Drawable,
    desc: String,
    sizeDp: Float = 36f,
    iconSizePx: Int = metrics.toolbarIconSizePx,
    tintedPill: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit,
): FrameLayout {
    // Visual pill: never taller than the strip, never smaller than 28dp.
    val maxBtnPx = (metrics.toolbarHeightPx - dp(6f)).coerceAtLeast(dp(28f))
    val visualPx = dp(sizeDp).coerceAtMost(maxBtnPx)
    // Touch target: at least 44dp wide, at least 44dp tall (clamped to strip).
    val touchW = max(visualPx, dp(TgMinTouchTargetDp))
    val touchH = max(visualPx, min(dp(TgMinTouchTargetDp), metrics.toolbarHeightPx))
    val clampedIconPx = iconSizePx
        .coerceAtMost((visualPx * 0.62f).roundToInt())
        .coerceAtLeast(1)
    val radiusPx = min(visualPx, touchH) / 2f

    val container = FrameLayout(this).apply {
        contentDescription = desc
        isClickable = true
        isFocusable = false
        isHapticFeedbackEnabled = false // haptics are driven by feedback()
        layoutParams = LinearLayout.LayoutParams(touchW, touchH)
        setOnClickListener {
            feedback(it)
            onClick()
        }
    }
    val bg = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = FrameLayout.LayoutParams(clampedIconPx, clampedIconPx, Gravity.CENTER)
    }
    val usePill = tintedPill || active
    container.background = when {
        // Active toggles get the full accent pill so "on" is unmistakable.
        active -> KeyboardTheme.statefulRounded(
            palette.shiftActiveBg,
            palette.aiTintPressedBg,
            radiusPx,
        )
        else -> KeyboardTheme.toolbarButtonBg(palette, radiusPx, tinted = usePill)
    }
    bg.setImageDrawable(icon)
    container.addView(bg)
    return container
}

private const val TgMinTouchTargetDp = 44f


internal fun TypeGeniusIME.rebuildToolbarStrip() {
    val root = rootView ?: return
    val old = toolbarStrip
    val strip = buildToolbarStrip()
    toolbarStrip = strip
    if (old != null) {
        val idx = root.indexOfChild(old)
        root.removeView(old)
        root.addView(strip, idx.coerceAtLeast(0))
    } else {
        root.addView(strip, 0)
    }
}


internal fun TypeGeniusIME.buildToolbarStrip(): FrameLayout {
    val strip = FrameLayout(this).apply {
        setBackgroundColor(palette.keyboardBg)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            metrics.toolbarHeightPx,
        )
        setPadding(metrics.contentLeftPx + dp(4f), 0, metrics.contentLeftPx + dp(4f), 0)
    }

    // Expanded toolbar state.
    // Left cluster  = AI Magic (accent pill), Spell check
    // Middle cluster = Emoji, Clipboard, More  (horizontally scrollable on
    //                  narrow / large-font screens so nothing is ever clipped)
    // Right cluster  = Mic, Collapse chevron   (always reachable, pinned)
    val expanded = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val aiBtn = iconButton(
        icon = KeyboardIcons.aiSparkle(palette.aiAccent),
        desc = "AI Magic",
        sizeDp = 36f,
        tintedPill = true,
    ) { openAiPanel() }
    aiBtn.alpha = if (sensitive) 0.35f else 1f
    aiToolbarIcon = aiBtn
    expanded.addView(aiBtn)
    expanded.addView(withMinTouchTarget(spellButton()))
    expanded.addView(toolbarDivider())

    val actionCluster = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val emojiBtn = iconButton(KeyboardIcons.emoji(palette.secondaryText), "Emoji") { openEmojiPanel() }
    emojiToolbarIcon = emojiBtn
    actionCluster.addView(emojiBtn)
    val clipBtn = iconButton(KeyboardIcons.clipboard(palette.secondaryText), "Clipboard") { openClipboardPanel() }
    clipboardToolbarIcon = clipBtn
    actionCluster.addView(clipBtn)
    val moreBtn = iconButton(KeyboardIcons.moreGrid(palette.secondaryText), "More options") { openMorePanel() }
    moreToolbarIcon = moreBtn
    actionCluster.addView(moreBtn)

    // Scrollable middle so every action keeps a >=44dp target even on a 320dp
    // wide screen; when everything fits, the row simply sits at the start and
    // the spacer below keeps Mic/collapse pinned to the end.
    val actionScroller = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        isFillViewport = false
        clipToPadding = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.MATCH_PARENT,
        )
        addView(actionCluster)
    }
    expanded.addView(actionScroller)

    val spacer = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
    }
    expanded.addView(spacer)

    expanded.addView(toolbarDivider())
    val micBtn = iconButton(KeyboardIcons.mic(palette.secondaryText), "Voice typing") { startVoice() }
    micBtn.alpha = if (sensitive) 0.35f else 1f
    expanded.addView(micBtn)
    expanded.addView(
        iconButton(
            icon = KeyboardIcons.chevronLeft(palette.secondaryText),
            desc = "Collapse toolbar",
            sizeDp = 32f,
            iconSizePx = dp(18f),
        ) {
            toolbarExpanded = false
            userPinnedExpanded = false
            syncToolbarMode(animate = true)
        },
    )
    toolbarActionsRow = expanded
    strip.addView(expanded)

    // Compact suggestion state: Left = AI Magic + Expand chevron; Center = 3 balanced suggestions; Right = Mic
    val suggestionRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        visibility = View.GONE
    }
    val aiCompact = iconButton(
        icon = KeyboardIcons.aiSparkle(palette.aiAccent),
        desc = "AI Magic",
        sizeDp = 34f,
        iconSizePx = dp(18f),
        tintedPill = true,
    ) { openAiPanel() }
    aiCompact.alpha = if (sensitive) 0.35f else 1f
    aiSuggestionIcon = aiCompact
    suggestionRow.addView(aiCompact)
    suggestionRow.addView(
        iconButton(
            icon = KeyboardIcons.chevronRight(palette.secondaryText),
            desc = "Expand toolbar",
            sizeDp = 28f,
            iconSizePx = dp(18f),
        ) {
            toolbarExpanded = true
            userPinnedExpanded = true
            syncToolbarMode(animate = true)
        },
    )
    suggestionRow.addView(toolbarDivider())

    val slots = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(4f)
            marginEnd = dp(4f)
        }
    }
    // Pre-allocate reusable suggestion views so typing never calls removeAllViews() or blinks.
    suggestionSlotViews.clear()
    suggestionDividers.clear()
    lastRenderedSensitive = null
    lastRenderedSlots = null

    // Password / incognito notice: a calm, centred status pill that reuses the
    // same card + divider tokens, so it is correct in every theme and preset.
    val notice = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        background = KeyboardTheme.roundedRect(
            palette.chipBg,
            dp(11f).toFloat(),
            palette.dividerColor,
            max(1, dp(1f)),
        )
        val padH = dp(10f)
        setPadding(padH, dp(4f), padH, dp(4f))
        isClickable = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            // Centre the pill inside the slots container.
            gravity = Gravity.CENTER
        }
    }
    notice.addView(
        ImageView(this).apply {
            setImageDrawable(KeyboardIcons.lock(palette.secondaryText))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(15f), dp(15f)).apply { marginEnd = dp(6f) }
        },
    )
    notice.addView(
        TextView(this).apply {
            text = "Password mode — AI & learning off"
            setTextColor(palette.secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = suggestionSecondaryFont
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        },
    )
    sensitiveNoticeView = notice
    slots.addView(notice)

    val rowViews = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    }
    for (i in 0 until 3) {
        val isCenter = (i == 1)
        val tv = TextView(this).apply {
            text = ""
            // Balanced 3-slot bar: the centre (primary) suggestion is a size
            // step up and carries the accent tint; neighbours stay calm.
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCenter) 15f else 13.5f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            // Vertical padding + MATCH_PARENT height gives each slot a full
            // >=44dp tall tap target inside the strip.
            setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
            setTextColor(if (isCenter) palette.mainText else palette.secondaryText)
            typeface = if (isCenter) suggestionPrimaryFont else suggestionSecondaryFont
            isClickable = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                val vMargin = dp(3f)
                topMargin = vMargin
                bottomMargin = vMargin
                marginStart = dp(1f)
                marginEnd = dp(1f)
            }
            setOnClickListener { view ->
                val chosen = text?.toString().orEmpty()
                if (chosen.isNotEmpty()) {
                    feedback(view)
                    replaceCurrentWord(chosen)
                }
            }
        }
        suggestionSlotViews.add(tv)
        rowViews.addView(tv)
        if (i < 2) {
            // Hairline vertical separator: 1dp wide, token colour, inset from
            // the strip edges so it reads as a separator, not a border.
            val div = View(this).apply {
                setBackgroundColor(palette.dividerColor)
                layoutParams = LinearLayout.LayoutParams(
                    max(1, dp(1f)),
                    (metrics.toolbarHeightPx * 0.46f).roundToInt().coerceIn(dp(14f), dp(22f)),
                ).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
            }
            suggestionDividers.add(div)
            rowViews.addView(div)
        }
    }
    suggestionRowViews = rowViews
    slots.addView(rowViews)

    suggestionSlotsContainer = slots
    suggestionRow.addView(slots)

    suggestionRow.addView(toolbarDivider())
    suggestionRow.addView(withMinTouchTarget(spellButton()))

    val micCompact = iconButton(
        icon = KeyboardIcons.mic(palette.secondaryText),
        desc = "Voice typing",
        sizeDp = 34f,
        iconSizePx = dp(18f),
    ) { startVoice() }
    micCompact.alpha = if (sensitive) 0.35f else 1f
    suggestionRow.addView(micCompact)

    suggestionBarRow = suggestionRow
    strip.addView(suggestionRow)

    return strip
}


internal fun TypeGeniusIME.syncToolbarMode(animate: Boolean) {
    val showSuggestions = !toolbarExpanded && (cfg.suggestions || sensitive)
    val expandedView = toolbarActionsRow ?: return
    val compactView = suggestionBarRow ?: return
    aiToolbarIcon?.alpha = if (sensitive) 0.35f else 1f
    aiSuggestionIcon?.alpha = if (sensitive) 0.35f else 1f

    val incoming = if (showSuggestions) compactView else expandedView
    val outgoing = if (showSuggestions) expandedView else compactView
    if (incoming.visibility == View.VISIBLE && outgoing.visibility != View.VISIBLE) return

    // Avoid alpha-to-zero flash when toggling toolbar state; keep transitions crisp and instant.
    outgoing.animate().cancel()
    incoming.animate().cancel()
    outgoing.visibility = View.GONE
    incoming.alpha = 1f
    incoming.translationX = 0f
    incoming.visibility = View.VISIBLE
    if (animate) {
        incoming.translationX = dp(if (showSuggestions) 4f else -4f).toFloat()
        incoming.animate().translationX(0f).setDuration(90L).start()
    }
}


/**
 * Wraps [content] in a container whose touch target is at least 44dp wide and
 * as tall as the strip allows, without changing how [content] looks. Used for
 * controls built elsewhere (e.g. [spellButton]) so every toolbar action meets
 * the accessibility minimum.
 */
internal fun TypeGeniusIME.withMinTouchTarget(content: View): FrameLayout {
    val lp = content.layoutParams
    val contentW = lp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT
    val contentH = lp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
    val measuredW = if (contentW > 0) contentW else dp(32f)
    val measuredH = if (contentH > 0) contentH else dp(32f)
    val touchW = max(measuredW, dp(TgMinTouchTargetDp))
    val touchH = max(measuredH, min(dp(TgMinTouchTargetDp), metrics.toolbarHeightPx))
    return FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(touchW, touchH)
        addView(
            content,
            FrameLayout.LayoutParams(
                if (contentW > 0) contentW else ViewGroup.LayoutParams.WRAP_CONTENT,
                if (contentH > 0) contentH else ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
    }
}


/**
 * Hairline separator between toolbar clusters. Uses the palette's divider token
 * so it stays correct in light, dark, AMOLED and every theme preset, and is
 * purely decorative (never intercepts touches, invisible to accessibility).
 */
internal fun TypeGeniusIME.toolbarDivider(): View = View(this).apply {
    setBackgroundColor(palette.dividerColor)
    isClickable = false
    isFocusable = false
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(
        max(1, dp(1f)),
        (metrics.toolbarHeightPx * 0.50f).roundToInt().coerceIn(dp(16f), dp(24f)),
    ).apply {
        val inset = dp(4f)
        marginStart = inset
        marginEnd = inset
        gravity = Gravity.CENTER_VERTICAL
    }
}


internal fun TypeGeniusIME.horizontalGap(widthDp: Float): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
}


internal fun TypeGeniusIME.verticalGap(heightPx: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
}
