package com.igram.app.framework

import android.content.Context
import android.graphics.Typeface
import android.util.Log

/**
 * The app's single typeface family, loaded from assets/fonts.
 *
 * Why Vazirmatn and not a Latin-only font: this port is read in Persian, and a
 * Latin-only family leaves every Persian glyph to the platform's Naskh fallback, which
 * is the single biggest difference from the SF Arabic that Telegram iOS uses. Vazirmatn
 * carries Latin and Arabic script in one metric-compatible family, so a mixed line
 * ("باشه ok") keeps one rhythm. Licensed under the SIL OFL 1.1 — see assets/fonts/OFL.txt.
 */
object Fonts {

    enum class Weight { REGULAR, MEDIUM, SEMIBOLD }

    private var regular: Typeface? = null
    private var medium: Typeface? = null
    private var semibold: Typeface? = null

    var loaded: Boolean = false
        private set

    fun init(context: Context) {
        if (loaded) return
        regular = load(context, "fonts/Vazirmatn-Regular.ttf")
        medium = load(context, "fonts/Vazirmatn-Medium.ttf")
        semibold = load(context, "fonts/Vazirmatn-SemiBold.ttf")
        loaded = regular != null
        Log.d("iGram", "fonts: loaded=$loaded")
    }

    private fun load(context: Context, path: String): Typeface? = try {
        Typeface.createFromAsset(context.assets, path)
    } catch (t: Throwable) {
        Log.w("iGram", "font $path: ${t.message}")
        null
    }

    fun of(weight: Weight): Typeface = when (weight) {
        Weight.REGULAR -> (regular ?: Typeface.DEFAULT)
        Weight.MEDIUM -> (medium ?: regular ?: Typeface.DEFAULT)
        Weight.SEMIBOLD -> (semibold ?: medium ?: regular ?: Typeface.DEFAULT)
    }
}
