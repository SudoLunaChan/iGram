package com.igram.app.chat

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import com.igram.app.framework.CGAffineTransform
import com.igram.app.framework.CGPoint
import com.igram.app.framework.CGRect
import com.igram.app.framework.CGSize
import com.igram.app.framework.NSTextAlignment
import com.igram.app.framework.ObjCObject
import com.igram.app.framework.UIButton
import com.igram.app.framework.UIFont
import com.igram.app.framework.UIGestureRecognizer
import com.igram.app.framework.UILongPressGestureRecognizer
import com.igram.app.framework.UIPanGestureRecognizer
import com.igram.app.framework.UIScrollView
import com.igram.app.framework.UITapGestureRecognizer
import com.igram.app.framework.UIColor
import com.igram.app.framework.UILabel
import com.igram.app.framework.UIView
import com.igram.app.framework.UIViewController
import com.igram.app.framework.animateScale
import kotlin.math.abs

// =====================================================================================
// Wallpaper (gradient + stand-in doodle pattern; the real pattern asset is server-side)
// =====================================================================================
private class WallpaperView(context: Context) : UIView(context) {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun drawInContext(canvas: Canvas) {
        val w = boundsSize.width
        val h = boundsSize.height
        if (w <= 0f || h <= 0f) return
        val grad = LinearGradient(0f, 0f, w * 0.55f, h, IgTheme.wallpaperColors, null, Shader.TileMode.CLAMP)
        fillPaint.shader = grad
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        strokePaint.color = Color.argb(38, 255, 255, 255)
        strokePaint.strokeWidth = 1.6f
        var seed = 7
        fun rnd(): Float {
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            return (seed % 1000) / 1000f
        }
        var row = 0
        var gy = -40f
        while (gy < h + 80f) {
            var gx = -40f + (row % 2) * 70f
            while (gx < w + 80f) {
                val t = rnd()
                val s = 10f + rnd() * 10f
                when ((t * 4).toInt()) {
                    0 -> canvas.drawCircle(gx, gy, s * 0.7f, strokePaint)
                    1 -> {
                        val p = Path()
                        p.moveTo(gx - s, gy + s * 0.4f)
                        p.lineTo(gx, gy - s * 0.8f)
                        p.lineTo(gx + s, gy + s * 0.4f)
                        p.lineTo(gx - s, gy + s * 0.4f)
                        canvas.drawPath(p, strokePaint)
                    }
                    2 -> canvas.drawRect(gx - s * 0.6f, gy - s * 0.6f, gx + s * 0.6f, gy + s * 0.6f, strokePaint)
                    else -> drawStar(canvas, gx, gy, s)
                }
                gx += 150f
            }
            gy += 123f
            row++
        }
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val p = Path()
        for (i in 0 until 10) {
            val ang = (i * Math.PI / 5.0 - Math.PI / 2.0).toFloat()
            val rad = if (i % 2 == 0) s else s * 0.45f
            val x = cx + kotlin.math.cos(ang) * rad
            val y = cy + kotlin.math.sin(ang) * rad
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        canvas.drawPath(p, strokePaint)
    }
}

// =====================================================================================
// Date pill (today header + pinned variant)
// =====================================================================================
private class DatePillView(context: Context) : UIView(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint by lazy { UIFont.systemFont(13f, UIFont.Weight.MEDIUM).textPaint(UIColor.white) }

    /** "Today", "Yesterday" or a date; see Days.label. */
    var text: String = "Today"
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    fun measureWidth(): Float = textPaint.measureText(text) + 20f

    override fun drawInContext(canvas: Canvas) {
        val bs = boundsSize
        paint.color = IgTheme.datePillFill
        val rect = android.graphics.RectF(0f, 0f, bs.width, bs.height)
        canvas.drawRoundRect(rect, bs.height / 2f, bs.height / 2f, paint)
        val fm = textPaint.fontMetrics
        val tw = textPaint.measureText(text)
        canvas.drawText(text, (bs.width - tw) / 2f, bs.height / 2f - (fm.ascent + fm.descent) / 2f, textPaint)
    }
}

// =====================================================================================
// Navigation bar (44pt glass bar: back chevron, title/status, search, ellipsis)
// =====================================================================================
private class ChatNavigationBarView(context: Context) : UIView(context) {

    val backButton = UIButton(context)
    val searchButton = UIButton(context)
    val moreButton = UIButton(context)
    val nameLabel = UILabel(context).apply {
        text = "Maya"
        font = UIFont.systemFont(IgTheme.navTitleSize, UIFont.Weight.MEDIUM)
        textColor = UIColor.black
        textAlignment = NSTextAlignment.CENTER
    }
    val statusLabel = UILabel(context).apply {
        text = "online"
        font = UIFont.systemFont(IgTheme.navSubtitleSize)
        textColor = UIColor(IgTheme.accent)
        textAlignment = NSTextAlignment.CENTER
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        backgroundColor = UIColor(IgTheme.navGlass)
        addSubview(backButton)
        addSubview(searchButton)
        addSubview(moreButton)
        addSubview(nameLabel)
        addSubview(statusLabel)
    }

    override fun layoutSubviews() {
        val w = boundsSize.width
        backButton.frame = CGRect(0f, 0f, 48f, 44f)
        searchButton.frame = CGRect(w - 88f, 0f, 44f, 44f)
        moreButton.frame = CGRect(w - 44f, 0f, 44f, 44f)
        nameLabel.frame = CGRect(56f, 3f, maxOf(0f, w - 112f), 21f)
        statusLabel.frame = CGRect(56f, 24f, maxOf(0f, w - 112f), 16f)
        super.layoutSubviews()
    }

    override fun drawInContext(canvas: Canvas) {
        val w = boundsSize.width
        // separator
        linePaint.color = IgTheme.navSeparator
        linePaint.strokeWidth = 0.75f
        canvas.drawLine(0f, boundsSize.height - 0.5f, w, boundsSize.height - 0.5f, linePaint)

        val accent = IgTheme.accent
        // back chevron
        linePaint.color = accent
        linePaint.strokeWidth = 2.15f
        linePaint.strokeCap = Paint.Cap.ROUND
        linePaint.strokeJoin = Paint.Join.ROUND
        val chevron = Path()
        chevron.moveTo(31f, 13f)
        chevron.lineTo(25f, 22f)
        chevron.lineTo(31f, 31f)
        canvas.drawPath(chevron, linePaint)
        // search
        linePaint.strokeWidth = 1.9f
        canvas.drawCircle(w - 66f, 20f, 7.5f, linePaint)
        canvas.drawLine(w - 60.5f, 25.5f, w - 54f, 32f, linePaint)
        // ellipsis
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        for (i in 0 until 3) {
            canvas.drawCircle(w - 34f + i * 7f, 22f, 2.2f, fillP)
        }
    }
}

// =====================================================================================
// Root view: forwards layout to the controller (viewWillLayoutSubviews equivalent)
// =====================================================================================
private class ChatRootView(context: Context, private val controller: ChatViewController) : UIView(context) {
    override fun layoutSubviews() {
        val size = boundsSize
        if (size.width > 0f && size.height > 0f) {
            controller.layoutChat(size.width, size.height)
        }
        super.layoutSubviews()
    }
}

// =====================================================================================
// ChatViewController — owns nav bar, scroll view (message items), input panel.
// Gesture handling uses ObjC selectors, mirroring the Swift target/action pattern.
// =====================================================================================
class ChatViewController(context: Context) : UIViewController(context) {

    private val scrollView = UIScrollView(context)
    private val navBar = ChatNavigationBarView(context)
    private val inputPanel = ChatTextInputPanelView(context)
    private val wallpaperView = WallpaperView(context)
    private val pinnedPill = DatePillView(context)
    private val headerPill = DatePillView(context)

    /** Day separators between message runs, keyed by Days.key. */
    private val dayPills = HashMap<String, DatePillView>()

    private val itemViews = HashMap<String, ChatMessageBubbleItemView>()
    private val recognizerAttachedIds = HashSet<String>()

    /** The exported dialog, when one has been imported; fixtures only as a last resort. */
    private val dialog: ChatExport.Dialog? = ChatExport.load(context)
    private val messages: MutableList<ChatMessage> = dialog?.messages ?: createFixtures()

    /** Space the keyboard and the navigation bar take at the bottom, in dp. */
    private var bottomInsetDp: Float = 0f
    private var insetAnimator: ValueAnimator? = null

    private var replyTarget: ChatMessage? = null
    private var menuPopup: PopupWindow? = null
    private var lastLayoutWidth = 0f

    private val handler = Handler(Looper.getMainLooper())
    private fun dp(v: Float): Float = v * context.resources.displayMetrics.density

    init {
        addMethod("scrollViewDidScroll:") { updatePinnedPill() }
        addMethod("handleTap:") { args -> onTap(args[0] as UIGestureRecognizer) }
        addMethod("handleDoubleTap:") { args -> onDoubleTap(args[0] as UIGestureRecognizer) }
        addMethod("handleLongPress:") { args -> onLongPress(args[0] as UIGestureRecognizer) }
        addMethod("handleSwipeReply:") { args -> onSwipeReply(args[0] as UIPanGestureRecognizer) }
        addMethod("navBackTap:") { Toast.makeText(context, "Back", Toast.LENGTH_SHORT).show() }
        addMethod("navSearchTap:") { Toast.makeText(context, "Search", Toast.LENGTH_SHORT).show() }
        addMethod("navMoreTap:") {
            // "More" is what iOS puts the chat actions behind; the one action this port
            // needs there is loading a conversation: the export is imported once and kept
            // in the app's private storage, never in the repository.
            val activity = context as? android.app.Activity
            if (activity == null) {
                Toast.makeText(context, "Import needs the app window", Toast.LENGTH_SHORT).show()
            } else {
                runCatching { activity.startActivityForResult(ChatExport.pickerIntent(), ChatExport.PICK_REQUEST) }
                    .onFailure {
                        Toast.makeText(context, "No file picker available", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    override fun loadView() {
        view = ChatRootView(context, this)
    }

    override fun viewDidLoad() {
        view.addSubview(wallpaperView)
        view.addSubview(scrollView)
        view.addSubview(navBar)
        view.addSubview(inputPanel)
        view.addSubview(pinnedPill)
        pinnedPill.isHidden = true
        pinnedPill.alpha = 0f

        scrollView.contentView.addSubview(headerPill)
        scrollView.delegate = this

        navBar.backButton.addTarget(this, "navBackTap:")
        navBar.searchButton.addTarget(this, "navSearchTap:")
        navBar.moreButton.addTarget(this, "navMoreTap:")

        inputPanel.onSend = { text -> sendText(text) }
        inputPanel.onReplyClosed = { replyTarget = null }

        navBar.nameLabel.text = dialog?.title ?: "Maya"
        // A real export carries no presence information: iOS shows this for a contact
        // whose last-seen is hidden rather than a green "online" that is not true.
        navBar.statusLabel.text = if (dialog != null) "last seen recently" else "online"

        rebuildItems()
    }

    // ------------------------------------------------------------------ layout
    fun layoutChat(wDp: Float, hDp: Float) {
        wallpaperView.frame = CGRect(0f, 0f, wDp, hDp)
        navBar.frame = CGRect(0f, 0f, wDp, 44f)
        val bottom = bottomInsetDp
        val panelH = inputPanel.sizeThatFits(CGSize(wDp, 0f)).height
        inputPanel.frame = CGRect(0f, hDp - bottom - panelH, wDp, panelH)
        scrollView.frame = CGRect(0f, 44f, wDp, hDp - 44f - panelH - bottom)
        val pillW = pinnedPill.measureWidth()
        pinnedPill.frame = CGRect((wDp - pillW) / 2f, 50f, pillW, 25f)
        layoutContent(wDp)
    }

    /**
     * Called from the activity with the platform insets. iOS does not resize the screen
     * when the keyboard appears: the input panel and the list move up by exactly the
     * keyboard's height, on the system's curve. The window is adjustNothing, so this is
     * the only thing that moves, and nothing is ever drawn under the keyboard.
     */
    fun setBottomInsets(systemBarsPx: Int, imePx: Int) {
        val d = context.resources.displayMetrics.density
        if (d <= 0f) return
        val target = maxOf(systemBarsPx, imePx) / d
        if (abs(target - bottomInsetDp) < 0.5f) return
        insetAnimator?.cancel()
        val from = bottomInsetDp
        val distance = abs(target - from)
        insetAnimator = ValueAnimator.ofFloat(from, target).apply {
            duration = (200 + distance * 0.35f).toLong().coerceIn(200L, 320L)
            interpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)
            addUpdateListener {
                bottomInsetDp = it.animatedValue as Float
                relayout()
            }
            start()
        }
    }

    private fun relayout() {
        if (!isViewLoaded) return
        val d = context.resources.displayMetrics.density
        if (d <= 0f || view.width <= 0 || view.height <= 0) return
        layoutChat(view.width / d, view.height / d)
    }

    private fun mergeStates(): Map<String, MergeState> {
        val out = HashMap<String, MergeState>()
        fun joins(a: ChatMessage?, b: ChatMessage?): Boolean =
            a != null && b != null && a.side == b.side && a.isVoice == b.isVoice &&
                abs(b.timeMs - a.timeMs) < IgTheme.mergeWindowMs
        for (i in messages.indices) {
            val m = messages[i]
            val top = joins(messages.getOrNull(i - 1), m)
            val bottom = joins(m, messages.getOrNull(i + 1))
            out[m.id] = when {
                top && bottom -> MergeState.MIDDLE
                top -> MergeState.LAST
                bottom -> MergeState.FIRST
                else -> MergeState.SINGLE
            }
        }
        return out
    }

    private fun layoutContent(wDp: Float) {
        if (wDp <= 0f) return
        val merges = mergeStates()
        var y = 6f + IgTheme.dateHeaderHeight
        headerPill.text = Days.label(messages.firstOrNull()?.timeMs ?: System.currentTimeMillis())
        val headerW = headerPill.measureWidth()
        headerPill.frame = CGRect((wDp - headerW) / 2f, 6f + (IgTheme.dateHeaderHeight - 25f) / 2f, headerW, 25f)
        headerPill.applyOwnFrame()

        // One separator per day, created on demand and hidden when a day leaves the list.
        val usedDays = HashSet<String>()

        for ((index, msg) in messages.withIndex()) {
            val item = itemViews[msg.id] ?: continue
            item.mergeState = merges[msg.id] ?: MergeState.SINGLE
            val joinedTop = item.mergeState == MergeState.FIRST ||
                item.mergeState == MergeState.MIDDLE || item.mergeState == MergeState.LAST

            // A change of calendar day gets its own pill, exactly where the run breaks.
            if (index > 0 && Days.key(messages[index - 1].timeMs) != Days.key(msg.timeMs)) {
                val key = Days.key(msg.timeMs)
                usedDays.add(key)
                val pill = dayPills.getOrPut(key) {
                    DatePillView(context).also { scrollView.contentView.addSubview(it) }
                }
                pill.isHidden = false
                pill.text = Days.label(msg.timeMs)
                val pw = pill.measureWidth()
                y += IgTheme.bubbleDefaultSpacing
                pill.frame = CGRect((wDp - pw) / 2f, y + (IgTheme.dateHeaderHeight - 25f) / 2f, pw, 25f)
                pill.applyOwnFrame()
                y += IgTheme.dateHeaderHeight
            }

            y += if (index == 0 || !joinedTop) IgTheme.bubbleDefaultSpacing else 0f
            val h = item.measureItem(wDp)
            item.frame = CGRect(0f, y, wDp, h)
            item.applyOwnFrame()
            y += h
        }
        for ((key, pill) in dayPills) {
            if (key !in usedDays) pill.isHidden = true
        }
        scrollView.contentSize = CGSize(wDp, y + 12f)
        lastLayoutWidth = wDp
    }

    private fun relayoutKeepingPosition() {
        val wasAtBottom = scrollView.contentOffset.y >= scrollView.maxOffsetY() - 24f
        val oldY = scrollView.contentOffset.y
        val oldMax = scrollView.maxOffsetY()
        layoutContent(lastLayoutWidth)
        if (wasAtBottom) {
            scrollView.contentOffset = CGPoint(0f, scrollView.maxOffsetY())
        } else {
            val delta = scrollView.maxOffsetY() - oldMax
            scrollView.contentOffset = CGPoint(0f, (oldY + delta).coerceIn(0f, scrollView.maxOffsetY()))
        }
    }

    private fun updatePinnedPill() {
        val headerBottomViewport = 6f + IgTheme.dateHeaderHeight - scrollView.contentOffset.y
        val alpha = ((12f - headerBottomViewport) / 12f).coerceIn(0f, 1f)
        pinnedPill.alpha = alpha
        pinnedPill.isHidden = alpha <= 0.03f
    }

    // ------------------------------------------------------------------ items
    private fun rebuildItems() {
        val alive = HashSet<String>()
        for (msg in messages) {
            alive.add(msg.id)
            var item = itemViews[msg.id]
            if (item == null) {
                item = ChatMessageBubbleItemView(context, msg)
                itemViews[msg.id] = item
                scrollView.contentView.addSubview(item)
            }
            if (item.superview == null) {
                scrollView.contentView.addSubview(item)
            }
            if (msg.id !in recognizerAttachedIds) {
                recognizerAttachedIds.add(msg.id)
                val singleTap = UITapGestureRecognizer().apply { numberOfTapsRequired = 1 }
                singleTap.addTarget(this, "handleTap:")
                item.addGestureRecognizer(singleTap)

                val doubleTap = UITapGestureRecognizer().apply { numberOfTapsRequired = 2 }
                doubleTap.addTarget(this, "handleDoubleTap:")
                item.addGestureRecognizer(doubleTap)

                val longPress = UILongPressGestureRecognizer().apply { minimumPressDurationSec = 0.43 }
                longPress.addTarget(this, "handleLongPress:")
                item.addGestureRecognizer(longPress)

                val pan = UIPanGestureRecognizer().apply { claimHorizontalOnly = true }
                pan.addTarget(this, "handleSwipeReply:")
                item.addGestureRecognizer(pan)
            }
        }
        val removed = itemViews.keys.filter { it !in alive }
        for (id in removed) {
            val item = itemViews.remove(id) ?: continue
            (item.parent as? ViewGroup)?.removeView(item)
            recognizerAttachedIds.remove(id)
        }
    }

    // ------------------------------------------------------------------ gestures (ObjC selectors)
    private fun itemFor(recognizer: UIGestureRecognizer): ChatMessageBubbleItemView? =
        recognizer.attachedView as? ChatMessageBubbleItemView

    private fun onTap(recognizer: UIGestureRecognizer) {
        val item = itemFor(recognizer) ?: return
        val pt = recognizer.locationInView(item)
        // reaction pill?
        val footerPoint = CGPoint(pt.x - item.reactionsView.frame.x, pt.y - item.reactionsView.frame.y)
        val pill = item.reactionsView.pillAt(footerPoint)
        if (pill != null) {
            toggleReaction(item.message, pill)
            return
        }
        // voice play button?
        val voice = item.voiceContent
        if (voice != null) {
            val vp = CGPoint(pt.x - item.bubbleFrame.x, pt.y - item.bubbleFrame.y)
            if (voice.isOnPlay(vp)) voice.togglePlay()
        }
    }

    private fun onDoubleTap(recognizer: UIGestureRecognizer) {
        val item = itemFor(recognizer) ?: return
        val pt = recognizer.locationInView(item)
        toggleReaction(item.message, "heart")
        item.startBurst(pt)
        Springs.pop(item)
        Feedback.tick()
    }

    private fun onLongPress(recognizer: UIGestureRecognizer) {
        val item = itemFor(recognizer) ?: return
        openMenu(item)
        // iOS holds the bubble slightly above the list while the menu is up.
        Springs.lift(item, 1.02f)
        Feedback.longPress()
    }

    private fun onSwipeReply(recognizer: UIPanGestureRecognizer) {
        val item = itemFor(recognizer) ?: return
        val dir = if (item.message.side == Side.IN) 1f else -1f
        val d = (recognizer.translation.x * dir).coerceIn(0f, 72f)
        when (recognizer.state) {
            com.igram.app.framework.UIGestureRecognizerState.BEGAN,
            com.igram.app.framework.UIGestureRecognizerState.CHANGED -> {
                item.transform = CGAffineTransform.makeTranslation(dir * d * 0.72f, 0f)
                item.swipeProgress = (d / 48f).coerceIn(0f, 1f)
            }
            com.igram.app.framework.UIGestureRecognizerState.ENDED -> {
                val fromTx = item.transform.tx
                val wasArmed = d > 46f
                val anim = ValueAnimator.ofFloat(1f, 0f).apply {
                    duration = 320L
                    addUpdateListener { a ->
                        val v = a.animatedValue as Float
                        item.transform = CGAffineTransform.makeTranslation(fromTx * v, 0f)
                        item.swipeProgress = v * (d / 48f).coerceIn(0f, 1f)
                    }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            item.swipeProgress = 0f
                            item.transform = CGAffineTransform.identity
                        }
                    })
                }
                anim.start()
                if (wasArmed) {
                    try {
                        item.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    } catch (e: Exception) {
                    }
                    showReply(item.message)
                }
            }
            else -> Unit
        }
    }

    // ------------------------------------------------------------------ actions
    private fun toggleReaction(msg: ChatMessage, emojiKey: String) {
        val existing = msg.reactions.firstOrNull { it.emojiKey == emojiKey }
        if (existing != null) {
            if (existing.mine) {
                existing.count -= 1
                existing.mine = false
            } else {
                existing.count += 1
                existing.mine = true
            }
            if (existing.count <= 0) msg.reactions.remove(existing)
        } else {
            msg.reactions.add(Reaction(emojiKey, 1, mine = true))
        }
        relayoutKeepingPosition()
        itemViews[msg.id]?.reactionsView?.startPopAnimation()
        try {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (e: Exception) {
        }
    }

    private fun showReply(message: ChatMessage) {
        replyTarget = message
        val author = if (message.side == Side.IN) "Maya" else "You"
        inputPanel.showReply(author, message.previewText())
        view.setNeedsLayout()
        inputPanel.focusInput()
    }

    private fun addMessageAnimated(message: ChatMessage) {
        val wasAtBottom = scrollView.contentOffset.y >= scrollView.maxOffsetY() - 24f
        val oldContentH = scrollView.contentSize.height
        messages.add(message)
        rebuildItems()
        layoutContent(lastLayoutWidth)
        val item = itemViews[message.id]
        if (item != null) {
            item.transform = CGAffineTransform.makeScale(0.86f, 0.86f)
            animateScale(item, 1f, 340L, fromScale = 0.86f, curve = Curves::system)
        }
        if (wasAtBottom) {
            val growth = scrollView.contentSize.height - oldContentH
            val target = scrollView.maxOffsetY()
            scrollView.contentOffset = CGPoint(0f, maxOf(0f, target - growth))
            scrollView.setContentOffsetAnimated(CGPoint(0f, target))
        }
        updatePinnedPill()
    }

    private fun removeMessage(id: String) {
        messages.removeAll { it.id == id }
        rebuildItems()
        relayoutKeepingPosition()
    }

    private fun sendText(text: String) {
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
        replyTarget = null
        inputPanel.hideReply()
        view.setNeedsLayout()
        addMessageAnimated(msg)
        Feedback.commit()

        handler.postDelayed({
            msg.status = SendStatus.SENT
            relayoutKeepingPosition()
        }, 380)
        handler.postDelayed({
            msg.status = SendStatus.READ
            relayoutKeepingPosition()
            itemViews[msg.id]?.invalidate()
        }, 1150)

        // The echo below is a demo for the bundled fixtures. When a real export is loaded
        // there is nobody on the other end: inventing an answer would be a lie on screen.
        if (dialog != null) return

        handler.postDelayed({ navBar.statusLabel.text = "typing\u2026" }, 1500)
        handler.postDelayed({
            navBar.statusLabel.text = "online"
            val replyText = autoReplies[kotlin.random.Random.nextInt(autoReplies.size)]
            addMessageAnimated(
                ChatMessage(
                    id = "r" + System.currentTimeMillis(),
                    side = Side.IN,
                    text = replyText,
                    timeMs = System.currentTimeMillis()
                )
            )
        }, 2900L + kotlin.random.Random.nextInt(400))
    }

    // ------------------------------------------------------------------ context menu
    private fun openMenu(item: ChatMessageBubbleItemView) {
        val msg = item.message
        item.setHighlighted(true)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(6f).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16f)
                setColor(Color.argb(215, 250, 250, 250))
                setStroke(1, Color.argb(165, 255, 255, 255))
            }
        }

        val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22f)
                setColor(Color.argb(170, 255, 255, 255))
                setStroke(1, Color.argb(165, 255, 255, 255))
            }
            setPadding(dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt())
        }
        for (key in EmojiGlyphs.keys) {
            val tv = TextView(context).apply {
                text = EmojiGlyphs.glyph(key)
                textSize = 24f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(38f).toInt(), 1f)
                setOnClickListener {
                    closeMenu(item)
                    toggleReaction(msg, key)
                }
            }
            strip.addView(tv)
        }
        root.addView(
            strip,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also {
                it.bottomMargin = dp(6f).toInt()
            }
        )

        for (label in listOf("Reply", "Copy", "Pin", "Delete")) {
            val tv = TextView(context).apply {
                text = label
                textSize = 16.5f
                setTextColor(if (label == "Delete") Color.parseColor("#ff3b30") else Color.BLACK)
                setPadding(dp(14f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(12f).toInt())
                setOnClickListener {
                    closeMenu(item)
                    when (label) {
                        "Reply" -> showReply(msg)
                        "Copy" -> {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("message", msg.previewText()))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        }
                        "Pin" -> Toast.makeText(context, "Pinned", Toast.LENGTH_SHORT).show()
                        "Delete" -> removeMessage(msg.id)
                    }
                }
            }
            root.addView(
                tv,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }

        val popupWidth = dp(248f).toInt()
        val popup = PopupWindow(root, popupWidth, LinearLayout.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(10f)
            setOnDismissListener {
                item.setHighlighted(false)
                Springs.lift(item, 1f, damping = 0.9f)
                menuPopup = null
            }
        }
        menuPopup = popup

        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(popupWidth, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
        )
        val popupH = root.measuredHeight
        val loc = IntArray(2)
        item.getLocationOnScreen(loc)
        val density = context.resources.displayMetrics.density
        val bubbleLeftPx = loc[0] + item.bubbleFrame.x * density
        val bubbleTopPx = loc[1] + item.bubbleFrame.y * density
        val bubbleBottomPx = loc[1] + (item.bubbleFrame.y + item.bubbleFrame.height) * density
        var x = (bubbleLeftPx + item.bubbleFrame.width * density / 2f - popupWidth / 2f).toInt()
        val maxX = maxOf(dp(8f).toInt(), context.resources.displayMetrics.widthPixels - popupWidth - dp(8f).toInt())
        x = x.coerceIn(dp(8f).toInt(), maxX)
        var y = (bubbleTopPx - popupH - dp(10f)).toInt()
        if (y < dp(60f).toInt()) {
            y = bubbleBottomPx.toInt() + dp(10f).toInt()
        }
        popup.showAtLocation(item, Gravity.TOP or Gravity.LEFT, x, y)
    }

    private fun closeMenu(item: ChatMessageBubbleItemView) {
        try {
            menuPopup?.dismiss()
        } catch (e: Exception) {
        }
        menuPopup = null
        item.setHighlighted(false)
    }
}
