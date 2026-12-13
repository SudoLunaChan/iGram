package com.igram.app.chat

import kotlin.math.abs

/**
 * Motion curves ported from Telegram-iOS:
 *  - system spring fallback: bezier(0.23, 1.0, 0.32, 1.0)  (ListViewAnimation.swift)
 *  - easeInOut:              bezier(0.42, 0, 0.58, 1)
 *  - easeIn:                 bezier(0.42, 0, 1, 1)
 *  - slide (ComponentTransition.Curve.slide): custom(0.33, 0.52, 0.25, 0.99)
 */
object Curves {

    fun linear(t: Float): Float = t.coerceIn(0f, 1f)
    fun easeInOut(t: Float): Float = bezierPoint(0.42f, 0f, 0.58f, 1f, t)
    fun easeIn(t: Float): Float = bezierPoint(0.42f, 0f, 1f, 1f, t)
    fun system(t: Float): Float = bezierPoint(0.23f, 1.0f, 0.32f, 1.0f, t)
    fun slide(t: Float): Float = bezierPoint(0.33f, 0.52f, 0.25f, 0.99f, t)

    private fun bezierCoord(t: Float, p1: Float, p2: Float): Float {
        val mt = 1f - t
        return 3f * mt * mt * t * p1 + 3f * mt * t * t * p2 + t * t * t
    }

    /** Solves x(t)=x for the cubic bezier, then returns y (source: bezierPoint). */
    fun bezierPoint(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        var lo = 0f
        var hi = 1f
        var t = x
        repeat(24) {
            val cx = bezierCoord(t, c1x, c2x)
            if (abs(cx - x) < 1e-6f) return bezierCoord(t, c1y, c2y)
            if (cx < x) lo = t else hi = t
            t = (lo + hi) / 2f
        }
        return bezierCoord(t, c1y, c2y)
    }
}

fun clampFloat(v: Float, lo: Float, hi: Float): Float = minOf(maxOf(v, lo), hi)
fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t
