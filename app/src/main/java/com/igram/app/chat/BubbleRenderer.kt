package com.igram.app.chat

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Bubble form renderer — port of `messageBubbleImage(...)` from Telegram-iOS
 * (TelegramPresentationData/Sources/ChatMessageBubbleImages.swift).
 *
 * The source draws a 43x37pt bitmap: a 33x33pt form at image (2,2), a 6pt tail column,
 * a bottom-right tail (bottom ellipse minus top ellipse), and a ~0.583pt outline, then
 * stretch-draws it at frame.insetBy(-1,-1) with stretchableImage(leftCap:18, topCap:18).
 * The stretch column is uniform, so drawing the same path at the final size is exact —
 * and avoids nine-patch resampling softening the outline.
 *
 * All coordinates are in dp in the source's *canvas* space: canvas origin == frame (-1,-1),
 * canvas size == (W+2) x (H+2). Callers translate by (bubbleX-1, bubbleY-1) and scale the
 * canvas by display density before calling [draw].
 */
object BubbleRenderer {

    data class Radii(val tl: Float, val tr: Float, val bl: Float, val br: Float, val tail: Boolean)

    /** messageBubbleArguments(): merge state -> corner radii + tail. Outgoing orientation. */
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

    private fun mx(x: Float, w: Float): Float = if (x < 19f) x else x + w - 41f
    private fun my(y: Float, h: Float): Float = if (y < 19f) y else y + h - 35f

    private data class BodyRect(val x: Float, val y: Float, val w: Float, val h: Float)
    private data class Lens(val x: Float, val midX: Float, val midY: Float, val rightX: Float, val bottomY: Float)
    private data class Notch(val cx: Float, val cy: Float, val rx: Float, val ry: Float)
    private data class Shape(
        val body: BodyRect,
        val lens: Lens,
        val notch: Notch,
        val connX: Float, val connY: Float, val connW: Float, val connH: Float,
        val seamTop: Float, val seamBottom: Float
    )

    private fun shape(w: Float, h: Float): Shape {
        val bx = mx(2f, w)
        val by = my(2f, h)
        val br = mx(35f, w)
        val bb = my(35f, h)
        return Shape(
            body = BodyRect(bx, by, br - bx, bb - by),
            lens = Lens(
                x = mx(26f, w),
                midX = mx(39.5f, w),
                midY = my(26.5f, h),
                rightX = mx(53f, w),
                bottomY = my(35f, h)
            ),
            notch = Notch(cx = mx(46.5f, w), cy = my(26.5f, h), rx = 11.5f, ry = 10.5f),
            connX = mx(18.5f, w),
            connY = my(18f, h),
            connW = br - mx(18.5f, w),
            connH = my(27f, h) - my(18f, h),
            seamTop = my(18.5f, h),
            seamBottom = my(26.5f, h)
        )
    }

    private fun roundedRectPath(b: BodyRect, r: Radii): Path {
        val maxR = minOf(b.w, b.h) / 2f
        val tl = r.tl.coerceIn(0f, maxR)
        val tr = r.tr.coerceIn(0f, maxR)
        val bl = r.bl.coerceIn(0f, maxR)
        val br = r.br.coerceIn(0f, maxR)
        val x = b.x
        val y = b.y
        val w = b.w
        val h = b.h
        val p = Path()
        p.moveTo(x, y + tl)
        if (tl > 0f) p.arcTo(RectF(x, y, x + 2f * tl, y + 2f * tl), 180f, 90f, false) else p.lineTo(x, y)
        p.lineTo(x + w - tr, y)
        if (tr > 0f) p.arcTo(RectF(x + w - 2f * tr, y, x + w, y + 2f * tr), 270f, 90f, false) else p.lineTo(x + w, y)
        p.lineTo(x + w, y + h - br)
        if (br > 0f) p.arcTo(RectF(x + w - 2f * br, y + h - 2f * br, x + w, y + h), 0f, 90f, false) else p.lineTo(x + w, y + h)
        p.lineTo(x + bl, y + h)
        if (bl > 0f) p.arcTo(RectF(x, y + h - 2f * bl, x + 2f * bl, y + h), 90f, 90f, false) else p.lineTo(x, y + h)
        p.closePath()
        return p
    }

    private fun lensPath(a: Lens): Path {
        val p = Path()
        p.moveTo(a.x, a.midY)
        p.quadTo(a.x, a.bottomY, a.midX, a.bottomY)
        p.quadTo(a.rightX, a.bottomY, a.rightX, a.midY)
        p.closePath()
        return p
    }

    private fun notchPath(b: Notch): Path {
        val p = Path()
        p.addOval(RectF(b.cx - b.rx, b.cy - b.ry, b.cx + b.rx, b.cy + b.ry), Path.Direction.CW)
        return p
    }

    private fun connectorPath(s: Shape): Path {
        val p = Path()
        p.addRect(s.connX, s.connY, s.connX + s.connW, s.connY + s.connH, Path.Direction.CW)
        return p
    }

    /**
     * Draws fill + outline. [density] is the display density (for the 1/scale + 0.25pt
     * outline width). Canvas must already be translated to (bubbleX-1, bubbleY-1) in dp.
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
        val s = shape(w, h)
        canvas.save()
        if (incoming) {
            canvas.translate(w + 2f, 0f)
            canvas.scale(-1f, 1f)
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        val body = roundedRectPath(s.body, radii)

        // ---- fill: body (+ tail lens/connector) minus the notch ellipse ----
        val form = Path(body)
        if (radii.tail) {
            form.addPath(connectorPath(s))
            form.addPath(lensPath(s.lens))
            form.op(notchPath(s.notch), Path.Op.DIFFERENCE)
        }
        canvas.drawPath(form, fillPaint)

        // ---- outline ----
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = 1f / density + 0.25f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(body, strokePaint)

        if (radii.tail) {
            // Cover body strokes that fall inside the tail mass, then draw the tail's own edges.
            val tailForm = Path()
            tailForm.addPath(connectorPath(s))
            tailForm.addPath(lensPath(s.lens))
            tailForm.op(notchPath(s.notch), Path.Op.DIFFERENCE)
            canvas.drawPath(tailForm, fillPaint)

            val rightEdge = s.body.x + s.body.w
            canvas.drawLine(rightEdge, s.seamTop, rightEdge, s.seamBottom, strokePaint)

            canvas.save()
            canvas.clipRect(0f, s.lens.midY, w + 2f, h + 2f)
            canvas.drawPath(lensPath(s.lens), strokePaint)
            val n = s.notch
            canvas.drawOval(RectF(n.cx - n.rx, n.cy - n.ry, n.cx + n.rx, n.cy + n.ry), strokePaint)
            canvas.restore()
        }
        canvas.restore()
    }
}
