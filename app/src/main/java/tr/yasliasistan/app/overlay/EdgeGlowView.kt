package tr.yasliasistan.app.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.View
import tr.yasliasistan.app.R

/**
 * A soft light along the edge of the screen: "I am with you" without covering anything. It breathes while the
 * assistant listens, runs around while it thinks or works, and is calm while it speaks. Touches go through it and
 * the screen reader does not see it. With the phone's animations turned off it stands still.
 */
@SuppressLint("ViewConstructor")
class EdgeGlowView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val corner = CORNER_DP * density
    private val turn = Matrix()
    private var light: SweepGradient? = null
    private var angle = 0f
    private var strength = 1f
    private var look = BubbleLook.IDLE
    private var ticking = false
    private var lastAt = 0L

    /** Wide and faint to narrow and bright: looks like a blur, costs six strokes. */
    private val strokes = listOf(22f to 16, 16f to 24, 11f to 40, 7f to 70, 4f to 130, 2f to 255).map { (width, alpha) ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width * density
            this.alpha = alpha
        } to alpha
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            val now = SystemClock.uptimeMillis()
            val busy = look == BubbleLook.CLOUD || look == BubbleLook.THINKING || look == BubbleLook.WORKING
            angle = (angle + (now - lastAt).coerceAtMost(100) * (if (busy) 0.24f else 0.05f)) % 360
            lastAt = now
            strength = if (look == BubbleLook.LISTENING || look == BubbleLook.ASKING) 0.8f + 0.2f * kotlin.math.sin(now / 320f) else 0.75f
            invalidate()
            postDelayed(this, FRAME_MS)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun render(look: BubbleLook) {
        this.look = look
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val colors = intArrayOf(R.color.glow_sun, R.color.glow_rose, R.color.glow_violet, R.color.glow_sky, R.color.glow_sun)
        light = SweepGradient(w / 2f, h / 2f, colors.map(context::getColor).toIntArray(), null).also { l -> strokes.forEach { it.first.shader = l } }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ticking = ValueAnimator.areAnimatorsEnabled()
        lastAt = SystemClock.uptimeMillis()
        if (ticking) post(tick)
    }

    override fun onDetachedFromWindow() {
        ticking = false
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        turn.setRotate(angle, width / 2f, height / 2f)
        light?.setLocalMatrix(turn) ?: return
        for ((paint, alpha) in strokes) {
            paint.alpha = (alpha * strength).toInt()
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), corner, corner, paint)
        }
    }

    private companion object {
        /** About the corner of today's screens; on a square screen the light only cuts the corner a little. */
        const val CORNER_DP = 26f

        /** 30 pictures a second: smooth enough, and the ears need the processor more. */
        const val FRAME_MS = 33L
    }
}
