package tr.yasliasistan.app.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import tr.yasliasistan.app.R
import tr.yasliasistan.core.action.MarkShape

/**
 * "Buraya dokunun": the rest of the screen is dimmed a little and the thing to press stays bright, in a thin
 * frame of its own shape with a soft glow that breathes slowly. It covers the whole screen but never
 * takes a touch.
 */
@SuppressLint("ViewConstructor")
internal class GuideMarkView(context: Context, private val shape: MarkShape) : View(context) {

    private val density = resources.displayMetrics.density
    private val box = shape.box.let { RectF(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.overlay_shade) }
    private val yellow = context.getColor(R.color.overlay_highlight)
    private val line = stroke(yellow, 4f)
    private val edge = stroke(context.getColor(R.color.overlay_ink), 6.5f)
    private val glow = stroke(yellow, 3f)
    private val dim = Path()
    private val grown = RectF()
    private var breath = 0f
    private var animator: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ValueAnimator.areAnimatorsEnabled()) return
        alpha = 0f
        animate().alpha(1f).setDuration(FADE_MS).start()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BREATH_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                breath = it.animatedValue as Float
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = shape.radius.toFloat()
        dim.reset()
        dim.fillType = Path.FillType.EVEN_ODD
        dim.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        dim.addRoundRect(box, r, r, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(dim, shade)
        for (i in RINGS downTo 1) {
            val out = density * (2f + i * (2.5f + 2f * breath))
            grown.set(box)
            grown.inset(-out, -out)
            glow.alpha = ((70 - i * 15) * (0.5f + breath / 2)).toInt().coerceAtLeast(0)
            canvas.drawRoundRect(grown, shape.radius + out, shape.radius + out, glow)
        }
        val r = shape.radius.toFloat()
        canvas.drawRoundRect(box, r, r, edge)
        canvas.drawRoundRect(box, r, r, line)
    }

    private fun stroke(color: Int, dp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp * density
        this.color = color
    }

    private companion object {
        const val FADE_MS = 180L
        const val BREATH_MS = 1_100L
        const val RINGS = 4
    }
}
