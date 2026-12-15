package com.igram.app

import android.app.Application
import com.igram.app.chat.Feedback
import com.igram.app.framework.Fonts

class IgramApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Typefaces and the vibrator are process-wide; loading them once here keeps every
        // paint and every haptic on the same setup.
        Fonts.init(this)
        Feedback.init(this)
    }
}
