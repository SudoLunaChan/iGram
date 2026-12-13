package com.igram.app.chat

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Side { IN, OUT }

/** Visual merge state of a bubble inside a run (see BubbleRenderer.radiiFor). */
enum class MergeState { SINGLE, FIRST, MIDDLE, LAST }

enum class SendStatus { SENDING, SENT, READ }

class Reaction(val emojiKey: String, var count: Int, var mine: Boolean = false)

class ChatMessage(
    val id: String,
    val side: Side,
    var text: String? = null,
    var quoteAuthor: String? = null,
    var quoteText: String? = null,
    var voiceDurationSec: Int = 0, // >0 => voice message
    var photoWidthDp: Float = 0f, // >0 => photo message with these display dims
    var photoHeightDp: Float = 0f,
    var timeMs: Long = System.currentTimeMillis(),
    var status: SendStatus = SendStatus.SENT,
    val reactions: MutableList<Reaction> = mutableListOf()
) {
    val isVoice: Boolean get() = voiceDurationSec > 0
    val isPhoto: Boolean get() = photoWidthDp > 0f
    val hasQuote: Boolean get() = quoteText != null

    /** Short text used for reply previews / copy. */
    fun previewText(): String = when {
        text != null -> text!!
        isVoice -> "Voice message"
        isPhoto -> "Photo"
        else -> ""
    }
}

object EmojiGlyphs {
    // Unicode escapes keep the source ASCII-safe; Android renders them with Noto Color Emoji.
    val heart: String = "\u2764\uFE0F"
    val fire: String = "\uD83D\uDD25"
    val laugh: String = "\uD83D\uDE02"
    val wow: String = "\uD83D\uDE2E"
    val sad: String = "\uD83D\uDE22"
    val party: String = "\uD83C\uDF89"

    val keys: List<String> = listOf("heart", "fire", "laugh", "wow", "sad", "party")

    fun glyph(key: String): String = when (key) {
        "heart" -> heart
        "fire" -> fire
        "laugh" -> laugh
        "wow" -> wow
        "sad" -> sad
        "party" -> party
        else -> heart
    }
}

private val timeFormat = SimpleDateFormat("HH:mm", Locale.US)

fun formatTime(ms: Long): String = timeFormat.format(Date(ms))

private fun atHourMin(hour: Int, minute: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, hour)
    cal.set(Calendar.MINUTE, minute)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

private var fixtureSeq = 0
private fun fid(): String = "f${fixtureSeq++}"

/** Demo conversation mirroring the spike fixtures (same grouping/merge cases). */
fun createFixtures(): MutableList<ChatMessage> {
    fixtureSeq = 0
    return mutableListOf(
        ChatMessage(fid(), Side.IN, text = "Hey! Did you get the design files I sent over?", timeMs = atHourMin(21, 4)),
        ChatMessage(fid(), Side.OUT, text = "Yes, just opened them.", timeMs = atHourMin(21, 5), status = SendStatus.READ),
        ChatMessage(fid(), Side.IN, text = "The motion feels so smooth on my side.", timeMs = atHourMin(21, 6)),
        ChatMessage(fid(), Side.IN, text = "Especially how the bubble pops in when you hit send.", timeMs = atHourMin(21, 6)),
        ChatMessage(
            fid(), Side.IN, voiceDurationSec = 7, timeMs = atHourMin(21, 7),
            reactions = mutableListOf(Reaction("heart", 1))
        ),
        ChatMessage(
            fid(), Side.OUT, timeMs = atHourMin(21, 8), status = SendStatus.READ,
            quoteAuthor = "Maya",
            quoteText = "The motion feels so smooth on my side.",
            text = "That is the spring curve: 0.36s on a 0.23 / 1.0 / 0.32 / 1.0 bezier, with the list moving up by exactly one row height."
        ),
        ChatMessage(
            fid(), Side.IN, timeMs = atHourMin(21, 9),
            text = "And the scroll? It does not feel like Android at all. It slows down the longer you drag, and it snaps back with that tiny bounce at the bottom."
        ),
        ChatMessage(
            fid(), Side.OUT, timeMs = atHourMin(21, 12), status = SendStatus.READ,
            photoWidthDp = 210f, photoHeightDp = 280f
        ),
        ChatMessage(
            fid(), Side.OUT, timeMs = atHourMin(21, 13), status = SendStatus.READ,
            text = "Try long-pressing one of the messages.",
            reactions = mutableListOf(Reaction("fire", 2))
        )
    )
}

val autoReplies: List<String> = listOf(
    "That is exactly the point of the port: same numbers, same feel.",
    "The bubble is a path, not a nine-patch, so it stays sharp at any size.",
    "Try a slow drag and release: the tail of the momentum is 0.998 per millisecond.",
    "Reactions, quote, long press — all of it is the real geometry from the iOS source.",
    "Now drag to the very bottom and pull: that rubber band is UIScrollView's 0.55 coefficient."
)
