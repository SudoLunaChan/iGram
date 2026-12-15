package com.igram.app.chat

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * The delivery glyphs, as paths instead of Unicode characters.
 *
 * A "✓" from the system font brings Roboto's angles, its weight and its side bearings with
 * it, which is why it never lines up with the 11pt timestamp beside it. Apple draws a
 * 1.7pt round-capped stroke; the numbers below reproduce that in dp, with the glyph's
 * bottom sitting on the text baseline so it can be drawn next to the time without a
 * second vertical rule.
 */
enum class TickKind { CLOCK, SINGLE, DOUBLE }

object Ticks {

    const val HEIGHT: Float = 11f

    private const val STROKE = 1.7f
    private const val CLOCK_STROKE = 1.15f

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val path = Path()

    fun widthDp(kind: TickKind): Float = when (kind) {
        TickKind.CLOCK -> 11f
        TickKind.SINGLE -> 11.2f
        TickKind.DOUBLE -> 16.4f
    }

    fun draw(canvas: Canvas, left: Float, baseline: Float, kind: TickKind, color: Int) {
        when (kind) {
            TickKind.CLOCK -> drawClock(canvas, left, baseline, color)
            TickKind.SINGLE -> drawTick(canvas, left, baseline, color)
            TickKind.DOUBLE -> {
                drawTick(canvas, left, baseline, color)
                drawTick(canvas, left + 6.1f, baseline, color)
            }
        }
    }

    private fun drawTick(canvas: Canvas, x: Float, baseline: Float, color: Int) {
        stroke.color = color
        stroke.strokeWidth = STROKE
        path.reset()
        path.moveTo(x + 1f, baseline - 4.3f)
        path.lineTo(x + 4.1f, baseline - 1.1f)
        path.lineTo(x + 10.3f, baseline - 9.5f)
        canvas.drawPath(path, stroke)
    }

    private fun drawClock(canvas: Canvas, x: Float, baseline: Float, color: Int) {
        stroke.color = color
        stroke.strokeWidth = CLOCK_STROKE
        val cx = x + 5.5f
        val cy = baseline - 5.5f
        canvas.drawCircle(cx, cy, 5.2f, stroke)
        canvas.drawLine(cx, cy - 3.1f, cx, cy + 0.3f, stroke)
        canvas.drawLine(cx, cy + 0.3f, cx + 2.7f, cy + 1.7f, stroke)
    }
}
