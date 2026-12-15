package com.igram.app.chat

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.igram.app.framework.Fonts
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.igram.app.R
import com.igram.app.framework.CGAffineTransform
import com.igram.app.framework.CGPoint
import com.igram.app.framework.CGRect
import com.igram.app.framework.CGSize
import com.igram.app.framework.UIImageView
import com.igram.app.framework.UIView
import kotlin.math.cos
import kotlin.math.sin

private fun ellipsizeText(text: String, paint: TextPaint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    val ellipsis = "\u2026"
    var end = text.length
    while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) end--
    return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
}

/** Rounded-rect path with independent corner radii (for media clipping). */
private fun radiiRectPath(rect: RectF, r: BubbleImages.Radii): Path {
    val p = Path()
    p.moveTo(rect.left, rect.top + r.tl)
    p.arcTo(RectF(rect.left, rect.top, rect.left + 2 * r.tl, rect.top + 2 * r.tl), 180f, 90f, false)
    p.lineTo(rect.right - r.tr, rect.top)
    p.arcTo(RectF(rect.right - 2 * r.tr, rect.top, rect.right, rect.top + 2 * r.tr), 270f, 90f, false)
    p.lineTo(rect.right, rect.bottom - r.br)
    p.arcTo(RectF(rect.right - 2 * r.br, rect.bottom - 2 * r.br, rect.right, rect.bottom), 0f, 90f, false)
    p.lineTo(rect.left + r.bl, rect.bottom)
    p.arcTo(RectF(rect.left, rect.bottom - 2 * r.bl, rect.left + 2 * r.bl, rect.bottom), 90f, 90f, false)
    p.close()
    return p
}

// =====================================================================================
// ChatMessageTextBubbleContentNode equivalent: quote + text + trailing timestamp.
// =====================================================================================
open class ChatMessageTextBubbleContentView(
    context: Context,
    val message: ChatMessage
) : UIView(context) {

    private val fontScale = resources.displayMetrics.scaledDensity / densityFx
    private fun sp(v: Float) = v * fontScale

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = IgTheme.textPrimary
        textSize = sp(IgTheme.messageTextSize)
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(IgTheme.timeTextSize)
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val checkPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(IgTheme.timeTextSize)
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val quoteAuthorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = IgTheme.accent
        textSize = sp(IgTheme.quoteTextSize)
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val quoteTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 0, 0, 0)
        textSize = sp(IgTheme.quoteTextSize)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var padL = 11f
    private var padR = 17f
    private var quoteHeight = 0f
    private var bottomInset = IgTheme.textInsetBottom
    private var textLayout: StaticLayout? = null
    private var metaBelow = false
    private var lastLine = 0
    private var lastLineEnd = 0f
    private var metaWidth = 0f

    // displayStatus (ChatMessageTextBubbleContentNode): plain text at the bottom of its
    // content stack (neighbor .None) always shows the timestamp, merged runs included.
    private val displayStatus: Boolean = true

    fun measure(containerWidthDp: Float): CGSize {
        val msg = message
        padL = if (msg.side == Side.IN) 17f else 11f
        padR = if (msg.side == Side.IN) 11f else 17f
        quoteHeight = if (msg.hasQuote) 38f else 0f
        bottomInset = if (msg.reactions.isNotEmpty()) IgTheme.textInsetBottom - 3f else IgTheme.textInsetBottom

        val maxBubbleW = maxOf(containerWidthDp - IgTheme.compactInset, 80f)
        val textMaxW = maxOf(maxBubbleW - padL - padR, 40f)
        val text = msg.text ?: ""
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, textMaxW.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, IgTheme.messageLineHeight / IgTheme.messageTextSize)
            .setIncludePad(false)
            .build()
        textLayout = layout

        var maxLineW = 0f
        for (line in 0 until layout.lineCount) {
            val lw = layout.getLineRight(line) - layout.getLineLeft(line)
            if (lw > maxLineW) maxLineW = lw
        }
        val last = maxOf(0, layout.lineCount - 1)
        lastLine = last
        lastLineEnd = layout.getLineRight(last)
        metaWidth = if (displayStatus) metaWidthOf(msg) else 0f
        val fits = !displayStatus || metaWidth <= 0f ||
            lastLineEnd + IgTheme.timeGap + metaWidth <= textMaxW + 0.5f
        metaBelow = displayStatus && !fits
        val contentW = if (fits) maxOf(maxLineW, lastLineEnd + IgTheme.timeGap + metaWidth) else maxLineW
        val bubbleW = maxOf(contentW + padL + padR, IgTheme.bubbleMinWidth)
        val bubbleH = maxOf(
            IgTheme.textInsetTop + quoteHeight + layout.height.toFloat() + bottomInset +
                (if (metaBelow) IgTheme.timeLineHeight else 0f),
            IgTheme.bubbleMinHeight
        )
        return CGSize(bubbleW, bubbleH)
    }

    private fun metaWidthOf(msg: ChatMessage): Float {
        var w = timePaint.measureText(formatTime(msg.timeMs))
        if (msg.side == Side.OUT) {
            w += when (msg.status) {
                SendStatus.SENDING -> Ticks.widthDp(TickKind.CLOCK) + 4f
                SendStatus.SENT -> Ticks.widthDp(TickKind.SINGLE) + 4f
                SendStatus.READ -> Ticks.widthDp(TickKind.DOUBLE) + 4f
            }
        }
        return w
    }

    override fun drawInContext(canvas: Canvas) {
        val msg = message
        val layout = textLayout ?: return
        val bubbleW = boundsSize.width
        val bubbleH = boundsSize.height
        var cy = IgTheme.textInsetTop

        if (msg.hasQuote) {
            val qx = padL
            fillPaint.color = IgTheme.accent
            canvas.drawRoundRect(RectF(qx, cy + 1f, qx + 2f, cy + 33f), 1f, 1f, fillPaint)
            canvas.drawText(msg.quoteAuthor ?: "", qx + 8f, cy + 13f, quoteAuthorPaint)
            val shown = ellipsizeText(msg.quoteText ?: "", quoteTextPaint, bubbleW - padL - padR - 10f)
            canvas.drawText(shown, qx + 8f, cy + 29f, quoteTextPaint)
            cy += quoteHeight
        }

        canvas.save()
        canvas.translate(padL, cy)
        layout.draw(canvas)
        canvas.restore()

        if (!displayStatus) return
        val timeStr = formatTime(msg.timeMs)
        timePaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        if (!metaBelow) {
            val baseline = cy + layout.getLineBaseline(lastLine) + 1f
            var tx = padL + lastLineEnd + IgTheme.timeGap
            canvas.drawText(timeStr, tx, baseline, timePaint)
            tx += timePaint.measureText(timeStr) + 3f
            drawStatus(canvas, tx, baseline)
        } else {
            var tx = bubbleW - padR - metaWidth
            val baseline = bubbleH - bottomInset - 1f
            canvas.drawText(timeStr, tx, baseline, timePaint)
            tx += timePaint.measureText(timeStr) + 3f
            drawStatus(canvas, tx, baseline)
        }
    }

    private fun drawStatus(canvas: Canvas, xLeft: Float, baseline: Float) {
        val msg = message
        if (msg.side != Side.OUT) return
        when (msg.status) {
            SendStatus.SENDING ->
                Ticks.draw(canvas, xLeft, baseline, TickKind.CLOCK, IgTheme.metaOutgoing)
            SendStatus.SENT ->
                Ticks.draw(canvas, xLeft, baseline, TickKind.SINGLE, IgTheme.checkColor)
            SendStatus.READ ->
                Ticks.draw(canvas, xLeft, baseline, TickKind.DOUBLE, IgTheme.checkColor)
        }
    }
}

// =====================================================================================
// ChatMessageMediaBubbleContentNode equivalent: photo + media timestamp.
// =====================================================================================
open class ChatMessageMediaBubbleContentView(
    context: Context,
    val message: ChatMessage
) : UIView(context) {

    private val fontScale = resources.displayMetrics.scaledDensity / densityFx
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = IgTheme.timeTextSize * fontScale
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val checkPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = IgTheme.timeTextSize * fontScale
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val miscPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    var mergeState: MergeState = MergeState.SINGLE

    private val bitmap: Bitmap? by lazy {
        try {
            BitmapFactory.decodeResource(resources, R.drawable.photo)
        } catch (e: Exception) {
            null
        }
    }

    fun measure(): CGSize = CGSize(
        message.photoWidthDp + 2f * IgTheme.imageInset,
        message.photoHeightDp + 2f * IgTheme.imageInset
    )

    override fun drawInContext(canvas: Canvas) {
        val bmp: Bitmap = bitmap ?: return
        val bw = boundsSize.width
        val bh = boundsSize.height
        val inset = IgTheme.imageInset
        val dst = RectF(inset, inset, bw - inset, bh - inset)
        val radii = BubbleImages.radiiFor(mergeState, media = true)

        canvas.save()
        canvas.clipPath(radiiRectPath(dst, radii))
        val scale = maxOf(dst.width() / bmp.width, dst.height() / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = dst.left - (dw - dst.width()) / 2f
        val top = dst.top - (dh - dst.height()) / 2f
        miscPaint.color = Color.WHITE
        canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), miscPaint)
        canvas.restore()

        // media timestamp: white with shadow, statusInsets (bottom 6, right 6)
        val timeStr = formatTime(message.timeMs)
        var metaW = timePaint.measureText(timeStr)
        if (message.side == Side.OUT) {
            metaW += when (message.status) {
                SendStatus.SENDING -> 0f
                SendStatus.SENT -> Ticks.widthDp(TickKind.SINGLE) + 4f
                SendStatus.READ -> Ticks.widthDp(TickKind.DOUBLE) + 4f
            }
        }
        timePaint.color = Color.WHITE
        timePaint.setShadowLayer(3f, 0f, 0f, Color.argb(115, 0, 0, 0))
        var tx = bw - 6f - metaW
        val baseline = bh - 8f
        canvas.drawText(timeStr, tx, baseline, timePaint)
        if (message.side == Side.OUT && message.status != SendStatus.SENDING) {
            tx += timePaint.measureText(timeStr) + 3f
            Ticks.draw(
                canvas, tx, baseline,
                if (message.status == SendStatus.READ) TickKind.DOUBLE else TickKind.SINGLE,
                Color.WHITE
            )
        }
        timePaint.clearShadowLayer()
    }
}

// =====================================================================================
// ChatMessageAudioBubbleContentNode equivalent: waveform + play control + meta.
// (Playback progression is visual only — no audio is decoded in this port yet.)
// =====================================================================================
open class ChatMessageVoiceBubbleContentView(
    context: Context,
    val message: ChatMessage
) : UIView(context) {

    private val fontScale = resources.displayMetrics.scaledDensity / densityFx
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = IgTheme.timeTextSize * fontScale
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val durationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * fontScale
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val miscPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    var isPlaying: Boolean = false
        private set
    private var progress = 0f
    private var animator: ValueAnimator? = null

    private var padL = 7f

    fun measure(): CGSize {
        padL = if (message.side == Side.IN) 17f else 7f
        return CGSize(224f, 44f)
    }

    fun isOnPlay(point: CGPoint): Boolean {
        val cx = padL + 17f
        val cy = 22f
        val dx = point.x - cx
        val dy = point.y - cy
        return dx * dx + dy * dy <= 20f * 20f
    }

    fun togglePlay() {
        if (isPlaying) {
            animator?.cancel()
            animator = null
            isPlaying = false
            progress = 0f
            invalidate()
            return
        }
        isPlaying = true
        val durMs = (message.voiceDurationSec * 1000).toLong().coerceAtLeast(1L)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durMs
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    isPlaying = false
                    progress = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    override fun drawInContext(canvas: Canvas) {
        val msg = message
        val centerY = 22f
        val playCx = padL + 17f

        fillPaint.color = if (msg.side == Side.OUT) IgTheme.accentControlOutgoing else IgTheme.accent
        canvas.drawCircle(playCx, centerY, 17f, fillPaint)
        miscPaint.color = Color.WHITE
        miscPaint.style = Paint.Style.FILL
        if (isPlaying) {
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
            fillPaint.color = if (isPlaying && (i + 0.5f) / waveHeights.size <= progress) playedColor else idleColor
            canvas.drawRoundRect(RectF(x, centerY - h / 2f, x + 2f, centerY + h / 2f), 1f, 1f, fillPaint)
        }

        val metaX = waveX + 27 * 4f + 2f
        durationPaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        val durText = "0:" + msg.voiceDurationSec.toString().padStart(2, '0')
        canvas.drawText(durText, metaX, 17f, durationPaint)
        timePaint.color = if (msg.side == Side.OUT) IgTheme.metaOutgoing else IgTheme.metaIncoming
        canvas.drawText(formatTime(msg.timeMs), metaX, 36f, timePaint)
    }

    companion object {
        val waveHeights: FloatArray = FloatArray(27).also { arr ->
            var s = 7
            for (i in arr.indices) {
                s = (s * 1103515245 + 12345) and 0x7fffffff
                val v = 0.25f + (s % 1000) / 1000f * 0.75f
                arr[i] = 4f + v * 18f
            }
        }
    }
}

// =====================================================================================
// ChatMessageReactionsFooterContentNode equivalent.
// =====================================================================================
open class ChatMessageReactionsFooterView(
    context: Context,
    val message: ChatMessage
) : UIView(context) {

    private val fontScale = resources.displayMetrics.scaledDensity / densityFx
    private val emojiPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f * fontScale }
    private val countPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * fontScale
        typeface = Fonts.of(Fonts.Weight.MEDIUM)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private class PillRect(val emojiKey: String, val rect: RectF)

    private val pills = mutableListOf<PillRect>()
    private var animStartMs = 0L
    private var animator: ValueAnimator? = null

    /** Footer height incl. bottomInset 2 (0 when there are no reactions). */
    fun measure(bubbleW: Float): Float {
        pills.clear()
        if (message.reactions.isEmpty()) return 0f
        if (message.side == Side.IN) {
            var x = 0f
            for (r in message.reactions) {
                val pw = pillWidthOf(r)
                pills.add(PillRect(r.emojiKey, RectF(x, 0f, x + pw, 25f)))
                x += pw + 6f
            }
        } else {
            var right = bubbleW
            for (r in message.reactions) {
                val pw = pillWidthOf(r)
                pills.add(PillRect(r.emojiKey, RectF(right - pw, 0f, right, 25f)))
                right -= pw + 6f
            }
        }
        return 27f
    }

    private fun pillWidthOf(reaction: Reaction): Float {
        val glyphW = emojiPaint.measureText(EmojiGlyphs.glyph(reaction.emojiKey))
        val countW = countPaint.measureText(reaction.count.toString())
        return 7f + glyphW + 4f + countW + 9f
    }

    fun pillAt(point: CGPoint): String? {
        for (pill in pills) {
            if (pill.rect.contains(point.x, point.y)) return pill.emojiKey
        }
        return null
    }

    fun startPopAnimation() {
        animStartMs = SystemClock.uptimeMillis()
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420L
            addUpdateListener { invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    animStartMs = 0L
                    invalidate()
                }
            })
            start()
        }
    }

    override fun drawInContext(canvas: Canvas) {
        if (pills.isEmpty()) return
        var popScale = 1f
        var popAlpha = 255
        if (animStartMs != 0L) {
            val t = ((SystemClock.uptimeMillis() - animStartMs) / 420f).coerceIn(0f, 1f)
            popScale = 0.3f + 0.7f * Curves.system(t) + 0.18f * sin(t * Math.PI.toFloat())
            popAlpha = (255f * t).toInt()
        }
        for ((index, pill) in pills.withIndex()) {
            val reaction = message.reactions.getOrNull(index) ?: continue
            val r = pill.rect
            canvas.save()
            canvas.translate(r.left, r.bottom)
            canvas.scale(popScale, popScale)
            canvas.translate(-r.left, -r.bottom)

            fillPaint.color = if (reaction.mine) Color.argb(110, 0, 136, 255) else Color.argb(150, 255, 255, 255)
            fillPaint.alpha = (fillPaint.alpha * popAlpha / 255).coerceIn(0, 255)
            canvas.drawRoundRect(r, 12.5f, 12.5f, fillPaint)
            fillPaint.alpha = 255

            strokePaint.color = Color.argb(165, 255, 255, 255)
            strokePaint.strokeWidth = 0.75f
            canvas.drawRoundRect(r, 12.5f, 12.5f, strokePaint)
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
}

// =====================================================================================
// Double-tap like burst overlay (drawn above the bubble contents).
// =====================================================================================
open class BurstOverlayView(context: Context) : UIView(context) {

    private var burstCenter: CGPoint? = null
    private var startMs = 0L
    private var animator: ValueAnimator? = null
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun startBurst(at: CGPoint) {
        burstCenter = at
        startMs = SystemClock.uptimeMillis()
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 680L
            addUpdateListener { invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    burstCenter = null
                    invalidate()
                }
            })
            start()
        }
    }

    override fun drawInContext(canvas: Canvas) {
        val c = burstCenter ?: return
        val t = ((SystemClock.uptimeMillis() - startMs) / 680f).coerceIn(0f, 1f)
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
        canvas.translate(c.x, c.y - 16f * t)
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

        fillPaint.color = Color.parseColor("#ff3b57")
        fillPaint.alpha = ((1f - t) * 255f).toInt()
        for (i in 0 until 8) {
            val a = i * (Math.PI / 4.0) + 0.4
            val dist = (34f + (i % 3) * 10f) * Curves.system(t)
            val px = c.x + cos(a).toFloat() * dist
            val py = c.y + sin(a).toFloat() * dist
            val r = 3.5f * (1f - t * 0.7f)
            canvas.drawCircle(px, py, r, fillPaint)
        }
        fillPaint.alpha = 255
    }
}

// =====================================================================================
// ChatMessageBubbleItemView — the item node: bubble background + content + reactions.
// =====================================================================================
open class ChatMessageBubbleItemView(
    context: Context,
    val message: ChatMessage
) : UIView(context) {

    val fillView = UIImageView(context)
    val outlineView = UIImageView(context)

    val contentView: UIView = when {
        message.isPhoto -> ChatMessageMediaBubbleContentView(context, message)
        message.isVoice -> ChatMessageVoiceBubbleContentView(context, message)
        else -> ChatMessageTextBubbleContentView(context, message)
    }

    val textContent: ChatMessageTextBubbleContentView?
        get() = contentView as? ChatMessageTextBubbleContentView
    val mediaContent: ChatMessageMediaBubbleContentView?
        get() = contentView as? ChatMessageMediaBubbleContentView
    val voiceContent: ChatMessageVoiceBubbleContentView?
        get() = contentView as? ChatMessageVoiceBubbleContentView

    val reactionsView = ChatMessageReactionsFooterView(context, message)
    val burstView = BurstOverlayView(context)

    var mergeState: MergeState = MergeState.SINGLE
        set(value) {
            field = value
            mediaContent?.mergeState = value
            updateBubbleImages()
        }

    var bubbleFrame: CGRect = CGRect.zero
        private set

    private var reactionsHeight = 0f

    var highlighted: Boolean = false
        private set

    /** 0..1 while swipe-to-reply is in flight (drives the side arrow). */
    var swipeProgress: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    init {
        addSubview(fillView)
        addSubview(outlineView)
        addSubview(contentView)
        addSubview(reactionsView)
        addSubview(burstView)
        updateBubbleImages()
    }

    fun setHighlighted(value: Boolean) {
        if (highlighted == value) return
        highlighted = value
        updateBubbleImages()
    }

    private fun updateBubbleImages() {
        val radii = BubbleImages.radiiFor(mergeState, message.isPhoto)
        val fill = when {
            highlighted && message.side == Side.OUT -> IgTheme.outgoingHighlight
            highlighted -> IgTheme.incomingHighlight
            message.side == Side.OUT -> IgTheme.outgoingBubble
            else -> IgTheme.incomingBubble
        }
        val (fillImage, outlineImage) = BubbleImages.bubbleImages(radii, fill, IgTheme.bubbleStroke, densityFx)
        fillView.image = fillImage
        outlineView.image = outlineImage
        // The source mirrors the bubble composite for incoming messages.
        val tr = if (message.side == Side.IN) CGAffineTransform.makeScale(-1f, 1f) else CGAffineTransform.identity
        fillView.transform = tr
        outlineView.transform = tr
    }

    /** Computes bubble size/frame and returns the total item height (incl. reactions). */
    fun measureItem(containerWidthDp: Float): Float {
        val bubbleSize: CGSize = when (val c = contentView) {
            is ChatMessageTextBubbleContentView -> c.measure(containerWidthDp)
            is ChatMessageMediaBubbleContentView -> c.measure()
            is ChatMessageVoiceBubbleContentView -> c.measure()
            else -> CGSize.zero
        }
        val x = if (message.side == Side.IN) IgTheme.bubbleEdgeInset
        else containerWidthDp - IgTheme.bubbleEdgeInset - bubbleSize.width
        bubbleFrame = CGRect(x, 0f, bubbleSize.width, bubbleSize.height)
        reactionsHeight = reactionsView.measure(bubbleSize.width)
        val reactionsTotal = if (reactionsHeight > 0f) 4f + reactionsHeight else 0f
        return bubbleSize.height + reactionsTotal
    }

    override fun layoutSubviews() {
        val bf = bubbleFrame
        val imageFrame = bf.insetBy(-1f, -1f)
        fillView.frame = imageFrame
        outlineView.frame = imageFrame
        contentView.frame = bf
        reactionsView.frame = CGRect(bf.x, bf.height + 4f, bf.width, reactionsHeight)
        burstView.frame = bf
        super.layoutSubviews()
    }

    fun startBurst(pointInItem: CGPoint) {
        burstView.startBurst(CGPoint(pointInItem.x - bubbleFrame.x, pointInItem.y - bubbleFrame.y))
    }

    /**
     * Telegram iOS keeps bubbles a hair above the wallpaper with a 1pt shadow, which is
     * most of why its list looks "set into" the background. setShadowLayer() is ignored for
     * shapes on a hardware canvas, so the bubble's own bitmap is redrawn once, offset,
     * as a black silhouette at low alpha.
     */
    private fun drawBubbleShadow(canvas: Canvas) {
        val img = fillView.image ?: return
        val bf = bubbleFrame
        if (bf.width <= 0f || bf.height <= 0f) return
        val rect = CGRect(bf.x - 1f, bf.y + 0.6f, bf.width + 2f, bf.height + 2f)
        canvas.save()
        if (message.side == Side.IN) {
            // the bubble bitmap is mirrored for incoming messages; keep the shadow in step
            canvas.scale(-1f, 1f, bf.midX, bf.midY)
        }
        img.drawInRect(canvas, rect, bubbleShadowPaint)
        canvas.restore()
    }

    private val bubbleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = android.graphics.PorterDuffColorFilter(Color.BLACK, android.graphics.PorterDuff.Mode.SRC_IN)
        alpha = 26
    }

    override fun drawInContext(canvas: Canvas) {
        drawBubbleShadow(canvas)
        val prog = swipeProgress
        if (prog <= 0f) return
        val bf = bubbleFrame
        val cx = if (message.side == Side.IN) bf.maxX + 22f else bf.minX - 22f
        val cy = bf.midY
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
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            alpha = (255f * prog).toInt()
        }
        // soft shadow so the arrow reads over the wallpaper
        setShadowLayerCompat(paint)
        canvas.drawPath(p, paint)
        canvas.restore()
    }

    private fun setShadowLayerCompat(paint: Paint) {
        paint.setShadowLayer(4f, 0f, 2f, Color.argb(70, 0, 0, 0))
    }
}
