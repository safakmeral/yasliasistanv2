package tr.yasliasistan.app.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.TextView
import tr.yasliasistan.app.R

/**
 * The only thing the assistant shows while it works: one word in a small label at the top of the screen,
 * yellow while the microphone is open. A tap stops the assistant (so does saying "dur").
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class StatusPillView(context: Context, onStop: () -> Unit) : TextView(context) {

    private val density = resources.displayMetrics.density
    private val shape = GradientDrawable().apply { cornerRadius = 24 * density }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private var beat = 1f
    private var animator: ValueAnimator? = null

    init {
        gravity = Gravity.CENTER_VERTICAL
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        // The label keeps its small size even with the largest system font.
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
        setPadding((36 * density).toInt(), 0, (18 * density).toInt(), 0)
        background = shape
        elevation = resources.getDimension(R.dimen.overlay_elevation)
        isClickable = true
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onStop()
        }
    }

    fun render(look: BubbleLook) {
        val open = look == BubbleLook.LISTENING
        shape.setColor(context.getColor(if (open) R.color.overlay_highlight else R.color.overlay_ink))
        shape.setStroke((1.5f * density).toInt(), context.getColor(if (open) R.color.overlay_ink else R.color.overlay_highlight))
        setTextColor(context.getColor(if (open) R.color.overlay_ink else R.color.overlay_paper))
        dot.color = context.getColor(if (open) R.color.overlay_accent else R.color.overlay_highlight)
        text = context.getString(
            when (look) {
                BubbleLook.LISTENING -> R.string.bubble_label_listening
                BubbleLook.CLOUD, BubbleLook.THINKING -> R.string.bubble_label_thinking
                BubbleLook.WORKING -> R.string.bubble_label_working
                BubbleLook.ASKING -> R.string.bubble_label_asking
                BubbleLook.IDLE -> R.string.pill_speaking
            },
        )
        contentDescription = context.getString(R.string.pill_description, text)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ValueAnimator.areAnimatorsEnabled()) return
        animator = ValueAnimator.ofFloat(0.55f, 1f).apply {
            duration = 700
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                beat = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawCircle(20 * density, height / 2f, 6 * density * beat, dot)
    }
}
