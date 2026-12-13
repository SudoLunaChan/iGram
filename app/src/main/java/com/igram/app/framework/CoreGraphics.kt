package com.igram.app.framework

import kotlin.math.abs

/**
 * CoreGraphics geometry types, mirroring the iOS API names used by the Swift sources
 * (CGPoint/CGSize/CGRect/UIEdgeInsets/CGAffineTransform). All values in dp.
 */
data class CGPoint(var x: Float = 0f, var y: Float = 0f) {
    operator fun plus(o: CGPoint) = CGPoint(x + o.x, y + o.y)
    operator fun minus(o: CGPoint) = CGPoint(x - o.x, y - o.y)
    fun offsetBy(dx: Float, dy: Float) = CGPoint(x + dx, y + dy)
    companion object {
        val zero = CGPoint(0f, 0f)
    }
}

data class CGSize(var width: Float = 0f, var height: Float = 0f) {
    companion object {
        val zero = CGSize(0f, 0f)
    }
}

data class CGRect(var origin: CGPoint = CGPoint.zero, var size: CGSize = CGSize.zero) {
    constructor(x: Float, y: Float, w: Float, h: Float) : this(CGPoint(x, y), CGSize(w, h))

    var x: Float
        get() = origin.x
        set(v) { origin.x = v }
    var y: Float
        get() = origin.y
        set(v) { origin.y = v }
    var width: Float
        get() = size.width
        set(v) { size.width = v }
    var height: Float
        get() = size.height
        set(v) { size.height = v }

    val minX: Float get() = origin.x
    val minY: Float get() = origin.y
    val maxX: Float get() = origin.x + size.width
    val maxY: Float get() = origin.y + size.height
    val midX: Float get() = origin.x + size.width / 2f
    val midY: Float get() = origin.y + size.height / 2f

    fun insetBy(dx: Float, dy: Float) = CGRect(
        origin.x + dx, origin.y + dy,
        size.width - 2f * dx, size.height - 2f * dy
    )

    fun insetBy(insets: UIEdgeInsets) = CGRect(
        origin.x + insets.left, origin.y + insets.top,
        size.width - insets.left - insets.right,
        size.height - insets.top - insets.bottom
    )

    fun offsetBy(dx: Float, dy: Float) = CGRect(origin.x + dx, origin.y + dy, size.width, size.height)

    fun union(o: CGRect): CGRect {
        val x0 = minOf(minX, o.minX)
        val y0 = minOf(minY, o.minY)
        val x1 = maxOf(maxX, o.maxX)
        val y1 = maxOf(maxY, o.maxY)
        return CGRect(x0, y0, x1 - x0, y1 - y0)
    }

    fun intersection(o: CGRect): CGRect {
        val x0 = maxOf(minX, o.minX)
        val y0 = maxOf(minY, o.minY)
        val x1 = minOf(maxX, o.maxX)
        val y1 = minOf(maxY, o.maxY)
        return if (x1 < x0 || y1 < y0) CGRect(0f, 0f, 0f, 0f) else CGRect(x0, y0, x1 - x0, y1 - y0)
    }

    fun containsPoint(p: CGPoint): Boolean =
        p.x in minX..maxX && p.y in minY..maxY

    fun isEmpty(): Boolean = size.width <= 0f || size.height <= 0f

    companion object {
        val zero = CGRect()
    }
}

data class UIEdgeInsets(var top: Float = 0f, var left: Float = 0f, var bottom: Float = 0f, var right: Float = 0f) {
    companion object {
        val zero = UIEdgeInsets()
    }
}

/** 2D affine transform [a b; c d; tx ty], as in CGAffineTransform. */
data class CGAffineTransform(
    var a: Float = 1f, var b: Float = 0f,
    var c: Float = 0f, var d: Float = 1f,
    var tx: Float = 0f, var ty: Float = 0f
) {
    fun concatenating(o: CGAffineTransform): CGAffineTransform = CGAffineTransform(
        a = a * o.a + b * o.c,
        b = a * o.b + b * o.d,
        c = c * o.a + d * o.c,
        d = c * o.b + d * o.d,
        tx = tx * o.a + ty * o.c + o.tx,
        ty = tx * o.b + ty * o.d + o.ty
    )

    fun translatedBy(x: Float, y: Float) = concatenating(CGAffineTransform(tx = x, ty = y))
    fun scaledBy(sx: Float, sy: Float) = concatenating(CGAffineTransform(a = sx, d = sy))

    fun applyTo(point: CGPoint): CGPoint = CGPoint(
        a * point.x + c * point.y + tx,
        b * point.x + d * point.y + ty
    )

    fun isIdentity(): Boolean =
        abs(a - 1f) < 1e-6f && abs(d - 1f) < 1e-6f && abs(b) < 1e-6f &&
            abs(c) < 1e-6f && abs(tx) < 1e-6f && abs(ty) < 1e-6f

    companion object {
        val identity = CGAffineTransform()
        fun makeScale(sx: Float, sy: Float) = CGAffineTransform(a = sx, d = sy)
        fun makeTranslation(tx: Float, ty: Float) = CGAffineTransform(tx = tx, ty = ty)
    }
}
