package com.igram.app.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Native chat list: custom-drawn bubbles (BubbleImages), iOS layout metrics,
 * and a bug-compatible port of UIScrollView's scroll physics (Physics.kt).
 * All internal coordinates are dp; the canvas is scaled by density in onDraw,
 * and text is laid out in dp space with StaticLayout.
 */
class ChatListView(context: Context) : View(context) {

    interface Listener {
        fun onReplyRequested(message: ChatMessage)
    }

    var listener: Listener? = null

    private val density: Float = resources.displayMetrics.density
    private val fontScale: Float = resources.displayMetrics.scaledDensity / density

    private fun dp(v: Float): Float = v * density
    private fun sp(v: Float): Float = v * fontScale // dp-space size for an sp value

    // ------------------------------------------------------------------ paints
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = IgTheme.textPrimary
        textSize = sp(IgTheme.messageTextSize)
        typeface = try {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
    }
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(IgTheme.timeTextSize)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val checkPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(IgTheme.timeTextSize)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val quoteAuthorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = IgTheme.accent
        textSize = sp(IgTheme.quoteTextSize)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val quoteTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 0, 0, 0)
        textSize = sp(IgTheme.quoteTextSize)
    }
    private val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = sp(IgTheme.datePillTextSize)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val durationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(12f)
    }
    private val emojiPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(16f)
    }
    private val countPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val miscPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // ------------------------------------------------------------------ state
    val messages: MutableList<ChatMessage> = createFixtures()

    private class Pill(val emojiKey: String, val rect: RectF)
    private class LaidOut(val msg: ChatMessage, val merge: MergeState) {
        var bubbleX = 0f
        var bubbleY = 0f
        var bubbleW = 0f
        var bubbleH = 0f
        var padL = 11f
        var padR = 17f
        var textLayout: StaticLayout? = null
        // ChatMessageTextBubbleContentNode: bottom neighbor exists (reactions footer)
        // -> bottomInset = bubbleInsets.bottom - 3; no neighbor -> bubbleInsets.bottom.
        var bottomInset: Float = IgTheme.textInsetBottom
        var quoteHeight = 0f
        var metaBelow = false
        var lastLine = 0
        var lastLineEnd = 0f
        var metaWidth = 0f
        val pills = mutableListOf<Pill>()
    }

    private val laidOut = mutableListOf<LaidOut>()
    private var contentHeightDp = 0f
    private var lastTranslateY = 0f

    private val axis = ScrollAxis()
    private val decision = ReleaseDecision()

    private var menuMsgId: String? = null
    private var menuPopup: PopupWindow? = null

    // animations / playback
    private val insertStartMs = HashMap<String, Long>()
    private var playingId: String? = null
    private var playStartMs = 0L
    private var burstMsgId: String? = null
    private var burstCx = 0f
    private var burstCy = 0f
    private var burstStartMs = 0L

    // offset animation (scroll-to-bottom / send)
    private var animFrom = 0f
    private var animTo = 0f
    private var animStartMs = 0L
    private var animDurMs = 0L
    private var offsetAnimActive = false

    // swipe-to-reply return animation
    private var swipeAnimId: String? = null
    private var swipeAnimFrom = 0f
    private var swipeAnimStartMs = 0L

    // ------------------------------------------------------------------ public API
    fun isAtBottom(): Boolean = axis.offset < 24f

    fun scrollToBottom(animated: Boolean) {
        if (!animated) {
            axis.settleNow()
            axis.offset = 0f
            invalidate()
            return
        }
        animateOffsetTo(0f, (300f + axis.offset * 0.55f).coerceAtMost(620f))
    }

    fun addMessage(message: ChatMessage) {
        val wasAtBottom = isAtBottom()
        val oldContentH = contentHeightDp
        messages.add(message)
        insertStartMs[message.id] = SystemClock.uptimeMillis()
        relayout()
        if (wasAtBottom) {
            val growth = contentHeightDp - oldContentH
            if (growth > 0f) {
                axis.offset = min(growth, axis.max)
                animateOffsetTo(0f, 340f)
            }
        } else {
            axis.offset = (axis.offset + (contentHeightDp - oldContentH)).coerceIn(0f, axis.max)
        }
        invalidate()
        ensureLoop()
    }

    fun addIncoming(message: ChatMessage) = addMessage(message)

    fun removeMessage(id: String) {
        val idx = messages.indexOfFirst { it.id == id }
        if (idx < 0) return
        val oldContentH = contentHeightDp
        messages.removeAt(idx)
        closeMenu()
        refreshLayoutKeepingAnchor(oldContentH)
    }

    fun toggleReaction(id: String, emojiKey: String) {
        val msg = messages.firstOrNull { it.id == id } ?: return
        val oldContentH = contentHeightDp
        val existing = msg.reactions.firstOrNull { it.emojiKey == emojiKey }
        if (existing != null) {
            if (existing.mine) {
                existing.count -= 1
                existing.mine = false
            } else {
                existing.count += 1
                existing.mine = true
            }
            if (existing.count <= 0) msg.reactions.remove(existing)
        } else {
            msg.reactions.add(Reaction(emojiKey, 1, mine = true))
        }
        refreshLayoutKeepingAnchor(oldContentH)
        try {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (e: Exception) {
        }
    }

    /** Recompute layout after a message's fields changed (e.g. status tick). */
    fun refreshLayout() {
        refreshLayoutKeepingAnchor(contentHeightDp)
    }

    fun closeMenu() {
        menuMsgId = null
        try {
            menuPopup?.dismiss()
        } catch (e: Exception) {
        }
        menuPopup = null
        invalidate()
    }

    // ------------------------------------------------------------------ layout
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        axis.range = if (density > 0) h / density else h.toFloat()
        relayout()
    }

    private fun viewportHeightDp(): Float = if (density > 0) height / density else 0f

    private fun currentTranslateY(): Float = viewportHeightDp() - contentHeightDp + axis.offset

    private fun mergeStates(): Map<String, MergeState> {
        val out = HashMap<String, MergeState>()
        fun joins(a: ChatMessage?, b: ChatMessage?): Boolean =
            a != null && b != null && a.side == b.side && a.isVoice == b.isVoice &&
                abs(b.timeMs - a.timeMs) < IgTheme.mergeWindowMs
        for (i in messages.indices) {
            val m = messages[i]
            val top = joins(messages.getOrNull(i - 1), m)
            val bottom = joins(m, messages.getOrNull(i + 1))
            out[m.id] = when {
                top && bottom -> MergeState.MIDDLE
                top -> MergeState.LAST
                bottom -> MergeState.FIRST
                else -> MergeState.SINGLE
            }
        }
        return out
    }

    private fun buildTextLayout(text: String, widthDp: Float): StaticLayout {
        val w = widthDp.toInt().coerceAtLeast(1)
        return StaticLayout.Builder.obtain(text, 0, text.length, textPaint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, IgTheme.messageLineHeight / IgTheme.messageTextSize)
            .setIncludePad(false)
            .build()
    }

    private fun metaWidthOf(msg: ChatMessage, timeStr: String): Float {
        var w = timePaint.measureText(timeStr)
        if (msg.side == Side.OUT) {
            w += when (msg.status) {
                SendStatus.SENDING -> 15f
                SendStatus.SENT -> checkPaint.measureText("\u2713") + 3f
                SendStatus.READ -> checkPaint.measureText("\u2713\u2713") - 3f
            }
        }
        return w
    }

    private fun relayout() {
        val wDp = if (density > 0 && width > 0) width / density else return
        val merges = mergeStates()
        laidOut.clear()
        var y = 6f + IgTheme.dateHeaderHeight
        for ((index, msg) in messages.withIndex()) {
            val merge = merges[msg.id] ?: MergeState.SINGLE
            val item = LaidOut(msg, merge)
            val joinedTop = merge == MergeState.FIRST || merge == MergeState.MIDDLE || merge == MergeState.LAST
            y += if (index == 0 || !joinedTop) IgTheme.bubbleDefaultSpacing else 0f

            when {
                msg.isPhoto -> {
                    item.bubbleW = msg.photoWidthDp + 2f * IgTheme.imageInset
                    item.bubbleH = msg.photoHeightDp + 2f * IgTheme.imageInset
                    item.padL = IgTheme.imageInset
                    item.padR = IgTheme.imageInset
                }
                msg.isVoice -> {
                    item.bubbleW = 224f
                    item.bubbleH = 44f
                    if (msg.side == Side.IN) {
                        item.padL = 17f
                        item.padR = 7f
                    } else {
                        item.padL = 7f
                        item.padR = 17f
                    }
                }
                else -> layoutTextBubble(item, msg, wDp)
            }

            item.bubbleW = maxOf(item.bubbleW, IgTheme.bubbleMinWidth)
            item.bubbleH = maxOf(item.bubbleH, IgTheme.bubbleMinHeight)
            item.bubbleX = if (msg.side == Side.IN) IgTheme.bubbleEdgeInset else wDp - IgTheme.bubbleEdgeInset - item.bubbleW
            item.bubbleY = y

            // reaction pills (footer row under the bubble;
            // ChatMessageReactionsFooterContentNode: itemSpacing 6, topInset 0, bottomInset 2,
            // plus the 4pt neighbor gap above the footer)
            val reactionsH = if (msg.reactions.isEmpty()) 0f else 31f
            layoutPills(item)
            y += item.bubbleH + reactionsH
            laidOut.add(item)
        }
        contentHeightDp = y + 12f
        axis.range = viewportHeightDp()
        axis.setBounds(0f, maxOf(0f, contentHeightDp - viewportHeightDp()))
        axis.offset = axis.offset.coerceIn(axis.min, axis.max)
    }

    private fun layoutTextBubble(item: LaidOut, msg: ChatMessage, wDp: Float) {
        val text = msg.text ?: ""
        val padL = if (msg.side == Side.IN) 17f else 11f
        val padR = if (msg.side == Side.IN) 11f else 17f
        item.padL = padL
        item.padR = padR
        item.quoteHeight = if (msg.hasQuote) 38f else 0f
        val maxBubbleW = maxOf(wDp - IgTheme.compactInset, 80f)
        val textMaxW = maxOf(maxBubbleW - padL - padR, 40f)
        val layout = buildTextLayout(text, textMaxW)
        item.textLayout = layout

        var maxLineW = 0f
        for (line in 0 until layout.lineCount) {
            val lw = layout.getLineRight(line) - layout.getLineLeft(line)
            if (lw > maxLineW) maxLineW = lw
        }
        val last = maxOf(0, layout.lineCount - 1)
        item.lastLine = last
        item.lastLineEnd = layout.getLineRight(last)
        item.metaWidth = metaWidthOf(msg, formatTime(msg.timeMs))
        val fits = item.lastLineEnd + IgTheme.timeGap + item.metaWidth <= textMaxW + 0.5f
        item.metaBelow = !fits
        val contentW = if (fits) {
            maxOf(maxLineW, item.lastLineEnd + IgTheme.timeGap + item.metaWidth)
        } else {
            maxLineW
        }
        item.bubbleW = contentW + padL + padR
        item.bottomInset = if (msg.reactions.isNotEmpty()) IgTheme.textInsetBottom - 3f else IgTheme.textInsetBottom
        item.bubbleH = IgTheme.textInsetTop + item.quoteHeight + layout.height.toFloat() +
            item.bottomInset + (if (item.metaBelow) IgTheme.timeLineHeight else 0f)
    }

    private fun pillWidthOf(reaction: Reaction): Float {
        val glyphW = emojiPaint.measureText(EmojiGlyphs.glyph(reaction.emojiKey))
        val countW = countPaint.measureText(reaction.count.toString())
        return 7f + glyphW + 4f + countW + 9f
    }

    private fun layoutPills(item: LaidOut) {
        item.pills.clear()
        if (item.msg.reactions.isEmpty()) return
        val pillY = item.bubbleY + item.bubbleH + 4f
        if (item.msg.side == Side.IN) {
            var x = item.bubbleX
            for (r in item.msg.reactions) {
                val pw = pillWidthOf(r)
                item.pills.add(Pill(r.emojiKey, RectF(x, pillY, x + pw, pillY + 25f)))
                x += pw + 6f
            }
        } else {
            var right = item.bubbleX + item.bubbleW
            for (r in item.msg.reactions) {
                val pw = pillWidthOf(r)
                item.pills.add(Pill(r.emojiKey, RectF(right - pw, pillY, right, pillY + 25f)))
                right -= pw + 6f
            }
        }
    }

    private fun refreshLayoutKeepingAnchor(oldContentH: Float) {
        val atBottom = isAtBottom()
        relayout()
        if (!atBottom) {
            axis.offset = (axis.offset + (contentHeightDp - oldContentH)).coerceIn(0f, axis.max)
        }
        invalidate()
    }

    // ------------------------------------------------------------------ drawing
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val wDp = width / density
        val hDp = height / density
        if (wDp <= 0f || hDp <= 0f) return
        canvas.save()
        canvas.scale(density, density)
        drawWallpaper(canvas, wDp, hDp)

        val ty = currentTranslateY()
        lastTranslateY = ty
        canvas.save()
        canvas.translate(0f, ty)
        drawDatePill(canvas, wDp / 2f, 6f + IgTheme.dateHeaderHeight / 2f, 1f)
        for (item in laidOut) {
            drawMessage(canvas, item)
        }
        canvas.restore()

        // pinned date: appears once the header scrolls under the top edge
        val headerBottomViewport = ty + 6f + IgTheme.dateHeaderHeight
        val pinnedAlpha = ((12f - headerBottomViewport) / 12f).coerceIn(0f, 1f)
        if (pinnedAlpha > 0f) {
            drawDatePill(canvas, wDp / 2f, 6f + 12.5f, pinnedAlpha)
        }
        canvas.restore()
    }

    private fun drawWallpaper(canvas: Canvas, wDp: Float, hDp: Float) {
        val colors = IgTheme.wallpaperColors
        val grad = LinearGradient(
            0f, 0f, wDp * 0.55f, hDp, colors, null, Shader.TileMode.CLAMP
        )
        fillPaint.shader = grad
        fillPaint.color = Color.WHITE
        canvas.drawRect(0f, 0f, wDp, hDp, fillPaint)
        fillPaint.shader = null

        // Hand-built stand-in for the server-side doodle pattern (asset not in the iOS repo).
        strokePaint.color = Color.argb(38, 255, 255, 255)
        strokePaint.strokeWidth = 1.6f
        strokePaint.style = Paint.Style.STROKE
        var seed = 7
        fun rnd(): Float {
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            return (seed % 1000) / 1000f
        }
        val step = 150f
        var row = 0
        var gy = -40f
        while (gy < hDp + 80f) {
            var gx = -40f + (row % 2) * 70f
            while (gx < wDp + 80f) {
                val t = rnd()
                val s = 10f + rnd() * 10f
                when ((t * 4).toInt()) {
                    0 -> canvas.drawCircle(gx, gy, s * 0.7f, strokePaint)
                    1 -> {
                        val p = Path()
                        p.moveTo(gx - s, gy + s * 0.4f)
                        p.lineTo(gx, gy - s * 0.8f)
                        p.lineTo(gx + s, gy + s * 0.4f)
                        p.lineTo(gx - s, gy + s * 0.4f)
                        canvas.drawPath(p, strokePaint)
                    }
                    2 -> canvas.drawRect(gx - s * 0.6f, gy - s * 0.6f, gx + s * 0.6f, gy + s * 0.6f, strokePaint)
                    else -> drawTinyStar(canvas, gx, gy, s, strokePaint)
                }
                gx += step
            }
            gy += step * 0.82f
            row++
        }
    }

    private fun drawTinyStar(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val p = Path()
        for (i in 0 until 10) {
            val ang = (i * Math.PI / 5.0 - Math.PI / 2.0).toFloat()
            val rad = if (i % 2 == 0) s else s * 0.45f
            val x = cx + kotlin.math.cos(ang) * rad
            val y = cy + kotlin.math.sin(ang) * rad
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        canvas.drawPath(p, paint)
    }

    private fun drawDatePill(canvas: Canvas, cx: Float, cy: Float, alpha: Float) {
        if (alpha <= 0f) return
        val text = "Today"
        val tw = datePaint.measureText(text)
        val pillW = tw + 20f
        val pillH = 25f
        fillPaint.color = IgTheme.datePillFill
        fillPaint.alpha = (255f * alpha).toInt()
        val rect = RectF(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, fillPaint)
        fillPaint.alpha = 255
        val fm = datePaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f + 1f
        val oldAlpha = datePaint.alpha
        datePaint.alpha = (255f * alpha).toInt()
        canvas.drawText(text, cx - tw / 2f, baseline, datePaint)
        datePaint.alpha = oldAlpha
    }

    private fun insertProgress(id: String): Float {
        val start = insertStartMs[id] ?: return 1f
        val p = (SystemClock.uptimeMillis() - start) / 340f
        return p.coerceIn(0f, 1f)
    }

    private fun drawMessage(canvas: Canvas, item: LaidOut) {
        val msg = item.msg
        var bx = item.bubbleX
        val by = item.bubbleY

        // active swipe / swipe-return offset
        var swipeDx = 0f
        if (swipeMsgId == msg.id) swipeDx = swipeOffsetDp
        if (swipeAnimId == msg.id) {
            val t = ((SystemClock.uptimeMillis() - swipeAnimStartMs) / 320f).coerceIn(0f, 1f)
            swipeDx = swipeAnimFrom * (1f - Curves.system(t))
        }
        bx += swipeDx

        canvas.save()
        // insertion pop: scale from the tail's bottom corner (iOS send animation)
        val p = insertProgress(msg.id)
        if (p < 1f) {
            val s = 0.86f + 0.14f * Curves.system(p)
            val ox = if (msg.side == Side.IN) bx else bx + item.bubbleW
            val oy = by + item.bubbleH
            canvas.translate(ox, oy)
            canvas.scale(s, s)
            canvas.translate(-ox, -oy)
        }

        val highlighted = menuMsgId == msg.id
        val fill = when {
            highlighted && msg.side == Side.OUT -> IgTheme.outgoingHighlight
            highlighted -> IgTheme.incomingHighlight
            msg.side == Side.OUT -> IgTheme.outgoingBubble
            else -> IgTheme.incomingBubble
        }
        val radii = BubbleImages.radiiFor(item.merge, msg.isPhoto)
        canvas.save()
        canvas.translate(bx - 1f, by - 1f)
        BubbleImages.draw(canvas, item.bubbleW, item.bubbleH, radii, msg.side == Side.IN, fill, IgTheme.bubbleStroke, density)
        canvas.restore()

        when {
            msg.isPhoto -> drawPhotoContent(canvas, item, bx, by)
            msg.isVoice -> drawVoiceContent(canvas, item, bx, by)
            else -> drawTextContent(canvas, item, bx, by)
        }

        if (burstMsgId == msg.id) {
            drawBurst(canvas, item)
        }
        canvas.restore()

        drawReactions(canvas, item, bx)
        if (swipeDx != 0f || swipeMsgId == msg.id) {
            drawSwipeIcon(canvas, item, bx, by, swipeDx)
        }
    }

    private fun drawTextContent(canvas: Canvas, item: LaidOut, bx: Float, by: Float) {
        val msg = item.msg
        var cy = by + IgTheme.textInsetTop
        val layout = item.textLayout

        if (msg.hasQuote) {
            val qx = bx + item.padL
            fillPaint.color = IgTheme.accent
            canvas.drawRoundRect(RectF(qx, cy + 1f, qx + 2f, cy + 33f), 1f, 1f, fillPaint)
            val author = msg.quoteAuthor ?: ""
            canvas.drawText(author, qx + 8f, cy + 13f, quoteAuthorPaint)
            val quoteText = ellipsize(msg.quoteText ?: "", quoteTextPaint, item.bubbleW - item.padL - item.padR - 10f)
            canvas.drawText(quoteText, qx + 8f, cy + 29f, quoteTextPaint)
            cy += item.quoteHeight
        }

        if (layout != null) {
            canvas.save()
            canvas.translate(bx + item.padL, cy)
            layout.draw(canvas)
            canvas.restore()
        }
        drawTimestamp(canvas, item, bx, by, cy)
    }

    private fun drawTimestamp(canvas: Canvas, item: LaidOut, bx: Float, by: Float, textTop: Float) {
        val msg = item.msg
        val timeStr = formatTime(msg.timeMs)
        timePaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        val layout = item.textLayout ?: return
        if (!item.metaBelow) {
            val baseline = textTop + layout.getLineBaseline(item.lastLine) + 1f
            var tx = bx + item.padL + item.lastLineEnd + IgTheme.timeGap
            canvas.drawText(timeStr, tx, baseline, timePaint)
            tx += timePaint.measureText(timeStr) + 3f
            drawStatus(canvas, msg, tx, baseline)
        } else {
            var tx = bx + item.bubbleW - item.padR - item.metaWidth
            val baseline = by + item.bubbleH - item.bottomInset - 1f
            canvas.drawText(timeStr, tx, baseline, timePaint)
            tx += timePaint.measureText(timeStr) + 3f
            drawStatus(canvas, msg, tx, baseline)
        }
    }

    private fun drawStatus(canvas: Canvas, msg: ChatMessage, xLeft: Float, baseline: Float) {
        if (msg.side != Side.OUT) return
        when (msg.status) {
            SendStatus.SENDING -> {
                strokePaint.color = IgTheme.metaOutgoing
                strokePaint.strokeWidth = 1.2f
                strokePaint.style = Paint.Style.STROKE
                val cx = xLeft + 5.5f
                val cy = baseline - 4.5f
                canvas.drawCircle(cx, cy, 5.5f, strokePaint)
                canvas.drawLine(cx, cy, cx, cy - 3.5f, strokePaint)
                canvas.drawLine(cx, cy, cx + 3f, cy + 1.5f, strokePaint)
            }
            SendStatus.SENT, SendStatus.READ -> {
                checkPaint.color = IgTheme.checkColor
                val glyph = if (msg.status == SendStatus.READ) "\u2713\u2713" else "\u2713"
                canvas.drawText(glyph, xLeft, baseline, checkPaint)
            }
        }
    }

    private fun drawPhotoContent(canvas: Canvas, item: LaidOut, bx: Float, by: Float) {
        val bitmap = photoBitmap ?: run {
            photoBitmap = BitmapFactory.decodeResource(resources, com.igram.app.R.drawable.photo)
            photoBitmap
        } ?: return
        val radii = BubbleImages.radiiFor(item.merge, media = true)
        val dst = RectF(
            bx + IgTheme.imageInset, by + IgTheme.imageInset,
            bx + item.bubbleW - IgTheme.imageInset, by + item.bubbleH - IgTheme.imageInset
        )
        canvas.save()
        canvas.clipPath(roundedRectPathFor(dst, radii))
        // center-crop
        val scale = maxOf(dst.width() / bitmap.width, dst.height() / bitmap.height)
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val left = dst.left - (dw - dst.width()) / 2f
        val top = dst.top - (dh - dst.height()) / 2f
        miscPaint.color = Color.WHITE
        canvas.drawBitmap(bitmap, null, RectF(left, top, left + dw, top + dh), miscPaint)
        canvas.restore()

        // media timestamp (white, bottom-right)
        val msg = item.msg
        val timeStr = formatTime(msg.timeMs)
        timePaint.color = Color.WHITE
        timePaint.setShadowLayer(3f, 0f, 0f, Color.argb(115, 0, 0, 0))
        var tx = bx + item.bubbleW - 6f - item.metaWidth
        val baseline = by + item.bubbleH - 8f
        canvas.drawText(timeStr, tx, baseline, timePaint)
        tx += timePaint.measureText(timeStr) + 3f
        if (msg.side == Side.OUT) {
            checkPaint.color = Color.WHITE
            val glyph = if (msg.status == SendStatus.READ) "\u2713\u2713" else if (msg.status == SendStatus.SENT) "\u2713" else ""
            if (glyph.isNotEmpty()) canvas.drawText(glyph, tx, baseline, checkPaint)
        }
        timePaint.clearShadowLayer()
    }

    private var photoBitmap: android.graphics.Bitmap? = null

    private fun roundedRectPathFor(rect: RectF, r: BubbleImages.Radii): Path {
        val p = Path()
        val w = rect.width()
        val h = rect.height()
        val tl = r.tl; val tr = r.tr; val bl = r.bl; val br = r.br
        p.moveTo(rect.left, rect.top + tl)
        p.arcTo(RectF(rect.left, rect.top, rect.left + 2 * tl, rect.top + 2 * tl), 180f, 90f, false)
        p.lineTo(rect.right - tr, rect.top)
        p.arcTo(RectF(rect.right - 2 * tr, rect.top, rect.right, rect.top + 2 * tr), 270f, 90f, false)
        p.lineTo(rect.right, rect.bottom - br)
        p.arcTo(RectF(rect.right - 2 * br, rect.bottom - 2 * br, rect.right, rect.bottom), 0f, 90f, false)
        p.lineTo(rect.left + bl, rect.bottom)
        p.arcTo(RectF(rect.left, rect.bottom - 2 * bl, rect.left + 2 * bl, rect.bottom), 90f, 90f, false)
        p.close()
        val unused = w + h
        return p
    }

    private val waveHeights: FloatArray = FloatArray(27).also { arr ->
        var s = 7
        for (i in arr.indices) {
            s = (s * 1103515245 + 12345) and 0x7fffffff
            val v = 0.25f + (s % 1000) / 1000f * 0.75f
            arr[i] = 4f + v * 18f
        }
    }

    private fun drawVoiceContent(canvas: Canvas, item: LaidOut, bx: Float, by: Float) {
        val msg = item.msg
        val centerY = by + 22f
        val playCx = bx + item.padL + 17f
        val playing = playingId == msg.id
        val progress: Float = if (playing) {
            val t = (SystemClock.uptimeMillis() - playStartMs) / 1000f / maxOf(1, msg.voiceDurationSec)
            t.coerceIn(0f, 1f)
        } else 0f

        fillPaint.color = if (msg.side == Side.OUT) IgTheme.accentControlOutgoing else IgTheme.accent
        canvas.drawCircle(playCx, centerY, 17f, fillPaint)
        miscPaint.color = Color.WHITE
        miscPaint.style = Paint.Style.FILL
        if (playing) {
            canvas.drawRect(playCx - 5f, centerY - 7f, playCx - 1.5f, centerY + 7f, miscPaint)
            canvas.drawRect(playCx + 1.5f, centerY - 7f, playCx + 5f, centerY + 7f, miscPaint)
        } else {
            val tri = Path()
            tri.moveTo(playCx - 4f, centerY - 7f)
            tri.lineTo(playCx + 7f, centerY)
            tri.lineTo(playCx - 4f, centerY + 7f)
            tri.close()
            canvas.drawPath(tri, miscPaint)
        }

        val waveX = playCx + 17f + 8f
        val playedColor = if (msg.side == Side.OUT) IgTheme.accentControlOutgoing else IgTheme.accent
        val idleColor = if (msg.side == Side.OUT) Color.argb(72, 0, 120, 0) else Color.argb(56, 0, 0, 0)
        for (i in waveHeights.indices) {
            val h = waveHeights[i]
            val x = waveX + i * 4f
            fillPaint.color = if (playing && (i + 0.5f) / waveHeights.size <= progress) playedColor else idleColor
            canvas.drawRoundRect(RectF(x, centerY - h / 2f, x + 2f, centerY + h / 2f), 1f, 1f, fillPaint)
        }

        val metaX = waveX + 27 * 4f + 2f
        durationPaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        val durText = "0:" + msg.voiceDurationSec.toString().padStart(2, '0')
        canvas.drawText(durText, metaX, by + 17f, durationPaint)
        timePaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        canvas.drawText(formatTime(msg.timeMs), metaX, by + 36f, timePaint)
    }

    private fun drawReactions(canvas: Canvas, item: LaidOut, bx: Float) {
        val msg = item.msg
        if (msg.reactions.isEmpty()) return
        // pop-in animation for freshly added pills (insert time reuses insertStartMs channel
        // through reactionAnimStart keyed by message id)
        val animStart = reactionAnimStartMs[msg.id]
        var popScale = 1f
        var popAlpha = 255
        if (animStart != null) {
            val t = ((SystemClock.uptimeMillis() - animStart) / 420f).coerceIn(0f, 1f)
            popScale = 0.3f + 0.7f * Curves.system(t) + 0.18f * sin(t * Math.PI.toFloat())
            popAlpha = (255f * t.coerceAtMost(1f)).toInt()
            if (t >= 1f) reactionAnimStartMs.remove(msg.id)
        }
        for ((index, pill) in item.pills.withIndex()) {
            val reaction = msg.reactions.getOrNull(index) ?: continue
            val rect = pill.rect
            val shiftX = bx - item.bubbleX // current swipe offset applied above
            val r = RectF(rect.left + shiftX, rect.top, rect.right + shiftX, rect.bottom)
            canvas.save()
            val cx = r.left
            val cy = r.bottom
            canvas.translate(cx, cy)
            canvas.scale(popScale, popScale)
            canvas.translate(-cx, -cy)

            fillPaint.color = if (reaction.mine) Color.argb(110, 0, 136, 255) else Color.argb(150, 255, 255, 255)
            fillPaint.alpha = (fillPaint.alpha * popAlpha / 255)
            canvas.drawRoundRect(r, 12.5f, 12.5f, fillPaint)
            fillPaint.alpha = 255
            strokePaint.color = Color.argb(165, 255, 255, 255)
            strokePaint.strokeWidth = 0.75f
            strokePaint.style = Paint.Style.STROKE
            canvas.drawRoundRect(r, 12.5f, 12.5f, strokePaint)
            // specular top highlight (Liquid Glass edge)
            strokePaint.color = Color.argb(210, 255, 255, 255)
            strokePaint.strokeWidth = 1f
            canvas.drawLine(r.left + 8f, r.top + 1f, r.right - 8f, r.top + 1f, strokePaint)

            val glyph = EmojiGlyphs.glyph(reaction.emojiKey)
            val fm = emojiPaint.fontMetrics
            val base = r.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(glyph, r.left + 7f, base, emojiPaint)
            countPaint.color = if (reaction.mine) Color.parseColor("#0057b8") else Color.BLACK
            val gw = emojiPaint.measureText(glyph)
            canvas.drawText(reaction.count.toString(), r.left + 7f + gw + 4f, base, countPaint)
            canvas.restore()
        }
    }

    private val reactionAnimStartMs = HashMap<String, Long>()

    private fun drawSwipeIcon(canvas: Canvas, item: LaidOut, bx: Float, by: Float, swipeDx: Float) {
        val msg = item.msg
        val d = abs(swipeDx) / 0.72f
        val prog = (d / 48f).coerceIn(0f, 1f)
        if (prog <= 0f) return
        val cx = if (msg.side == Side.IN) bx + item.bubbleW + 22f else bx - 22f
        val cy = by + item.bubbleH / 2f
        canvas.save()
        canvas.translate(cx, cy)
        val s = (0.7f + 0.3f * prog) * (26f / 24f)
        canvas.scale(s, s)
        canvas.translate(-12f, -12f)
        val p = Path()
        p.moveTo(9.3f, 4.6f)
        p.lineTo(3.4f, 10.5f)
        p.lineTo(9.3f, 16.4f)
        p.moveTo(3.4f, 10.5f)
        p.lineTo(12.8f, 10.5f)
        p.quadTo(19.4f, 10.5f, 19.4f, 17.1f)
        p.lineTo(19.4f, 19.4f)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2.2f
        strokePaint.style = Paint.Style.STROKE
        strokePaint.alpha = (255f * prog).toInt()
        canvas.drawPath(p, strokePaint)
        strokePaint.alpha = 255
        canvas.restore()
    }

    private fun drawBurst(canvas: Canvas, item: LaidOut) {
        val now = SystemClock.uptimeMillis()
        val t = ((now - burstStartMs) / 680f).coerceIn(0f, 1f)
        val scale: Float
        val alpha: Int
        when {
            t < 0.35f -> {
                val u = t / 0.35f
                scale = 0.2f + 1.05f * Curves.system(u)
                alpha = (255f * u).toInt()
            }
            t < 0.75f -> {
                scale = 1.25f - 0.25f * ((t - 0.35f) / 0.4f)
                alpha = 255
            }
            else -> {
                val u = (t - 0.75f) / 0.25f
                scale = 1f + 0.3f * u
                alpha = (255f * (1f - u)).toInt()
            }
        }
        canvas.save()
        canvas.translate(burstCx, burstCy - 16f * t)
        canvas.scale(scale, scale)
        val heart = Path()
        heart.moveTo(0f, 15f)
        heart.cubicTo(-19f, -2f, -13f, -19f, -6.5f, -19f)
        heart.cubicTo(-2.5f, -19f, 0f, -16f, 0f, -12f)
        heart.cubicTo(0f, -16f, 2.5f, -19f, 6.5f, -19f)
        heart.cubicTo(13f, -19f, 19f, -2f, 0f, 15f)
        heart.close()
        val grad = LinearGradient(0f, -19f, 0f, 15f, Color.parseColor("#ff6b6b"), Color.parseColor("#e8283f"), Shader.TileMode.CLAMP)
        fillPaint.shader = grad
        fillPaint.alpha = alpha
        canvas.drawPath(heart, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255
        canvas.restore()

        // radiating particles
        fillPaint.color = Color.parseColor("#ff3b57")
        fillPaint.alpha = ((1f - t) * 255f).toInt()
        for (i in 0 until 8) {
            val a = i * (Math.PI / 4.0) + 0.4
            val dist = (34f + (i % 3) * 10f) * Curves.system(t.coerceAtMost(1f))
            val px = burstCx + cos(a).toFloat() * dist
            val py = burstCy + sin(a).toFloat() * dist
            val r = 3.5f * (1f - t * 0.7f)
            canvas.drawCircle(px, py, r, fillPaint)
        }
        fillPaint.alpha = 255
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "\u2026"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) end--
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }

    // ------------------------------------------------------------------ touch
    private enum class TouchMode { NONE, DRAG, SWIPE, MENU, CONSUMED }

    private var mode = TouchMode.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var vyDpPerSec = 0f
    private var touchPointerId = -1

    private var hitItem: LaidOut? = null
    private var swipeMsgId: String? = null
    private var swipeOffsetDp = 0f
    private var swipeArmed = false
    private var swipeArmedPrev = false

    private var lastTapMsgId: String? = null
    private var lastTapTimeMs = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    private val longPressRunnable = Runnable {
        if (mode == TouchMode.NONE || mode == TouchMode.DRAG) {
            val item = hitItem
            if (item != null) {
                mode = TouchMode.MENU
                openMenu(item)
                try {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                } catch (e: Exception) {
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x / density
        val y = event.y / density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (touchPointerId != -1) return true
                touchPointerId = event.getPointerId(event.actionIndex)
                axis.settleNow()
                offsetAnimActive = false
                swipeAnimId = null

                downX = x; downY = y; lastX = x; lastY = y
                lastT = event.eventTime
                vyDpPerSec = 0f
                mode = TouchMode.NONE
                swipeMsgId = null
                swipeOffsetDp = 0f
                swipeArmed = false
                swipeArmedPrev = false

                val contentX = x
                val contentY = y - currentTranslateY()
                val item = itemAt(contentX, contentY)

                // double-tap → ❤️ like (not on play button / reaction pill)
                val now = SystemClock.uptimeMillis()
                if (item != null &&
                    lastTapMsgId == item.msg.id &&
                    now - lastTapTimeMs < 330 &&
                    hypot(x - lastTapX, y - lastTapY) < 30f &&
                    !isOnPlayButton(item, contentX, contentY) &&
                    pillAt(item, contentX, contentY) == null
                ) {
                    lastTapMsgId = null
                    hitItem = item
                    mode = TouchMode.CONSUMED
                    toggleReaction(item.msg.id, "heart")
                    reactionAnimStartMs[item.msg.id] = now
                    burstMsgId = item.msg.id
                    burstCx = contentX
                    burstCy = contentY
                    burstStartMs = now
                    try {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    } catch (e: Exception) {
                    }
                    ensureLoop()
                    return true
                }
                lastTapMsgId = item?.msg?.id
                lastTapTimeMs = now
                lastTapX = x
                lastTapY = y
                hitItem = item

                axis.beginDrag()
                decision.beginGesture()
                decision.beginTouchTracking(event.eventTime / 1000f)
                if (item != null) {
                    postDelayed(longPressRunnable, 430L)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.getPointerId(event.actionIndex) != touchPointerId) return true
                if (mode == TouchMode.MENU || mode == TouchMode.CONSUMED) return true
                val dx = x - downX
                val dy = y - downY

                if (mode == TouchMode.NONE) {
                    if (abs(dx) > 7f && abs(dx) > abs(dy) * 1.25f && hitItem != null) {
                        mode = TouchMode.SWIPE
                        removeCallbacks(longPressRunnable)
                        // cancel the scroll drag, like the spike's igram:swipe-start
                        axis.offset = axis.dragStartOffset
                        axis.settleNow()
                        swipeMsgId = hitItem?.msg?.id
                    } else if (abs(dy) > 8f) {
                        removeCallbacks(longPressRunnable)
                    }
                }

                if (mode == TouchMode.SWIPE) {
                    val dir = if (hitItem?.msg?.side == Side.IN) 1f else -1f
                    val d = (dx * dir).coerceIn(0f, 72f)
                    swipeOffsetDp = dir * d * 0.72f
                    swipeArmedPrev = swipeArmed
                    swipeArmed = d > 46f
                    if (swipeArmed && !swipeArmedPrev) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        } catch (e: Exception) {
                        }
                    }
                    invalidate()
                    return true
                }

                // vertical drag
                val dt = maxOf(event.eventTime - lastT, 1L).toFloat()
                val instV = (y - lastY) / dt * 1000f
                vyDpPerSec = vyDpPerSec * 0.72f + instV * 0.28f
                lastX = x; lastY = y; lastT = event.eventTime
                axis.drag(dy)
                decision.note(vyDpPerSec, dy)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.getPointerId(event.actionIndex) != touchPointerId) return true
                touchPointerId = -1
                removeCallbacks(longPressRunnable)

                if (mode == TouchMode.SWIPE) {
                    val item = hitItem
                    swipeAnimId = swipeMsgId
                    swipeAnimFrom = swipeOffsetDp
                    swipeAnimStartMs = SystemClock.uptimeMillis()
                    swipeMsgId = null
                    swipeOffsetDp = 0f
                    val wasArmed = swipeArmed
                    swipeArmed = false
                    mode = TouchMode.NONE
                    if (wasArmed && item != null) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        } catch (e: Exception) {
                        }
                        listener?.onReplyRequested(item.msg)
                    }
                    ensureLoop()
                    return true
                }
                if (mode == TouchMode.MENU || mode == TouchMode.CONSUMED) {
                    mode = TouchMode.NONE
                    return true
                }

                val movedDist = hypot(x - downX, y - downY)
                val item = hitItem
                if (movedDist < 12f && item != null) {
                    val contentX = x
                    val contentY = y - currentTranslateY()
                    if (isOnPlayButton(item, contentX, contentY)) {
                        togglePlay(item.msg)
                        mode = TouchMode.NONE
                        return true
                    }
                    val pill = pillAt(item, contentX, contentY)
                    if (pill != null) {
                        toggleReaction(item.msg.id, pill)
                        reactionAnimStartMs[item.msg.id] = SystemClock.uptimeMillis()
                        mode = TouchMode.NONE
                        return true
                    }
                    // plain tap: snap the tiny drag back
                    axis.offset = axis.dragStartOffset
                    axis.settleNow()
                    mode = TouchMode.NONE
                    invalidate()
                    return true
                }

                val released = decision.release(vyDpPerSec, event.eventTime / 1000f)
                val outside = axis.offset < axis.min || axis.offset > axis.max
                if (!released.decelerate && !outside) {
                    axis.settleNow()
                    if (axis.phase == ScrollPhase.DECELERATING) decision.resetStreakAfterDeceleration()
                } else {
                    // ReleaseDecision speaks UIScrollView coords (inverted vs ours): flip sign.
                    axis.release(if (released.decelerate) -released.velocity else 0f, released.vScale)
                    ensureLoop()
                }
                mode = TouchMode.NONE
                return true
            }
        }
        return true
    }

    private fun itemAt(contentX: Float, contentY: Float): LaidOut? {
        for (item in laidOut) {
            val msg = item.msg
            val inBubble = contentX in item.bubbleX..(item.bubbleX + item.bubbleW) &&
                contentY in item.bubbleY..(item.bubbleY + item.bubbleH)
            val inReactions = msg.reactions.isNotEmpty() &&
                contentY in (item.bubbleY + item.bubbleH)..(item.bubbleY + item.bubbleH + 31f)
            if (inBubble || inReactions) return item
        }
        return null
    }

    private fun isOnPlayButton(item: LaidOut, contentX: Float, contentY: Float): Boolean {
        if (!item.msg.isVoice) return false
        val cx = item.bubbleX + item.padL + 17f
        val cy = item.bubbleY + 22f
        return hypot(contentX - cx, contentY - cy) <= 20f
    }

    private fun pillAt(item: LaidOut, contentX: Float, contentY: Float): String? {
        for (pill in item.pills) {
            if (pill.rect.contains(contentX, contentY)) return pill.emojiKey
        }
        return null
    }

    private fun togglePlay(msg: ChatMessage) {
        if (playingId == msg.id) {
            playingId = null
        } else {
            playingId = msg.id
            playStartMs = SystemClock.uptimeMillis()
            ensureLoop()
        }
        invalidate()
    }

    // ------------------------------------------------------------------ context menu
    private fun openMenu(item: LaidOut) {
        val msg = item.msg
        menuMsgId = msg.id
        invalidate()

        val ctx = context
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(6f).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16f)
                setColor(Color.argb(215, 250, 250, 250))
                setStroke(dp(0.75f).toInt().coerceAtLeast(1), Color.argb(165, 255, 255, 255))
            }
        }

        // reaction strip
        val strip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22f)
                setColor(Color.argb(170, 255, 255, 255))
                setStroke(dp(0.75f).toInt().coerceAtLeast(1), Color.argb(165, 255, 255, 255))
            }
            setPadding(dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt())
        }
        for (key in EmojiGlyphs.keys) {
            val tv = TextView(ctx).apply {
                text = EmojiGlyphs.glyph(key)
                textSize = 24f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(38f).toInt(), 1f)
                setOnClickListener {
                    closeMenu()
                    toggleReaction(msg.id, key)
                    reactionAnimStartMs[msg.id] = SystemClock.uptimeMillis()
                    ensureLoop()
                }
            }
            strip.addView(tv)
        }
        val stripParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        stripParams.bottomMargin = dp(6f).toInt()
        root.addView(strip, stripParams)

        val destructive = "Delete"
        for (label in listOf("Reply", "Copy", "Pin", destructive)) {
            val tv = TextView(ctx).apply {
                text = label
                textSize = 16.5f
                setTextColor(if (label == destructive) Color.parseColor("#ff3b30") else Color.BLACK)
                setPadding(dp(14f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(12f).toInt())
                setOnClickListener {
                    closeMenu()
                    when (label) {
                        "Reply" -> listener?.onReplyRequested(msg)
                        "Copy" -> {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("message", msg.previewText()))
                            Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                        }
                        "Pin" -> Toast.makeText(ctx, "Pinned", Toast.LENGTH_SHORT).show()
                        destructive -> removeMessage(msg.id)
                    }
                }
            }
            root.addView(
                tv,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }

        val popupWidth = dp(248f).toInt()
        val popup = PopupWindow(root, popupWidth, LinearLayout.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(10f)
            setOnDismissListener {
                menuMsgId = null
                menuPopup = null
                invalidate()
            }
        }
        menuPopup = popup

        // position: above the bubble when it fits, else below (TelegramMenuContainerNode)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupH = root.measuredHeight
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val bubbleLeftPx = loc[0] + item.bubbleX * density
        val bubbleTopPx = loc[1] + (item.bubbleY + lastTranslateY) * density
        val bubbleBottomPx = loc[1] + (item.bubbleY + item.bubbleH + lastTranslateY) * density
        var x = (bubbleLeftPx + item.bubbleW * density / 2f - popupWidth / 2f).toInt()
        x = x.coerceIn(dp(8f).toInt(), maxOf(dp(8f).toInt(), resources.displayMetrics.widthPixels - popupWidth - dp(8f).toInt()))
        var y = (bubbleTopPx - popupH - dp(10f)).toInt()
        if (y < loc[1] + dp(60f).toInt()) {
            y = bubbleBottomPx.toInt() + dp(10f).toInt()
        }
        popup.showAtLocation(this, Gravity.TOP or Gravity.LEFT, x, y)
    }

    // ------------------------------------------------------------------ animation loop
    private var loopRunning = false
    private var lastFrameMs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val nowMs = frameTimeNanos / 1_000_000L
            val dt = if (lastFrameMs == 0L) 16f else (nowMs - lastFrameMs).toFloat().coerceIn(0f, 64f)
            lastFrameMs = nowMs
            var active = false

            if (axis.phase == ScrollPhase.DECELERATING) {
                active = axis.step(dt)
                if (!active) decision.resetStreakAfterDeceleration()
            }
            if (offsetAnimActive) {
                val p = ((nowMs - animStartMs) / maxOf(animDurMs, 1L).toFloat()).coerceIn(0f, 1f)
                axis.offset = lerpFloat(animFrom, animTo, Curves.system(p))
                active = p < 1f
                if (p >= 1f) offsetAnimActive = false
            }
            if (swipeAnimId != null) {
                val t = ((nowMs - swipeAnimStartMs) / 320f).coerceIn(0f, 1f)
                if (t >= 1f) swipeAnimId = null else active = true
            }
            val nowUp = SystemClock.uptimeMillis()
            if (burstMsgId != null && nowUp - burstStartMs < 700L) active = true
            if (playingId != null) {
                val msg = messages.firstOrNull { it.id == playingId }
                val durMs = (msg?.voiceDurationSec ?: 0) * 1000L
                if (msg != null && nowUp - playStartMs >= durMs) {
                    playingId = null
                } else {
                    active = true
                }
            }
            for ((_, start) in insertStartMs) {
                if (nowUp - start < 360L) {
                    active = true
                    break
                }
            }
            if (reactionAnimStartMs.isNotEmpty()) active = true

            invalidate()
            if (active) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                loopRunning = false
                lastFrameMs = 0L
            }
        }
    }

    private fun ensureLoop() {
        if (!loopRunning) {
            loopRunning = true
            lastFrameMs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun animateOffsetTo(target: Float, durationMs: Float) {
        axis.settleNow()
        animFrom = axis.offset
        animTo = target.coerceIn(axis.min, axis.max)
        animStartMs = SystemClock.uptimeMillis()
        animDurMs = durationMs.toLong().coerceAtLeast(1L)
        offsetAnimActive = true
        ensureLoop()
    }
}
