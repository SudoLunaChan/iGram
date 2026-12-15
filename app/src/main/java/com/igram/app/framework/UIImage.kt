package com.igram.app.framework

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.roundToInt

/**
 * UIImage equivalent: a bitmap plus a point scale. `stretchableImage(withLeftCapWidth:
 * topCapHeight:)` returns a resizable variant drawn nine-slice style, exactly like
 * `UIImage.stretchableImage` used by Telegram's bubble images.
 */
class UIImage(val bitmap: Bitmap, val scale: Float = 1f) {

    val size: CGSize get() = CGSize(bitmap.width / scale, bitmap.height / scale)

    var leftCap: Float? = null
        private set
    var topCap: Float? = null
        private set

    val isResizable: Boolean get() = leftCap != null && topCap != null

    fun stretchableImage(leftCapWidth: Float, topCapHeight: Float): UIImage {
        val copy = UIImage(bitmap, scale)
        copy.leftCap = leftCapWidth
        copy.topCap = topCapHeight
        return copy
    }

    /** Draws into [rect] (dp, canvas already density-scaled). */
    fun drawInRect(canvas: Canvas, rect: CGRect) {
        drawInRect(canvas, rect, null)
    }

    /** Same, with a paint: alpha/color-filter let the same shape be reused as a shadow. */
    fun drawInRect(canvas: Canvas, rect: CGRect, paint: Paint?) {
        val lc = leftCap
        val tc = topCap
        if (lc != null && tc != null) {
            drawNineSlice(canvas, bitmap, rect, lc, tc, scale, paint)
        } else {
            canvas.drawBitmap(bitmap, null, RectF(rect.minX, rect.minY, rect.maxX, rect.maxY), paint)
        }
    }

    companion object {
        /**
         * stretchableImage semantics: source columns [0,leftCap) [leftCap,leftCap+1)
         * [leftCap+1,srcW) map to [0,leftCap) [leftCap,dstW-rightCap) [dstW-rightCap,dstW),
         * same vertically. All inputs in dp; bitmap pixels handled via [scale].
         */
        fun drawNineSlice(
            canvas: Canvas,
            bmp: Bitmap,
            dst: CGRect,
            leftCap: Float,
            topCap: Float,
            scale: Float,
            paint: Paint? = null
        ) {
            val srcW = bmp.width / scale
            val srcH = bmp.height / scale
            val rightCap = srcW - (leftCap + 1f)
            val bottomCap = srcH - (topCap + 1f)
            val srcX = floatArrayOf(0f, leftCap, leftCap + 1f, srcW)
            val dstX = floatArrayOf(dst.minX, dst.minX + leftCap, dst.maxX - rightCap, dst.maxX)
            val srcY = floatArrayOf(0f, topCap, topCap + 1f, srcH)
            val dstY = floatArrayOf(dst.minY, dst.minY + topCap, dst.maxY - bottomCap, dst.maxY)
            for (ry in 0 until 3) {
                for (rx in 0 until 3) {
                    val dw = dstX[rx + 1] - dstX[rx]
                    val dh = dstY[ry + 1] - dstY[ry]
                    if (dw <= 0f || dh <= 0f) continue
                    val src = Rect(
                        (srcX[rx] * scale).roundToInt(), (srcY[ry] * scale).roundToInt(),
                        (srcX[rx + 1] * scale).roundToInt(), (srcY[ry + 1] * scale).roundToInt()
                    )
                    val dstR = RectF(dstX[rx], dstY[ry], dstX[rx] + dw, dstY[ry] + dh)
                    canvas.drawBitmap(bmp, src, dstR, paint)
                }
            }
        }
    }
}
