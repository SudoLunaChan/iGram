package com.igram.app.chat

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Day separators. The screen used to draw one hard-coded "Today" pill and nothing else:
 * with a real export (messages from several days) every bubble sat under a label that was
 * simply wrong, and there was no way to see where one day ended.
 */
object Days {

    /** Stable key for the calendar day of [ms], in the device's time zone. */
    fun key(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }

    private fun startOfDay(offsetDays: Int): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, offsetDays)
    }

    /** "Today", "Yesterday", or the date in the device locale (e.g. ۱۵ آذر ۱۴۰۵). */
    fun label(ms: Long): String {
        val day = key(ms)
        if (day == key(startOfDay(0).timeInMillis)) return "Today"
        if (day == key(startOfDay(-1).timeInMillis)) return "Yesterday"
        // Telegram-iOS shows the date, without the year, for anything inside this year.
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ms }
        val pattern = if (then.get(Calendar.YEAR) == now.get(Calendar.YEAR)) "d MMMM" else "d MMMM yyyy"
        return try {
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
        } catch (t: Throwable) {
            SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(ms))
        }
    }
}
