package com.igram.app.chat

import android.graphics.Color

/**
 * Every value in this file was extracted from Telegram-iOS
 * (commit 4334a025cfdfcbf10ed5d98d5f07914797e7c19f) and cross-checked in the
 * 2026 spike. Units are iOS points == Android dp unless noted.
 * See SPEC.md in the repository root for provenance per constant.
 */
object IgTheme {

    // ---- Colors: DefaultDayPresentationTheme.swift ("Day Classic") ----
    val incomingBubble: Int = Color.parseColor("#ffffff")
    val outgoingBubble: Int = Color.parseColor("#e1ffc7")
    val bubbleStroke: Int = Color.argb(51, 0, 0, 0) // rgba(0,0,0,0.2)
    val incomingHighlight: Int = Color.parseColor("#d9f4ff")
    val outgoingHighlight: Int = Color.parseColor("#baff93")
    val textPrimary: Int = Color.parseColor("#000000")
    val metaIncoming: Int = Color.parseColor("#77828c")
    val metaOutgoing: Int = Color.argb(204, 0, 140, 9) // rgba(0,140,9,0.8)
    val checkColor: Int = Color.parseColor("#19c700")
    val accent: Int = Color.parseColor("#0088ff")
    val accentControlOutgoing: Int = Color.parseColor("#3fc33b")
    val navGlass: Int = Color.argb(230, 242, 242, 242) // rgba(242,242,242,0.9)
    val navSeparator: Int = Color.parseColor("#c8c7cc")
    val panelGlass: Int = Color.argb(230, 242, 242, 242)
    val panelSeparator: Int = Color.parseColor("#bec2c6")
    val fieldBg: Int = Color.argb(204, 255, 255, 255) // rgba(...,0.8)
    val fieldStroke: Int = Color.argb(26, 0, 0, 0) // rgba(0,0,0,0.1)
    val placeholder: Int = Color.argb(102, 0, 0, 0) // rgba(0,0,0,0.4)
    val inputIcon: Int = Color.argb(128, 0, 0, 0) // rgba(0,0,0,0.5)
    val datePillFill: Int = Color.argb(51, 0, 0, 0) // rgba(0,0,0,0.2)
    val onlineDot: Int = Color.parseColor("#4cc91f")
    val wallpaperColors: IntArray = intArrayOf(
        Color.parseColor("#dbddbb"),
        Color.parseColor("#6ba587"),
        Color.parseColor("#d5d88d"),
        Color.parseColor("#88b884")
    )

    // ---- Layout: ChatMessageItemCommon.swift (compact) ----
    const val bubbleEdgeInset: Float = 3f
    const val bubbleDefaultSpacing: Float = 2.33f // 2 + 1/3 (3x screen pixel)
    const val bubbleMergedSpacing: Float = 0f
    const val bubbleMinWidth: Float = 40f
    const val bubbleMinHeight: Float = 35f
    const val compactInset: Float = 36f // max bubble width = W - 36 (width <= 500)
    const val tailColumn: Float = 6f // bubble.contentInsets.left
    const val textInsetTop: Float = 6.33f // 6 + UIScreenPixel
    const val textInsetBottom: Float = 5.67f // 6 - UIScreenPixel
    const val textInsetSide: Float = 11f
    const val imageInset: Float = 2f
    const val dateHeaderHeight: Float = 34f
    const val timeGap: Float = 5f // gap between last-line text and trailing timestamp
    const val timeLineHeight: Float = 13.2f // extra bubble height when the time drops a line

    // ---- Bubble settings: PresentationChatBubbleSettings.default ----
    const val mainRadius: Float = 16f
    const val auxiliaryRadius: Float = 8f
    const val mediaRadius: Float = 15f
    const val mediaMergedRadius: Float = 7f

    // ---- Fonts (sizes in sp at runtime) ----
    const val messageTextSize: Float = 17f
    const val messageLineHeight: Float = 20.3f
    const val timeTextSize: Float = 11f
    const val quoteTextSize: Float = 13f
    const val datePillTextSize: Float = 13f
    const val navTitleSize: Float = 17f
    const val navSubtitleSize: Float = 13f
    const val inputTextSize: Float = 17f

    // ---- Merge rule: ChatMessageMergeFingerprint.swift ----
    const val mergeWindowMs: Long = 600_000L // 600 seconds, same author/chat/direction

    // ---- Input panel: ChatTextInputPanelNode.swift ----
    const val fieldMinHeight: Float = 35f
    const val panelMinHeight: Float = 44f
    const val controlButtonSize: Float = 40f
}
