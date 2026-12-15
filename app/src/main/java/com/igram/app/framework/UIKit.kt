package com.igram.app.framework

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.text.Editable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import kotlin.math.max
import kotlin.math.min

// ===================================================================== UIColor
class UIColor(val argb: Int) {

    val red: Float get() = android.graphics.Color.red(argb) / 255f
    val green: Float get() = android.graphics.Color.green(argb) / 255f
    val blue: Float get() = android.graphics.Color.blue(argb) / 255f
    val alpha: Float get() = android.graphics.Color.alpha(argb) / 255f

    fun withAlphaComponent(a: Float): UIColor =
        UIColor(android.graphics.Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), android.graphics.Color.red(argb), android.graphics.Color.green(argb), android.graphics.Color.blue(argb)))

    companion object {
        val black = UIColor(0xFF000000.toInt())
        val white = UIColor(0xFFFFFFFF.toInt())
        val clear = UIColor(0x00000000)
        val darkGray = UIColor(0xFF555555.toInt())

        fun fromHex(hex: String): UIColor = UIColor(android.graphics.Color.parseColor(hex))
        fun rgb(r: Int, g: Int, b: Int): UIColor = UIColor(android.graphics.Color.rgb(r, g, b))
        fun rgba(r: Int, g: Int, b: Int, a: Float): UIColor =
            UIColor(android.graphics.Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), r, g, b))
    }
}

// ===================================================================== UIFont
class UIFont(val size: Float, val weight: Weight = Weight.REGULAR) {

    enum class Weight { REGULAR, MEDIUM, SEMIBOLD, BOLD }

    fun toTypeface(): Typeface = when (weight) {
        Weight.REGULAR -> Fonts.of(Fonts.Weight.REGULAR)
        Weight.MEDIUM -> Fonts.of(Fonts.Weight.MEDIUM)
        Weight.SEMIBOLD -> Fonts.of(Fonts.Weight.SEMIBOLD)
        Weight.BOLD -> Fonts.of(Fonts.Weight.SEMIBOLD)
    }

    /** TextPaint sized for dp-space drawing (canvas is density-scaled by UIView). */
    fun textPaint(color: UIColor): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = toTypeface()
        this.color = color.argb
    }

    companion object {
        fun systemFont(size: Float): UIFont = UIFont(size, Weight.REGULAR)
        fun systemFont(size: Float, weight: Weight): UIFont = UIFont(size, weight)
    }
}

enum class NSTextAlignment { LEFT, CENTER, RIGHT }

// ===================================================================== CALayer
class CALayer internal constructor(private val owner: UIView) {

    var cornerRadius: Float = 0f
        set(value) {
            field = value
            owner.invalidate()
        }

    var clipsToBounds: Boolean = false
        set(value) {
            field = value
            owner.invalidate()
        }

    var shadowColor: UIColor? = null
    var shadowOpacity: Float = 0f
    var shadowRadius: Float = 3f
    var shadowOffset: CGSize = CGSize(0f, -3f)

    var transform: CGAffineTransform = CGAffineTransform.identity
        set(value) {
            field = value
            owner.invalidate()
        }
}

// ===================================================================== UIView
open class UIView(context: Context) : ViewGroup(context) {

    internal val densityFx: Float get() = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * densityFx

    /** Frame in dp, in superview coordinates (UIKit semantics). */
    var frame: CGRect = CGRect.zero
        set(value) {
            // Writing the same frame must not dirty the tree: the chat screen lays out
            // from its own layout pass, and an unconditional requestLayout() there is a
            // relayout storm (the stutter when the keyboard opens).
            if (field == value) return
            field = value
            requestLayout()
        }

    /** Bounds size in dp (this framework does not implement bounds-origin scrolling). */
    val boundsSize: CGSize
        get() = if (frame.width > 0f || frame.height > 0f) frame.size
        else CGSize(width / densityFx, height / densityFx)

    var center: CGPoint
        get() = CGPoint(frame.midX, frame.midY)
        set(value) {
            frame = CGRect(value.x - frame.width / 2f, value.y - frame.height / 2f, frame.width, frame.height)
        }

    val layer: CALayer = CALayer(this)

    var cornerRadius: Float
        get() = layer.cornerRadius
        set(value) { layer.cornerRadius = value }

    var clipsToBounds: Boolean
        get() = layer.clipsToBounds
        set(value) { layer.clipsToBounds = value }

    var transform: CGAffineTransform
        get() = layer.transform
        set(value) { layer.transform = value }

    var backgroundColor: UIColor? = null
        set(value) {
            field = value
            invalidate()
        }

    var borderWidth: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var borderColor: UIColor? = null
        set(value) {
            field = value
            invalidate()
        }

    var isHidden: Boolean
        get() = visibility == View.GONE
        set(value) {
            visibility = if (value) View.GONE else View.VISIBLE
        }

    internal val internalRecognizers = mutableListOf<UIGestureRecognizer>()

    var superview: UIView? = null
        private set

    val subviews: List<View>
        get() = (0 until childCount).map { getChildAt(it) }

    fun addSubview(subview: UIView) {
        addView(subview)
        subview.superview = this
        subview.applyOwnFrame()
    }

    fun addGestureRecognizer(recognizer: UIGestureRecognizer) {
        recognizer.attachToView(this)
    }

    /** Positions this view from its frame (dp in superview coords → px layout). */
    internal fun applyOwnFrame() {
        val f = frame
        if (f.width <= 0f && f.height <= 0f) return
        layout(dp(f.x).toInt(), dp(f.y).toInt(), dp(f.x + f.width).toInt(), dp(f.y + f.height).toInt())
    }

    fun setNeedsLayout() {
        requestLayout()
    }

    open fun sizeThatFits(size: CGSize): CGSize = frame.size

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (frame.width > 0f || frame.height > 0f) {
            setMeasuredDimension(dp(frame.width).toInt(), dp(frame.height).toInt())
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        layoutSubviews()
    }

    /** Default: place each UIView subview at its frame. Subclasses override to arrange. */
    open fun layoutSubviews() {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is UIView) child.applyOwnFrame()
        }
    }

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun dispatchDraw(canvas: Canvas) {
        canvas.save()
        val t = layer.transform
        if (!t.isIdentity()) {
            val m = Matrix()
            m.setValues(
                floatArrayOf(
                    t.a, t.c, t.tx * densityFx,
                    t.b, t.d, t.ty * densityFx,
                    0f, 0f, 1f
                )
            )
            canvas.translate(width / 2f, height / 2f)
            canvas.concat(m)
            canvas.translate(-width / 2f, -height / 2f)
        }
        if (layer.clipsToBounds && layer.cornerRadius > 0f) {
            val clip = Path()
            clip.addRoundRect(
                RectF(0f, 0f, width.toFloat(), height.toFloat()),
                layer.cornerRadius * densityFx, layer.cornerRadius * densityFx, Path.Direction.CW
            )
            canvas.clipPath(clip)
        }
        canvas.save()
        canvas.scale(densityFx, densityFx)
        drawBackground(canvas)
        drawInContext(canvas)
        canvas.restore()
        super.dispatchDraw(canvas)
        canvas.restore()
    }

    private fun drawBackground(canvas: Canvas) {
        val bs = boundsSize
        if (bs.width <= 0f || bs.height <= 0f) return
        val rect = RectF(0f, 0f, bs.width, bs.height)
        val color = backgroundColor
        if (color != null) {
            backgroundPaint.color = color.argb
            backgroundPaint.style = Paint.Style.FILL
            if (layer.cornerRadius > 0f) {
                canvas.drawRoundRect(rect, layer.cornerRadius, layer.cornerRadius, backgroundPaint)
            } else {
                canvas.drawRect(rect, backgroundPaint)
            }
        }
        val border = borderColor
        if (border != null && borderWidth > 0f) {
            backgroundPaint.color = border.argb
            backgroundPaint.style = Paint.Style.STROKE
            backgroundPaint.strokeWidth = borderWidth
            val inset = borderWidth / 2f
            val r = RectF(inset, inset, bs.width - inset, bs.height - inset)
            if (layer.cornerRadius > 0f) {
                val rad = maxOf(0f, layer.cornerRadius - inset)
                canvas.drawRoundRect(r, rad, rad, backgroundPaint)
            } else {
                canvas.drawRect(r, backgroundPaint)
            }
            backgroundPaint.style = Paint.Style.FILL
        }
    }

    /** Drawing hook for subclasses (UIKit draw(_:)). Canvas is in dp coordinates. */
    open fun drawInContext(canvas: Canvas) {}

    // ---------------- hierarchy / geometry helpers ----------------

    fun pointInside(point: CGPoint): Boolean {
        val bs = boundsSize
        return point.x >= 0f && point.y >= 0f && point.x <= bs.width && point.y <= bs.height
    }

    /** Deepest subview (including self) containing [point] in own dp coords. */
    fun deepestViewAt(point: CGPoint): UIView {
        val children = subviews.filterIsInstance<UIView>()
        for (i in children.lastIndex downTo 0) {
            val child = children[i]
            if (child.visibility == View.GONE) continue
            val local = CGPoint(point.x - child.frame.x, point.y - child.frame.y)
            if (child.pointInside(local)) {
                return child.deepestViewAt(local)
            }
        }
        return this
    }

    open fun handleTouchEvent(ev: MotionEvent): Boolean = false

    private fun hasScrollAncestor(): Boolean {
        var p = parent
        while (p is UIView) {
            if (p is UIScrollView) return true
            p = p.parent
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // Recognizers are normally fed by UIScrollView.dispatchTouchEvent (arbitration).
        // Outside a scroll view, feed them locally as a fallback.
        if (!hasScrollAncestor() && this !is UIScrollView) {
            var claimed = false
            for (r in internalRecognizers) {
                if (r.handleTouch(ev)) claimed = true
            }
            if (claimed) return true
        }
        return handleTouchEvent(ev)
    }
}

// ===================================================================== UILabel
open class UILabel(context: Context) : UIView(context) {

    var text: String = ""
        set(value) {
            field = value
            invalidate()
            requestLayout()
        }

    var font: UIFont = UIFont.systemFont(17f)
        set(value) {
            field = value
            invalidate()
            requestLayout()
        }

    var textColor: UIColor = UIColor.black
        set(value) {
            field = value
            invalidate()
        }

    var numberOfLines: Int = 1
        set(value) {
            field = value
            invalidate()
            requestLayout()
        }

    var textAlignment: NSTextAlignment = NSTextAlignment.LEFT
        set(value) {
            field = value
            invalidate()
        }

    private var cachedLayout: StaticLayout? = null
    private var cachedWidth = -1f
    private var cachedText: String? = null
    private var cachedLines = -1

    private fun ellipsized(paint: TextPaint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "\u2026"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) end--
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }

    private fun buildLayout(paint: TextPaint, widthDp: Float): StaticLayout {
        val cached = cachedLayout
        if (cached != null && cachedWidth == widthDp && cachedText == text && cachedLines == numberOfLines) {
            return cached
        }
        val built = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthDp.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()
        cachedLayout = built
        cachedWidth = widthDp
        cachedText = text
        cachedLines = numberOfLines
        return built
    }

    override fun sizeThatFits(size: CGSize): CGSize {
        val paint = font.textPaint(textColor)
        val availW = if (size.width > 0f) size.width else paint.measureText(text)
        if (numberOfLines == 1) {
            val fm = paint.fontMetrics
            return CGSize(min(availW, paint.measureText(text)), -fm.ascent + fm.descent)
        }
        val layout = buildLayout(paint, availW)
        val lines = min(layout.lineCount, if (numberOfLines <= 0) layout.lineCount else numberOfLines)
        val h = if (lines > 0) layout.getLineBottom(lines - 1).toFloat() else 0f
        var maxW = 0f
        for (i in 0 until lines) maxW = max(maxW, layout.getLineRight(i) - layout.getLineLeft(i))
        return CGSize(maxW, h)
    }

    override fun drawInContext(canvas: Canvas) {
        val bs = boundsSize
        if (bs.width <= 0f) return
        val paint = font.textPaint(textColor)
        val fm = paint.fontMetrics
        if (numberOfLines == 1) {
            val shown = ellipsized(paint, bs.width)
            val tw = paint.measureText(shown)
            val x = when (textAlignment) {
                NSTextAlignment.CENTER -> (bs.width - tw) / 2f
                NSTextAlignment.RIGHT -> bs.width - tw
                NSTextAlignment.LEFT -> 0f
            }
            canvas.drawText(shown, x, -fm.ascent, paint)
        } else {
            val layout = buildLayout(paint, bs.width)
            canvas.save()
            val lineH = if (layout.lineCount > 0) layout.getLineBottom(0).toFloat() else -fm.ascent + fm.descent
            canvas.clipRect(0f, 0f, bs.width, lineH * numberOfLines)
            val dx = when (textAlignment) {
                NSTextAlignment.CENTER -> 0f // StaticLayout alignment left; centered labels use 1 line in chat
                else -> 0f
            }
            canvas.translate(dx, 0f)
            layout.draw(canvas)
            canvas.restore()
        }
    }
}

// ===================================================================== UIButton
open class UIButton(context: Context) : UIView(context) {

    var title: String? = null
        set(value) {
            field = value
            invalidate()
        }

    var titleColor: UIColor = UIColor.fromHex("#0088ff")
        set(value) {
            field = value
            invalidate()
        }

    var font: UIFont = UIFont.systemFont(16f)
        set(value) {
            field = value
            invalidate()
        }

    var image: UIImage? = null
        set(value) {
            field = value
            invalidate()
        }

    var isHighlighted: Boolean = false
        private set

    private data class TargetAction(val target: ObjCObject, val action: String)

    private val targetActions = mutableListOf<TargetAction>()

    /** UIControl.touchUpInside equivalent: action is an ObjC selector string. */
    fun addTarget(target: ObjCObject, action: String) {
        targetActions.add(TargetAction(target, action))
    }

    override fun drawInContext(canvas: Canvas) {
        if (isHighlighted) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26000000 }
            val bs = boundsSize
            if (cornerRadius > 0f) {
                canvas.drawRoundRect(RectF(0f, 0f, bs.width, bs.height), cornerRadius, cornerRadius, p)
            } else {
                canvas.drawRect(0f, 0f, bs.width, bs.height, p)
            }
        }
        val img = image
        val ttl = title
        val bs = boundsSize
        if (img != null && ttl == null) {
            val iw = img.size.width
            val ih = img.size.height
            img.drawInRect(canvas, CGRect((bs.width - iw) / 2f, (bs.height - ih) / 2f, iw, ih))
        } else if (!ttl.isNullOrEmpty()) {
            val paint = font.textPaint(titleColor)
            val fm = paint.fontMetrics
            val tw = paint.measureText(ttl)
            canvas.drawText(ttl, (bs.width - tw) / 2f, bs.height / 2f - (fm.ascent + fm.descent) / 2f, paint)
        }
    }

    override fun handleTouchEvent(ev: MotionEvent): Boolean {
        val inside = pointInside(CGPoint(ev.x / densityFx, ev.y / densityFx))
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isHighlighted = true
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val wasHighlighted = isHighlighted
                isHighlighted = false
                invalidate()
                if (wasHighlighted && inside) {
                    for (ta in targetActions) {
                        if (ta.target.respondsToSelector(ta.action)) {
                            ta.target.performSelector(ta.action, this)
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isHighlighted = false
                invalidate()
                return true
            }
        }
        return false
    }
}

// ===================================================================== UIImageView
open class UIImageView(context: Context) : UIView(context) {

    enum class ContentMode { SCALE_TO_FILL, SCALE_ASPECT_FIT, SCALE_ASPECT_FILL, CENTER }

    var image: UIImage? = null
        set(value) {
            field = value
            invalidate()
        }

    var contentMode: ContentMode = ContentMode.SCALE_TO_FILL
        set(value) {
            field = value
            invalidate()
        }

    override fun drawInContext(canvas: Canvas) {
        val img = image ?: return
        val bs = boundsSize
        if (bs.width <= 0f || bs.height <= 0f) return
        if (img.isResizable) {
            img.drawInRect(canvas, CGRect(0f, 0f, bs.width, bs.height))
            return
        }
        val iw = img.size.width
        val ih = img.size.height
        val dst: CGRect = when (contentMode) {
            ContentMode.SCALE_TO_FILL -> CGRect(0f, 0f, bs.width, bs.height)
            ContentMode.CENTER -> CGRect((bs.width - iw) / 2f, (bs.height - ih) / 2f, iw, ih)
            ContentMode.SCALE_ASPECT_FIT -> {
                val s = min(bs.width / iw, bs.height / ih)
                val w = iw * s
                val h = ih * s
                CGRect((bs.width - w) / 2f, (bs.height - h) / 2f, w, h)
            }
            ContentMode.SCALE_ASPECT_FILL -> {
                val s = max(bs.width / iw, bs.height / ih)
                val w = iw * s
                val h = ih * s
                CGRect((bs.width - w) / 2f, (bs.height - h) / 2f, w, h)
            }
        }
        canvas.save()
        canvas.clipRect(0f, 0f, bs.width, bs.height)
        img.drawInRect(canvas, dst)
        canvas.restore()
    }
}

// ===================================================================== UITextField
/**
 * UITextField equivalent backed by an EditText filling the field's bounds.
 * UIKit-style passthrough properties are exposed; the EditText itself is
 * accessible as [editText] for IME options etc.
 */
open class UITextField(context: Context) : UIView(context) {

    val editText: EditText = EditText(context).apply {
        background = null
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // The field grows with its text, so the caret must sit at the top, and the
        // font's own padding is removed so the capsule's 7dp is the only inset.
        gravity = Gravity.TOP or Gravity.START
        setIncludeFontPadding(false)
        setLineSpacing(0f, 1.12f)
        typeface = Fonts.of(Fonts.Weight.REGULAR)
    }

    var textChangedListener: ((String) -> Unit)? = null

    init {
        addView(editText)
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                textChangedListener?.invoke(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    var text: String
        get() = editText.text.toString()
        set(value) {
            if (editText.text.toString() != value) editText.setText(value)
        }

    var placeholder: String?
        get() = editText.hint?.toString()
        set(value) {
            editText.hint = value
        }

    var fieldTextColor: UIColor
        get() = UIColor(editText.currentTextColor)
        set(value) {
            editText.setTextColor(value.argb)
        }

    var placeholderColor: UIColor
        get() = UIColor(editText.currentHintTextColor)
        set(value) {
            editText.setHintTextColor(value.argb)
        }

    /**
     * In dp, like every other size on this screen. (editText.textSize is in *pixels*: the
     * old setter handed it a dp value, so the input text drew at 17px — about 6sp on a
     * 2.75x panel — which is the "I cannot see what I type" report.)
     */
    var fontSizeSp: Float
        get() = editText.textSize / context.resources.displayMetrics.density
        set(value) {
            editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, value)
        }

    var maxLinesLimit: Int
        get() = editText.maxLines
        set(value) {
            editText.maxLines = value
        }

    override fun layoutSubviews() {
        editText.layout(0, 0, width, height)
    }

    fun clear() {
        editText.text.clear()
    }

    fun requestKeyboardFocus() {
        editText.requestFocus()
    }
}

// ===================================================================== UIViewController
open class UIViewController(protected val context: Context) : ObjCObject() {

    lateinit var view: UIView

    open fun loadView() {
        view = UIView(context)
    }

    /** True once loadView() has run; `::view` is only checkable in the declaring class. */
    protected val isViewLoaded: Boolean
        get() = ::view.isInitialized

    open fun viewDidLoad() {}

    open fun viewWillLayoutSubviews() {}

    /** Size of the root view in dp (measured px / density). */
    protected fun rootSizeDp(): CGSize {
        val d = context.resources.displayMetrics.density
        return if (::view.isInitialized) {
            CGSize(view.width / d, view.height / d)
        } else {
            CGSize.zero
        }
    }
}
