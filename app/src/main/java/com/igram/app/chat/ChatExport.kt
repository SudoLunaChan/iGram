package com.igram.app.chat

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Reads a Telegram Desktop "Export chat history" JSON file (the format that carries
 * `"type": "chat_export"`) and turns it into the model this screen already draws.
 *
 * No dependencies: org.json ships with Android.
 */
object ChatExport {

    /** Request code for the one-time import (handled in MainActivity). */
    const val PICK_REQUEST = 41

    /** A document picker that accepts the export file, from anywhere the user keeps it. */
    fun pickerIntent(): android.content.Intent =
        android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                android.content.Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/octet-stream")
            )
            // Android hides files with an unknown MIME type otherwise: the export is
            // plain JSON, but some file managers report it as octet-stream or text.
        }

    class Dialog(
        val dialogId: Long,
        val title: String,
        val messages: MutableList<ChatMessage>
    )

    /** For a private build: app/src/main/assets/chats/<file>.json */
    fun fromAssets(context: Context, path: String): Dialog? = runCatching {
        context.assets.open(path).bufferedReader().use { parse(it.readText()) }
    }.getOrNull()

    fun fromFile(file: File): Dialog? =
        runCatching { parse(file.readText()) }.getOrNull()

    /**
     * Where an imported export lives. Kept in the app's private dir on purpose: a chat
     * export is the user's own conversation, and it must never be a build input that
     * ends up in the repository.
     */
    fun cachedFile(context: Context): File = File(context.filesDir, "chats.json")

    /** Copy a document picked with ACTION_OPEN_DOCUMENT, then parse it. */
    fun importFrom(context: Context, uri: android.net.Uri): Dialog? = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader().readText()
        } ?: return null
        val dialog = parse(text)
        cachedFile(context).writeText(text)
        dialog
    }.getOrNull()

    fun load(context: Context): Dialog? =
        cachedFile(context).takeIf { it.exists() }?.let { fromFile(it) }
            ?: fromAssets(context, "chats/chat.json")

    private class Raw(
        val id: Long,
        val dateSec: Long,
        val fromName: String,
        val out: Boolean,
        val text: String?,
        val replyTo: Long?,
        val media: String?,
        val editDate: Long?
    )

    fun parse(json: String): Dialog {
        val root = JSONObject(json)
        val title = root.optString("title", "Telegram")
        val arr = root.optJSONArray("messages") ?: return Dialog(0, title, mutableListOf())

        val raws = ArrayList<Raw>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            raws += Raw(
                id = o.optLong("id"),
                dateSec = o.optLong("date"),
                fromName = o.optString("from_name", ""),
                // `out` is authoritative; do not infer it from from_id.
                out = o.optBoolean("out", false),
                text = o.optString("text", "").takeIf { it.isNotEmpty() },
                replyTo = o.optLong("reply_to_msg_id", 0L).takeIf { it > 0L },
                media = o.optString("media", "").takeIf { it.isNotEmpty() },
                editDate = o.optLong("edit_date", 0L).takeIf { it > 0L }
            )
        }

        // The exporter's array order is not reliable (a later id can appear before an
        // earlier one when two messages share a second), so order by id, then date.
        raws.sortWith(compareBy({ it.id }, { it.dateSec }))

        val byId = raws.associateBy { it.id }
        val out = ArrayList<ChatMessage>(raws.size)

        for (r in raws) {
            val m = ChatMessage(
                id = r.id.toString(),
                side = if (r.out) Side.OUT else Side.IN,
                text = r.text,
                timeMs = r.dateSec * 1000L,
                status = if (r.out) SendStatus.READ else SendStatus.SENT
            )

            // A reply to a message outside the export window is dropped, as iOS drops it:
            // the bubble is drawn without a quote block rather than with an empty one.
            val target = r.replyTo?.let { byId[it] }
            if (target != null) {
                m.quoteAuthor = if (target.out) null else target.fromName
                m.quoteText = target.text ?: mediaLabel(target.media)
            }

            when (r.media) {
                "photo" -> {
                    // No dimensions in the export and no file next to it: use the 3:4
                    // fallback the fixtures use. When the export carries its `photos/`
                    // folder, read the real bitmap and set these from it instead.
                    m.photoWidthDp = 210f
                    m.photoHeightDp = 280f
                }
                "document" -> {
                    // TODO: a real file bubble (icon + name + size). For now the file name
                    // is drawn as text so the row is not empty.
                    if (m.text == null) m.text = r.text ?: "Document"
                }
            }

            out += m
        }
        return Dialog(root.optLong("dialog_id"), title, out)
    }

    private fun mediaLabel(media: String?): String? = when (media) {
        "photo" -> "Photo"
        "document" -> "File"
        "voice", "audio" -> "Voice message"
        else -> null
    }
}
