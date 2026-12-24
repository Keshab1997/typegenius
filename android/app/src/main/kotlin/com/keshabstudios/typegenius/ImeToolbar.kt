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
import kotlin.math.roundToInt

/** Top toolbar and suggestion strip views. */

internal fun TypeGeniusIME.iconButton(
    icon: Drawable,
    desc: String,
    sizeDp: Float = 36f,
    iconSizePx: Int = metrics.toolbarIconSizePx,
    tintedPill: Boolean = false,
    onClick: () -> Unit,
): FrameLayout {
    val maxBtnPx = (metrics.toolbarHeightPx - dp(6f)).coerceAtLeast(dp(26f))
    val sizePx = dp(sizeDp).coerceAtMost(maxBtnPx)
    val clampedIconPx = iconSizePx.coerceAtMost((sizePx * 0.60f).roundToInt())
    val container = FrameLayout(this).apply {
        contentDescription = desc
        isClickable = true
        isFocusable = false
        background = KeyboardTheme.toolbarButtonBg(palette, sizePx / 2f, tinted = tintedPill)
        layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        setOnClickListener {
            feedback(it)
            onClick()
        }
    }
    val iv = ImageView(this).apply {
        setImageDrawable(icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = FrameLayout.LayoutParams(clampedIconPx, clampedIconPx, Gravity.CENTER)
    }
    container.addView(iv)
    return container
}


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

    // Expanded toolbar state: Left = AI Magic, Emoji, Clipboard, More; Right = Mic, Collapse chevron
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
    expanded.addView(horizontalGap(4f))
    expanded.addView(spellButton())
    expanded.addView(horizontalGap(4f))

    val emojiBtn = iconButton(KeyboardIcons.emoji(palette.secondaryText), "Emoji") { openEmojiPanel() }
    emojiToolbarIcon = emojiBtn
    expanded.addView(emojiBtn)
    expanded.addView(horizontalGap(4f))
    val clipBtn = iconButton(KeyboardIcons.clipboard(palette.secondaryText), "Clipboard") { openClipboardPanel() }
    clipboardToolbarIcon = clipBtn
    expanded.addView(clipBtn)
    expanded.addView(horizontalGap(4f))
    val moreBtn = iconButton(KeyboardIcons.moreGrid(palette.secondaryText), "More options") { openMorePanel() }
    moreToolbarIcon = moreBtn
    expanded.addView(moreBtn)

    val spacer = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
    }
    expanded.addView(spacer)

    val micBtn = iconButton(KeyboardIcons.mic(palette.secondaryText), "Voice typing") { startVoice() }
    micBtn.alpha = if (sensitive) 0.35f else 1f
    expanded.addView(micBtn)
    expanded.addView(horizontalGap(2f))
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
    suggestionRow.addView(horizontalGap(2f))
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

    val slots = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(2f)
            marginEnd = dp(2f)
        }
    }
    // Pre-allocate reusable suggestion views so typing never calls removeAllViews() or blinks.
    suggestionSlotViews.clear()
    suggestionDividers.clear()
    lastRenderedSensitive = null
    lastRenderedSlots = null

    val notice = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    }
    notice.addView(
        ImageView(this).apply {
            setImageDrawable(KeyboardIcons.lock(palette.secondaryText))
            layoutParams = LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginEnd = dp(5f) }
        },
    )
    notice.addView(
        TextView(this).apply {
            text = "Password mode — AI & learning off"
            setTextColor(palette.secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCenter) 14.5f else 13.5f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(6f), dp(5f), dp(6f), dp(5f))
            setTextColor(if (isCenter) palette.mainText else palette.secondaryText)
            typeface = if (isCenter) suggestionPrimaryFont else suggestionSecondaryFont
            isClickable = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                val vMargin = dp(4f)
                topMargin = vMargin
                bottomMargin = vMargin
                marginStart = dp(2f)
                marginEnd = dp(2f)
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
            val div = View(this).apply {
                setBackgroundColor(palette.dividerColor)
                layoutParams = LinearLayout.LayoutParams(max(1, dp(0.75f)), dp(18f))
            }
            suggestionDividers.add(div)
            rowViews.addView(div)
        }
    }
    suggestionRowViews = rowViews
    slots.addView(rowViews)

    suggestionSlotsContainer = slots
    suggestionRow.addView(slots)

    suggestionRow.addView(spellButton())
    suggestionRow.addView(horizontalGap(2f))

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


internal fun TypeGeniusIME.horizontalGap(widthDp: Float): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
}


internal fun TypeGeniusIME.verticalGap(heightPx: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
}
