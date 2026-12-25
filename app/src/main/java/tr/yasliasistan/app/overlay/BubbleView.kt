package tr.yasliasistan.app.overlay

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import android.widget.TextView
import tr.yasliasistan.app.R

/**
 * The round "Konuş" bubble (FG-01, NFG-02, NFG-03). Tap = [onTap]; press-and-drag moves it.
 * A press gives instant visual and haptic feedback so the user knows the touch registered.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class BubbleView(
    context: Context,
    private val currentPosition: () -> BubblePosition,
    private val onDragTo: (BubblePosition) -> Unit,
    private val onDragEnd: () -> Unit,
    private val onTap: () -> Unit,
) : TextView(context) {

    private val tracker = DragTracker(resources.getDimension(R.dimen.bubble_drag_slop))
    private val background = GradientDrawable().apply { shape = GradientDrawable.OVAL }

    private var look: BubbleLook? = null

    fun render(look: BubbleLook) {
        if (this.look == look) return
        this.look = look
        val (fill, ink, border) = when (look) {
            BubbleLook.IDLE -> Triple(R.color.overlay_accent, R.color.overlay_paper, R.color.overlay_highlight)
            // Privacy: an unmistakable yellow bubble while the microphone is open.
            BubbleLook.LISTENING -> Triple(R.color.overlay_highlight, R.color.overlay_ink, R.color.overlay_ink)
            // G-34 (NFG-58): light bubble with "İnternet" while data goes to the cloud.
            BubbleLook.CLOUD -> Triple(R.color.overlay_paper, R.color.overlay_ink, R.color.overlay_accent)
            // B6: thinking and working are dark with a turning yellow arc; a question is light.
            BubbleLook.THINKING, BubbleLook.WORKING -> Triple(R.color.overlay_accent, R.color.overlay_paper, R.color.overlay_accent)
            BubbleLook.ASKING -> Triple(R.color.overlay_paper, R.color.overlay_ink, R.color.overlay_highlight)
        }
        background.setColor(context.getColor(fill))
        background.setStroke(resources.getDimensionPixelSize(R.dimen.bubble_border), context.getColor(border))
        setTextColor(context.getColor(ink))
        text = context.getString(
            when (look) {
                BubbleLook.IDLE -> R.string.bubble_label_idle
                BubbleLook.LISTENING -> R.string.bubble_label_listening
                BubbleLook.CLOUD -> R.string.bubble_label_cloud
                BubbleLook.THINKING -> R.string.bubble_label_thinking
                BubbleLook.WORKING -> R.string.bubble_label_working
                BubbleLook.ASKING -> R.string.bubble_label_asking
            },
        )
        contentDescription = context.getString(
            when (look) {
                BubbleLook.IDLE -> R.string.bubble_description_idle
                BubbleLook.LISTENING -> R.string.bubble_description_listening
                BubbleLook.CLOUD -> R.string.bubble_description_cloud
                BubbleLook.THINKING -> R.string.bubble_description_thinking
                BubbleLook.WORKING -> R.string.bubble_description_working
                BubbleLook.ASKING -> R.string.bubble_description_asking
            },
        )
        arcPaint.color = context.getColor(if (look == BubbleLook.LISTENING) R.color.overlay_accent else R.color.overlay_highlight)
        move(look)
    }

    // B6: one calm movement per state. Listening breathes, thinking and working turn; the rest is still.
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = resources.getDimension(R.dimen.bubble_border) * 1.5f
    }
    private var progress = 0f
    private var animator: ValueAnimator? = null

    private fun move(look: BubbleLook) {
        animator?.cancel()
        animator = null
        progress = 0f
        val period = when (look) {
            BubbleLook.LISTENING -> 1_400L
            BubbleLook.THINKING, BubbleLook.CLOUD -> 1_100L
            BubbleLook.WORKING -> 1_800L
            BubbleLook.IDLE, BubbleLook.ASKING -> 0L
        }
        // The phone's "remove animations" setting is respected: colour and word already tell the state.
        if (period > 0 && ValueAnimator.areAnimatorsEnabled()) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = period
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    progress = it.animatedFraction
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    init {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        // As large as the circle allows; the word must fit at every font setting.
        setAutoSizeTextTypeUniformWithConfiguration(12, 24, 1, TypedValue.COMPLEX_UNIT_DIP)
        val pad = resources.getDimensionPixelSize(R.dimen.bubble_border) * 2
        setPadding(pad, pad, pad, pad)
        setBackground(background)
        elevation = resources.getDimension(R.dimen.overlay_elevation)
        isClickable = true
        isFocusable = true
        setOnClickListener { onTap() } // also reached by TalkBack double-tap
        render(BubbleLook.IDLE)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
        look = null // a bubble shown again starts its movement anew
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = arcPaint.strokeWidth
        when (look) {
            BubbleLook.LISTENING -> {
                val wave = kotlin.math.sin(progress * Math.PI).toFloat()
                arcPaint.alpha = (60 + 195 * wave).toInt()
                val r = width / 2f - inset - wave * inset
                canvas.drawCircle(width / 2f, height / 2f, r, arcPaint)
            }
            BubbleLook.THINKING, BubbleLook.WORKING, BubbleLook.CLOUD -> {
                arcPaint.alpha = 255
                canvas.drawArc(inset, inset, width - inset, height - inset, progress * 360f - 90f, 100f, false, arcPaint)
            }
            else -> Unit
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracker.down(event.rawX, event.rawY, currentPosition())
                showPressed(true)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            MotionEvent.ACTION_MOVE -> tracker.move(event.rawX, event.rawY)?.let(onDragTo)
            MotionEvent.ACTION_UP -> {
                showPressed(false)
                if (tracker.up()) performClick() else onDragEnd()
            }
            MotionEvent.ACTION_CANCEL -> {
                showPressed(false)
                if (tracker.isDragging) onDragEnd()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun showPressed(pressed: Boolean) {
        val scale = if (pressed) PRESSED_SCALE else 1f
        animate().cancel()
        scaleX = scale
        scaleY = scale
    }

    private companion object {
        const val PRESSED_SCALE = 0.88f
    }
}
