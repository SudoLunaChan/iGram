package com.igram.app

import android.app.Activity
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.igram.app.chat.ChatListView
import com.igram.app.chat.ChatMessage
import com.igram.app.chat.IgTheme
import com.igram.app.chat.SendStatus
import com.igram.app.chat.Side
import com.igram.app.chat.autoReplies
import kotlin.random.Random

/**
 * iGram — native Android port of the Telegram iOS chat screen.
 * The chat list itself is a custom View (ChatListView); chrome (nav bar, input panel)
 * uses platform views laid out programmatically. No third-party dependencies.
 */
class MainActivity : Activity() {

    private lateinit var chatList: ChatListView
    private lateinit var statusText: TextView
    private lateinit var editText: EditText
    private lateinit var micButton: ImageButton
    private lateinit var sendButton: ImageView
    private lateinit var replyBar: LinearLayout
    private lateinit var replyAuthor: TextView
    private lateinit var replyPreview: TextView
    private lateinit var inputPanel: LinearLayout

    private var replyTarget: ChatMessage? = null
    private val handler = Handler(Looper.getMainLooper())
    private val density: Float get() = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(IgTheme.wallpaperColors[1])
        }

        // ---------------- navigation bar (glass) ----------------
        val navContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        navContainer.setBackgroundColor(IgTheme.navGlass)
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44f)
            )
        }
        val backButton = navIconButton(R.drawable.ic_back) {
            Toast.makeText(this, "Back", Toast.LENGTH_SHORT).show()
        }
        val backParams = LinearLayout.LayoutParams(dp(48f), LinearLayout.LayoutParams.MATCH_PARENT)
        navRow.addView(backButton, backParams)

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameText = TextView(this).apply {
            text = "Maya"
            textSize = IgTheme.navTitleSize
            setTextColor(Color.BLACK)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        statusText = TextView(this).apply {
            text = "online"
            textSize = IgTheme.navSubtitleSize
            setTextColor(IgTheme.accent)
            gravity = Gravity.CENTER
        }
        titleColumn.addView(nameText)
        titleColumn.addView(statusText)
        navRow.addView(titleColumn)

        val searchButton = navIconButton(R.drawable.ic_search) {
            Toast.makeText(this, "Search", Toast.LENGTH_SHORT).show()
        }
        navRow.addView(searchButton, LinearLayout.LayoutParams(dp(44f), LinearLayout.LayoutParams.MATCH_PARENT))
        val moreButton = navIconButton(R.drawable.ic_more) {
            Toast.makeText(this, "More", Toast.LENGTH_SHORT).show()
        }
        navRow.addView(moreButton, LinearLayout.LayoutParams(dp(44f), LinearLayout.LayoutParams.MATCH_PARENT))
        navContainer.addView(navRow)
        navContainer.addView(View(this).apply {
            setBackgroundColor(IgTheme.navSeparator)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
        })
        root.addView(navContainer)

        // ---------------- chat list ----------------
        chatList = ChatListView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            listener = object : ChatListView.Listener {
                override fun onReplyRequested(message: ChatMessage) {
                    showReplyBar(message)
                }
            }
        }
        root.addView(chatList)

        // ---------------- reply bar ----------------
        replyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.argb(240, 242, 242, 242))
            setPadding(dp(14f), 0, dp(12f), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(45f)
            )
        }
        val accentBar = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(1f).toFloat()
                setColor(IgTheme.accent)
            }
            layoutParams = LinearLayout.LayoutParams(dp(2f), dp(29f))
        }
        replyBar.addView(accentBar)
        val replyTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also {
                it.leftMargin = dp(9f)
            }
        }
        replyAuthor = TextView(this).apply {
            textSize = 13f
            setTextColor(IgTheme.accent)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }
        replyPreview = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.argb(128, 0, 0, 0))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        replyTexts.addView(replyAuthor)
        replyTexts.addView(replyPreview)
        replyBar.addView(replyTexts)
        val replyClose = TextView(this).apply {
            text = "\u2715"
            textSize = 16f
            setTextColor(Color.argb(102, 0, 0, 0))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f))
            setOnClickListener { clearReply() }
        }
        replyBar.addView(replyClose)
        root.addView(replyBar)

        // ---------------- input panel (glass) ----------------
        inputPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(IgTheme.panelGlass)
        }
        inputPanel.addView(View(this).apply {
            setBackgroundColor(IgTheme.panelSeparator)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
        })
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(8f), dp(5f), dp(8f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val attachButton = ImageButton(this).apply {
            setImageResource(R.drawable.attach)
            background = resources.getDrawable(R.drawable.bg_attach, theme)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(IgTheme.inputIcon, PorterDuff.Mode.SRC_IN)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).also {
                it.bottomMargin = dp(2f)
                it.rightMargin = dp(6f)
            }
            setOnClickListener { Toast.makeText(this@MainActivity, "Attach", Toast.LENGTH_SHORT).show() }
        }
        inputRow.addView(attachButton)

        // field capsule
        val field = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(17.5f).toFloat()
                setColor(IgTheme.fieldBg)
                setStroke(1, IgTheme.fieldStroke)
            }
            minimumHeight = dp(IgTheme.fieldMinHeight)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        editText = EditText(this).apply {
            hint = "Message"
            setHintTextColor(IgTheme.placeholder)
            setTextColor(Color.BLACK)
            textSize = IgTheme.inputTextSize
            background = null
            isSingleLine = false
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(12f), dp(7f), dp(4f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    sendCurrent()
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateSendButton(s?.isNotBlank() == true)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        field.addView(editText)

        val emojiButton = ImageButton(this).apply {
            setImageResource(R.drawable.smile)
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(IgTheme.inputIcon, PorterDuff.Mode.SRC_IN)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(35f))
            setOnClickListener { Toast.makeText(this@MainActivity, "Emoji", Toast.LENGTH_SHORT).show() }
        }
        field.addView(emojiButton)

        micButton = ImageButton(this).apply {
            setImageResource(R.drawable.mic)
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(IgTheme.inputIcon, PorterDuff.Mode.SRC_IN)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(35f))
            setOnClickListener { Toast.makeText(this@MainActivity, "Hold to record", Toast.LENGTH_SHORT).show() }
        }
        field.addView(micButton)

        sendButton = ImageView(this).apply {
            setImageResource(R.drawable.ic_send)
            background = resources.getDrawable(R.drawable.bg_send, theme)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            visibility = View.GONE
            scaleX = 0.2f
            scaleY = 0.2f
            val lp = LinearLayout.LayoutParams(dp(30f), dp(30f))
            lp.rightMargin = dp(5f)
            lp.topMargin = dp(2.5f)
            lp.bottomMargin = dp(2.5f)
            layoutParams = lp
            setOnClickListener { sendCurrent() }
        }
        field.addView(sendButton)
        inputRow.addView(field)
        inputPanel.addView(inputRow)
        root.addView(inputPanel)

        setContentView(root)

        // edge-to-edge insets (targetSdk 35): pad root top, panel bottom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.setOnApplyWindowInsetsListener { view, insets ->
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(sys.left, sys.top, sys.right, 0)
                inputPanel.setPadding(0, 0, 0, sys.bottom)
                insets
            }
            window.decorView.requestApplyInsets()
        }
    }

    private fun navIconButton(iconRes: Int, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconRes)
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setOnClickListener { onClick() }
        }
    }

    private fun updateSendButton(hasText: Boolean) {
        if (hasText) {
            micButton.visibility = View.GONE
            if (sendButton.visibility != View.VISIBLE) {
                sendButton.visibility = View.VISIBLE
                sendButton.scaleX = 0.2f
                sendButton.scaleY = 0.2f
            }
            sendButton.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(OvershootInterpolator(1.5f))
                .start()
        } else {
            micButton.visibility = View.VISIBLE
            sendButton.animate()
                .scaleX(0.2f)
                .scaleY(0.2f)
                .setDuration(180)
                .withEndAction { sendButton.visibility = View.GONE }
                .start()
        }
    }

    private fun showReplyBar(message: ChatMessage) {
        replyTarget = message
        replyAuthor.text = if (message.side == Side.IN) "Maya" else "You"
        replyPreview.text = message.previewText()
        replyBar.visibility = View.VISIBLE
        editText.requestFocus()
    }

    private fun clearReply() {
        replyTarget = null
        replyBar.visibility = View.GONE
    }

    private fun sendCurrent() {
        val text = editText.text.toString().trim()
        if (text.isEmpty()) return
        val reply = replyTarget
        val msg = ChatMessage(
            id = "u" + System.currentTimeMillis(),
            side = Side.OUT,
            text = text,
            timeMs = System.currentTimeMillis(),
            status = SendStatus.SENDING,
            quoteAuthor = if (reply != null) (if (reply.side == Side.IN) "Maya" else "You") else null,
            quoteText = reply?.previewText()
        )
        clearReply()
        editText.text.clear()
        chatList.addMessage(msg)

        handler.postDelayed({
            msg.status = SendStatus.SENT
            chatList.refreshLayout()
        }, 380)
        handler.postDelayed({
            msg.status = SendStatus.READ
            chatList.refreshLayout()
        }, 1150)

        handler.postDelayed({ statusText.text = "typing\u2026" }, 1500)
        handler.postDelayed({
            statusText.text = "online"
            val replyText = autoReplies[Random.nextInt(autoReplies.size)]
            chatList.addIncoming(
                ChatMessage(
                    id = "r" + System.currentTimeMillis(),
                    side = Side.IN,
                    text = replyText,
                    timeMs = System.currentTimeMillis()
                )
            )
        }, 2900L + Random.nextInt(400))
    }
}
