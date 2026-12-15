package com.igram.app.chat

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import com.igram.app.R
import com.igram.app.framework.NSTextAlignment
import com.igram.app.framework.UIButton
import com.igram.app.framework.UIFont
import com.igram.app.framework.UIImage
import com.igram.app.framework.UILabel
import com.igram.app.framework.UITextField
import com.igram.app.framework.UIView
import com.igram.app.framework.CGPoint
import com.igram.app.framework.CGRect
import com.igram.app.framework.CGSize
import com.igram.app.framework.UIColor
import com.igram.app.framework.animateScale
import kotlin.math.max

/**
 * ChatTextInputPanelView — structure and metrics mirror ChatTextInputPanelNode
 * (internal insets 5/12/4/11, field capsule min-height 35, panel min-height 44,
 * attach circle at left, emoji/mic/send at the field's right edge).
 * The panel is glass: translucent background over the wallpaper.
 */
open class ChatTextInputPanelView(context: Context) : UIView(context) {

    // ---- reply bar ----
    private val replyBarView = UIView(context).apply {
        backgroundColor = UIColor(Color.argb(240, 242, 242, 242))
    }
    private val replyAccentView = UIView(context).apply {
        backgroundColor = UIColor(IgTheme.accent)
        cornerRadius = 1f
    }
    private val replyAuthorLabel = UILabel(context).apply {
        font = UIFont.systemFont(13f, UIFont.Weight.MEDIUM)
        textColor = UIColor(IgTheme.accent)
        numberOfLines = 1
    }
    private val replyPreviewLabel = UILabel(context).apply {
        font = UIFont.systemFont(13f)
        textColor = UIColor(Color.argb(128, 0, 0, 0))
        numberOfLines = 1
        textAlignment = NSTextAlignment.LEFT
    }
    private val replyCloseButton = UIButton(context).apply {
        title = "\u2715"
        titleColor = UIColor(Color.argb(102, 0, 0, 0))
        font = UIFont.systemFont(15f)
    }

    // ---- input row ----
    private val attachButton = UIButton(context).apply {
        backgroundColor = UIColor(Color.argb(184, 255, 255, 255))
        cornerRadius = 20f
        borderWidth = 0.5f
        borderColor = UIColor(Color.argb(20, 0, 0, 0))
        image = uiImage(R.drawable.attach)
    }

    val field = UITextField(context).apply {
        backgroundColor = UIColor(IgTheme.fieldBg)
        cornerRadius = 17.5f
        borderWidth = 0.5f
        borderColor = UIColor(IgTheme.fieldStroke)
        placeholder = "Message"
        placeholderColor = UIColor(IgTheme.placeholder)
        fieldTextColor = UIColor(IgTheme.textPrimary)
        fontSizeSp = IgTheme.inputTextSize
        maxLinesLimit = 5
        val d = densityFx
        editText.setPadding((12 * d).toInt(), (7 * d).toInt(), (84 * d).toInt(), (7 * d).toInt())
        editText.imeOptions = EditorInfo.IME_ACTION_SEND
        editText.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
    }

    private val emojiButton = UIButton(context).apply {
        image = uiImage(R.drawable.smile)
    }
    private val micButton = UIButton(context).apply {
        image = uiImage(R.drawable.mic)
    }

    /** Blue circle send button replacing the mic (spring pop-in like iOS). */
    open class SendButtonView(context: Context) : UIView(context) {
        var onTap: (() -> Unit)? = null
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun drawInContext(canvas: Canvas) {
            val bs = boundsSize
            val r = minOf(bs.width, bs.height) / 2f
            paint.color = IgTheme.accent
            paint.style = Paint.Style.FILL
            canvas.drawCircle(bs.width / 2f, bs.height / 2f, r, paint)
            val cx = bs.width / 2f
            val cy = bs.height / 2f
            val s = r / 15f
            val p = Path()
            p.moveTo(cx, cy + 7f * s)
            p.lineTo(cx, cy - 6.5f * s)
            p.moveTo(cx - 5.8f * s, cy - 0.8f * s)
            p.lineTo(cx, cy - 6.5f * s)
            p.lineTo(cx + 5.8f * s, cy - 0.8f * s)
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.4f * s
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(p, paint)
        }

        override fun handleTouchEvent(ev: MotionEvent): Boolean {
            return when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> true
                MotionEvent.ACTION_UP -> {
                    if (pointInside(CGPoint(ev.x / densityFx, ev.y / densityFx))) onTap?.invoke()
                    true
                }
                else -> true
            }
        }
    }

    val sendButton = SendButtonView(context).apply {
        isHidden = true
        transform = com.igram.app.framework.CGAffineTransform.makeScale(0.2f, 0.2f)
    }

    var onSend: ((String) -> Unit)? = null
    var onReplyClosed: (() -> Unit)? = null

    var replyVisible: Boolean = false
        private set

    private val separatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        backgroundColor = UIColor(IgTheme.panelGlass)
        addSubview(replyBarView)
        replyBarView.addSubview(replyAccentView)
        replyBarView.addSubview(replyAuthorLabel)
        replyBarView.addSubview(replyPreviewLabel)
        replyBarView.addSubview(replyCloseButton)
        replyBarView.isHidden = true
        addSubview(attachButton)
        addSubview(field)
        addSubview(emojiButton)
        addSubview(micButton)
        addSubview(sendButton)

        field.textChangedListener = { text ->
            updateSendButton(text.isNotBlank())
            setNeedsLayout()
        }
        field.editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendCurrent()
                true
            } else {
                false
            }
        }
        sendButton.onTap = { sendCurrent() }
        replyCloseButton.addTarget(object : com.igram.app.framework.ObjCObject() {
            init {
                addMethod("panelReplyClosed:") {
                    onReplyClosed?.invoke()
                }
            }
        }, "panelReplyClosed:")
        attachButton.addTarget(object : com.igram.app.framework.ObjCObject() {
            init {
                addMethod("panelAttach:") {
                    android.widget.Toast.makeText(context, "Attach", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }, "panelAttach:")
        micButton.addTarget(object : com.igram.app.framework.ObjCObject() {
            init {
                addMethod("panelMic:") {
                    android.widget.Toast.makeText(context, "Hold to record", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }, "panelMic:")
        emojiButton.addTarget(object : com.igram.app.framework.ObjCObject() {
            init {
                addMethod("panelEmoji:") {
                    android.widget.Toast.makeText(context, "Emoji", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }, "panelEmoji:")
    }

    private fun uiImage(resId: Int): UIImage? {
        val bmp = try {
            BitmapFactory.decodeResource(resources, resId)
        } catch (e: Exception) {
            null
        } ?: return null
        return UIImage(bmp, densityFx)
    }

    fun showReply(author: String, preview: String) {
        replyVisible = true
        replyBarView.isHidden = false
        replyAuthorLabel.text = author
        replyPreviewLabel.text = preview
        setNeedsLayout()
        requestLayout()
    }

    fun hideReply() {
        replyVisible = false
        replyBarView.isHidden = true
        setNeedsLayout()
        requestLayout()
    }

    fun focusInput() {
        field.requestKeyboardFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.showSoftInput(field.editText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    fun currentText(): String = field.text

    fun clearText() {
        field.clear()
    }

    private fun sendCurrent() {
        val text = field.text.trim()
        if (text.isEmpty()) return
        field.clear()
        Feedback.commit()
        onSend?.invoke(text)
    }

    private fun updateSendButton(hasText: Boolean) {
        micButton.isHidden = hasText
        if (hasText) {
            if (sendButton.isHidden) {
                sendButton.isHidden = false
                sendButton.transform = com.igram.app.framework.CGAffineTransform.makeScale(0.2f, 0.2f)
            }
            animateScale(sendButton, 1f, 260L, fromScale = sendButton.transform.a, curve = com.igram.app.chat.Curves::system)
        } else {
            if (!sendButton.isHidden) {
                animateScale(sendButton, 0.2f, 180L, fromScale = sendButton.transform.a, curve = com.igram.app.chat.Curves::system) {
                    sendButton.isHidden = true
                }
            }
        }
    }

    private fun computeFieldHeightDp(): Float {
        val et = field.editText
        val lines = max(1, et.lineCount)
        val lhDp = if (densityFx > 0) et.lineHeight / densityFx else 21f
        val content = lines * lhDp + 14f
        return content.coerceIn(IgTheme.fieldMinHeight, IgTheme.fieldMinHeight + 4f * 21f)
    }

    override fun sizeThatFits(size: CGSize): CGSize {
        val replyH = if (replyVisible) 45f else 0f
        val fieldH = computeFieldHeightDp()
        val rowH = max(IgTheme.panelMinHeight, fieldH + 9f)
        return CGSize(size.width, replyH + rowH)
    }

    override fun layoutSubviews() {
        val w = boundsSize.width
        val panelH = boundsSize.height
        var y = 0f
        if (replyVisible) {
            replyBarView.frame = CGRect(0f, 0f, w, 45f)
            replyAccentView.frame = CGRect(14f, 8f, 2f, 29f)
            replyAuthorLabel.frame = CGRect(25f, 6f, max(0f, w - 25f - 42f), 16f)
            replyPreviewLabel.frame = CGRect(25f, 23f, max(0f, w - 25f - 42f), 16f)
            replyCloseButton.frame = CGRect(w - 42f, 7.5f, 30f, 30f)
            y = 45f
        }
        val fieldH = computeFieldHeightDp()
        val fieldY = panelH - 4.5f - fieldH
        val fieldX = 54f
        val fieldW = max(0f, w - fieldX - 8f)
        attachButton.frame = CGRect(8f, panelH - 42f, 40f, 40f)
        field.frame = CGRect(fieldX, fieldY, fieldW, fieldH)
        val btnY = fieldY + (fieldH - 35f) / 2f
        emojiButton.frame = CGRect(fieldX + fieldW - 81f, btnY, 40f, 35f)
        micButton.frame = CGRect(fieldX + fieldW - 41f, btnY, 40f, 35f)
        sendButton.frame = CGRect(fieldX + fieldW - 36f, fieldY + fieldH - 32.5f, 30f, 30f)
        super.layoutSubviews()
    }

    override fun drawInContext(canvas: Canvas) {
        // top separator (panelSeparator, 0.5pt)
        separatorPaint.color = IgTheme.panelSeparator
        val w = boundsSize.width
        canvas.drawRect(0f, 0f, w, 0.75f, separatorPaint)
        if (replyVisible) {
            separatorPaint.color = Color.argb(31, 0, 0, 0)
            canvas.drawRect(0f, 45f, w, 45.5f, separatorPaint)
        }
    }
}
