package com.igram.app.chat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Literal port of `messageBubbleImage(...)` from Telegram-iOS
 * (TelegramPresentationData/Sources/ChatMessageBubbleImages.swift).
 *
 * The source builds, per (radii, fill, stroke, variant):
 *   1. a "form" bitmap   — body path + tail lens + connector, notch ellipse erased (.copy clear)
 *   2. an "outline" bitmap — expanded body stroke, tail erase, seam, and a separate
 *      bubble-tail pass clipped to the lower half of the bottom ellipse
 * then composites fill clipped by the form and stroke clipped by the outline, and
 * stretch-draws the 43x37pt result at frame.insetBy(-1,-1) with cap 18.
 *
 * This port reproduces that pipeline with Android bitmaps + PorterDuff modes and draws
 * the result with an equivalent nine-slice. Bitmaps are cached per variant, exactly like
 * the iOS `DrawingContext` results cached by the theme.
 *
 * Coordinate notes: generation happens in dp space on a density-scaled canvas.
 * The source draws in a y-up CGContext and flips; Android draws y-down, so all rects
 * below are the source rects mirrored vertically — identical final geometry.
 */
object BubbleImages {

    data class Radii(val tl: Float, val tr: Float, val bl: Float, val br: Float, val tail: Boolean)

    /** messageBubbleArguments(): merge state -> corner radii + tail (outgoing orientation). */
    fun radiiFor(merge: MergeState, media: Boolean): Radii {
        val main = IgTheme.mainRadius
        val aux = IgTheme.auxiliaryRadius
        val base = when (merge) {
            MergeState.SINGLE -> Radii(main, main, main, main, tail = true)
            MergeState.FIRST -> Radii(main, main, main, aux, tail = false)
            MergeState.MIDDLE -> Radii(main, aux, main, aux, tail = false)
            MergeState.LAST -> Radii(main, aux, main, main, tail = true)
        }
        if (!media) return base
        val m = IgTheme.mediaRadius
        val mm = IgTheme.mediaMergedRadius
        return Radii(
            tl = m, tr = m,
            bl = if (merge == MergeState.SINGLE || merge == MergeState.LAST) m else mm,
            br = if (merge == MergeState.SINGLE || merge == MergeState.LAST) m else mm,
            tail = base.tail
        )
    }

    private class BubbleBitmaps(val fill: Bitmap, val outline: Bitmap)

    private const val IMAGE_W = 43f // additionalInset*2 + strokeInset*2 + innerSize.width (39)
    private const val IMAGE_H = 37f // additionalInset*2 + strokeInset*2 + innerSize.height (33)
    private const val FIXED_MAIN_DIAMETER = 33f

    private val cache = HashMap<String, BubbleBitmaps>()

    /**
     * Draws the bubble (fill + outline) into rect (0,0)..(w+2, h+2) in dp.
     * Caller must translate the canvas to (bubbleX-1, bubbleY-1) and scale by density.
     */
    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        radii: Radii,
        incoming: Boolean,
        fillColor: Int,
        strokeColor: Int,
        density: Float
    ) {
        val key = "${radii.tl}|${radii.tr}|${radii.bl}|${radii.br}|${radii.tail}|$fillColor|$strokeColor|$density"
        val bitmaps = cache[key] ?: generate(radii, fillColor, strokeColor, density).also { cache[key] = it }
        canvas.save()
        if (incoming) {
            // The source mirrors the composite for incoming bubbles.
            canvas.translate(w + 2f, 0f)
            canvas.scale(-1f, 1f)
        }
        drawNineSlice(canvas, bitmaps.fill, w + 2f, h + 2f, density)
        drawNineSlice(canvas, bitmaps.outline, w + 2f, h + 2f, density)
        canvas.restore()
    }

    // stretchableImage(leftCapWidth: 18, topCapHeight: 18) equivalent:
    // src x: [0,18) [18,19) [19,43)  ->  dst x: [0,18) [18,W-24) [W-24,W]
    // src y: [0,18) [18,19) [19,37)  ->  dst y: [0,18) [18,H-18) [H-18,H]
    private fun drawNineSlice(canvas: Canvas, bmp: Bitmap, totalW: Float, totalH: Float, density: Float) {
        val srcX = floatArrayOf(0f, 18f, 19f, IMAGE_W)
        val dstX = floatArrayOf(0f, 18f, totalW - 24f, totalW)
        val srcY = floatArrayOf(0f, 18f, 19f, IMAGE_H)
        val dstY = floatArrayOf(0f, 18f, totalH - 18f, totalH)
        for (ry in 0 until 3) {
            for (rx in 0 until 3) {
                val src = Rect(
                    (srcX[rx] * density).roundToInt(), (srcY[ry] * density).roundToInt(),
                    (srcX[rx + 1] * density).roundToInt(), (srcY[ry + 1] * density).roundToInt()
                )
                val dst = RectF(dstX[rx], dstY[ry], dstX[rx + 1], dstY[ry + 1])
                if (dst.width() > 0f && dst.height() > 0f) {
                    canvas.drawBitmap(bmp, src, dst, null)
                }
            }
        }
    }

    private fun newBitmap(density: Float): Bitmap =
        Bitmap.createBitmap(ceil(IMAGE_W * density).toInt(), ceil(IMAGE_H * density).toInt(), Bitmap.Config.ARGB_8888)

    private fun scaledCanvas(bmp: Bitmap, density: Float): Canvas =
        Canvas(bmp).apply {
            scale(density, density)
            translate(2f, 2f) // additionalInset(1) + strokeInset(1)
        }

    private fun generate(radii: Radii, fillColor: Int, strokeColor: Int, density: Float): BubbleBitmaps {
        val pixel = 1f / density // UIScreenPixel in dp
        val borderWidth = pixel + 0.25f
        val borderOffset = if (density == 2f) -0.125f + pixel / 2f else -0.125f

        // Source ellipses in form space (33x33 at origin).
        val bottomEllipse = RectF(24f, 16f, 24f + 27f, 16f + 17f) // (24,16,27,17)
        val topEllipse = RectF(33f, 14f, 33f + 23f, 14f + 21f) // (33,14,23,21)
        val d = FIXED_MAIN_DIAMETER

        val bodyPath = roundedRectPath(0f, 0f, d, d, radii.tl, radii.tr, radii.bl, radii.br)

        // ---------- form bitmap ----------
        val formBmp = newBitmap(density)
        val formCanvas = scaledCanvas(formBmp, density)
        val blackFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
        formCanvas.drawPath(bodyPath, blackFill)
        if (radii.tail) {
            formCanvas.drawPath(lensPath(bottomEllipse), blackFill)
            // connector rect: (d/2, floor(d/2)) size (d/2, ceil(midY)-floor(d/2))
            formCanvas.drawRect(d / 2f, 16f, d, 25f, blackFill)
            // .copy clear of the top ellipse
            blackFill.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            formCanvas.drawOval(topEllipse, blackFill)
            blackFill.xfermode = null
        }

        // ---------- outline bitmap ----------
        val outlineBmp = newBitmap(density)
        val oc = scaledCanvas(outlineBmp, density)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF000000.toInt()
            style = Paint.Style.STROKE
            strokeWidth = borderWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // expanded body stroke (borderOffset expansion), as in the source
        val bo = borderOffset
        val expandedBody = roundedRectPath(
            -bo, -bo, d + 2f * bo, d + 2f * bo,
            maxOf(0f, radii.tl + 2f * bo), maxOf(0f, radii.tr + 2f * bo),
            maxOf(0f, radii.bl + 2f * bo), maxOf(0f, radii.br + 2f * bo)
        )
        oc.drawPath(expandedBody, strokePaint)

        if (radii.tail) {
            // erase the tail interior from the outline (.copy clear sampler)
            strokePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            strokePaint.style = Paint.Style.FILL
            oc.drawPath(lensPath(bottomEllipse), strokePaint)
            oc.drawRect(16f, 16.5f, 16f + 16.5f + borderWidth, 25.5f, strokePaint)
            strokePaint.xfermode = null
            strokePaint.style = Paint.Style.STROKE
            // seam where the body edge becomes the tail
            val outlineBottom = expandRect(bottomEllipse, -bo)
            oc.drawLine(d + bo, d / 2f, d + bo, outlineBottom.centerY(), strokePaint)

            // bubble-tail pass on its own bitmap
            val tailBmp = newBitmap(density)
            val tc = scaledCanvas(tailBmp, density)
            tc.drawPath(lensArcPath(outlineBottom), strokePaint)
            // erase the inner top ellipse (.copy clear)
            val innerTop = insetRect(topEllipse, bo)
            strokePaint.style = Paint.Style.FILL
            strokePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            tc.drawOval(innerTop, strokePaint)
            // erase the body area (.copy clear fillPath)
            tc.drawPath(bodyPath, strokePaint)
            // clip to bottomEllipse insetBy(-1,-1), lower half only (bottomEllipseMask), stroke inner arc
            tc.save()
            tc.clipPath(ovalPath(expandRect(bottomEllipse, 1f)))
            tc.clipRect(0f, bottomEllipse.centerY(), IMAGE_W, IMAGE_H)
            strokePaint.style = Paint.Style.STROKE
            strokePaint.xfermode = null
            tc.drawOval(innerTop, strokePaint)
            tc.restore()

            // composite tail pass onto the outline
            oc.save()
            oc.translate(-2f, -2f)
            oc.drawBitmap(tailBmp, 0f, 0f, null)
            oc.restore()
        }

        // ---------- final composites (SrcIn tint, like the source's clip+fill) ----------
        val fillBmp = tintBySource(formBmp, fillColor, density)
        val outlineFinalBmp = tintBySource(outlineBmp, strokeColor, density)
        if (formBmp !== fillBmp) formBmp.recycle()
        if (outlineBmp !== outlineFinalBmp) outlineBmp.recycle()
        return BubbleBitmaps(fillBmp, outlineFinalBmp)
    }

    private fun tintBySource(src: Bitmap, color: Int, density: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(src, 0f, 0f, null)
        val p = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            this.color = color
        }
        c.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), p)
        return out
    }

    private fun expandRect(r: RectF, by: Float): RectF =
        RectF(r.left - by, r.top - by, r.right + by, r.bottom + by)

    private fun insetRect(r: RectF, by: Float): RectF =
        RectF(r.left + by, r.top + by, r.right - by, r.bottom - by)

    private fun ovalPath(r: RectF): Path = Path().apply { addOval(r, Path.Direction.CW) }

    /** Lower lens: quad (minX,midY) ctrl(minX,maxY) -> (midX,maxY), quad ctrl(maxX,maxY) -> (maxX,midY). */
    private fun lensPath(e: RectF): Path {
        val p = Path()
        p.moveTo(e.left, e.centerY())
        p.quadTo(e.left, e.bottom, e.centerX(), e.bottom)
        p.quadTo(e.right, e.bottom, e.right, e.centerY())
        p.close()
        return p
    }

    /** Open lower arc of the lens (stroke only). */
    private fun lensArcPath(e: RectF): Path {
        val p = Path()
        p.moveTo(e.left, e.centerY())
        p.quadTo(e.left, e.bottom, e.centerX(), e.bottom)
        p.quadTo(e.right, e.bottom, e.right, e.centerY())
        return p
    }

    private fun roundedRectPath(x: Float, y: Float, w: Float, h: Float, tl: Float, tr: Float, bl: Float, br: Float): Path {
        val maxR = minOf(w, h) / 2f
        val rtl = tl.coerceIn(0f, maxR)
        val rtr = tr.coerceIn(0f, maxR)
        val rbl = bl.coerceIn(0f, maxR)
        val rbr = br.coerceIn(0f, maxR)
        val p = Path()
        p.moveTo(x, y + rtl)
        if (rtl > 0f) p.arcTo(RectF(x, y, x + 2f * rtl, y + 2f * rtl), 180f, 90f, false) else p.lineTo(x, y)
        p.lineTo(x + w - rtr, y)
        if (rtr > 0f) p.arcTo(RectF(x + w - 2f * rtr, y, x + w, y + 2f * rtr), 270f, 90f, false) else p.lineTo(x + w, y)
        p.lineTo(x + w, y + h - rbr)
        if (rbr > 0f) p.arcTo(RectF(x + w - 2f * rbr, y + h - 2f * rbr, x + w, y + h), 0f, 90f, false) else p.lineTo(x + w, y + h)
        p.lineTo(x + rbl, y + h)
        if (rbl > 0f) p.arcTo(RectF(x, y + h - 2f * rbl, x + 2f * rbl, y + h), 90f, 90f, false) else p.lineTo(x, y + h)
        p.close()
        return p
    }
}
