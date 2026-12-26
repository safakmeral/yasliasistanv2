package tr.yasliasistan.app.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import tr.yasliasistan.app.R
import tr.yasliasistan.core.action.MarkShape
import tr.yasliasistan.core.action.Point
import tr.yasliasistan.core.action.Swipe
import tr.yasliasistan.core.action.TouchTrace
import tr.yasliasistan.core.screen.Bounds

/** Shows where the assistant touches and scrolls (G-21); callable from any thread. */
interface TouchIndicator {
    fun showTap(at: Point)
    fun showSwipe(swipe: Swipe)

    companion object {
        val NONE = object : TouchIndicator {
            override fun showTap(at: Point) = Unit
            override fun showSwipe(swipe: Swipe) = Unit
        }
    }
}

/**
 * Touch dot and scroll arrow overlay (PLAN G-21; FG-21, NFG-40, TK-08/V-05). Each mark gets its
 * own small TYPE_ACCESSIBILITY_OVERLAY window, only as big as the mark, that never takes touches
 * (FLAG_NOT_TOUCHABLE: the app below and the assistant's own gestures are not blocked). The window
 * carries the own-overlay title and id, so the screen reader skips it (NFG-40). It grows, holds a
 * moment and fades away by itself.
 */
class TouchTraceOverlay(private val context: Context) : TouchIndicator {

    private val main = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val res = context.resources
    private val radius = res.getDimensionPixelSize(R.dimen.trace_ring_radius)
    private val pad = res.getDimensionPixelSize(R.dimen.trace_stroke) / 2 + res.getDimensionPixelSize(R.dimen.trace_edge) + 1
    private val head = res.getDimensionPixelSize(R.dimen.trace_arrow_head)
    /**
     * Marks on the screen with their moving picture; null when the phone's "remove animations" is on.
     * How long a mark stays is never left to the animator: with animations off it ends at once, before
     * the window is attached, and the mark stayed on the screen for ever (device finding, 25.12.2026).
     */
    private val shown = LinkedHashMap<TouchTraceView, ValueAnimator?>()
    private var released = false

    override fun showTap(at: Point) {
        main.post {
            val mark = TouchTrace.tap(at, radius)
            show(TouchTrace.box(mark, pad)) { origin -> TouchTraceView(context, origin, mark, null) }
                ?.let { animate(it, GROW_MS, TAP_TOTAL_MS) }
        }
    }

    override fun showSwipe(swipe: Swipe) {
        main.post {
            val mark = TouchTrace.swipe(swipe, head) ?: return@post
            show(TouchTrace.box(mark, pad)) { origin -> TouchTraceView(context, origin, null, mark) }
                ?.let { animate(it, DRAW_MS, SWIPE_TOTAL_MS) }
        }
    }

    /**
     * The element the user should press is framed and the rest dimmed ([GuideMarkView]) for [holdMs]. It
     * never takes touches, so the user presses the real button through it.
     */
    fun showGuide(box: Bounds, holdMs: Long = GUIDE_MS) {
        main.post {
            removeGuideNow(notify = false) // only one mark at a time
            if (released) return@post
            val d = res.displayMetrics.density
            val shape = MarkShape.of(box, markArea(), pad = (6 * d).toInt(), corner = (18 * d).toInt(), minSize = (56 * d).toInt()) ?: return@post
            val view = GuideMarkView(context, shape)
            try {
                val screen = screenBounds()
                windowManager.addView(view, params(screen))
            } catch (_: RuntimeException) {
                return@post // the service is going away
            }
            OwnOverlayWindows.register(view)
            guide = view
            main.postDelayed({ if (guide === view) removeGuideNow() }, holdMs)
            onGuideRing?.invoke(shape.box)
        }
    }

    /** Height of the phone's navigation buttons or gesture line. */
    fun bottomBar(): Int = barInsets().second

    private fun barInsets(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val i = windowManager.maximumWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars())
            return i.top to i.bottom
        }
        fun size(name: String): Int = res.getIdentifier(name, "dimen", "android").let { if (it == 0) 0 else res.getDimensionPixelSize(it) }
        return size("status_bar_height") to size("navigation_bar_height")
    }

    private fun screenBounds(): Bounds {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val r = windowManager.maximumWindowMetrics.bounds
            return Bounds(r.left, r.top, r.right, r.bottom)
        }
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(m)
        return Bounds(0, 0, m.widthPixels, m.heightPixels)
    }

    private fun markArea(): Bounds {
        val s = screenBounds()
        val edge = (3 * res.displayMetrics.density).toInt()
        return Bounds(s.left + edge, s.top + edge, s.right - edge, s.bottom - barInsets().second - edge)
    }

    /** Told (main thread) the ring's screen box when a guide ring appears, null when it goes. */
    var onGuideRing: ((Bounds?) -> Unit)? = null

    /**
     * G-41 (FG-34, NFG-12): a short, soft vibration on the guide ring after a wrong tap. Uses the
     * view's haptic feedback (no VIBRATE permission; follows the phone's touch-vibration setting).
     */
    fun buzz() {
        main.post {
            val view: android.view.View = guide ?: shown.keys.lastOrNull() ?: return@post
            val kind = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.view.HapticFeedbackConstants.REJECT
            } else {
                android.view.HapticFeedbackConstants.LONG_PRESS
            }
            view.performHapticFeedback(kind)
        }
    }

    /** Removes the guide ring and the guide arrow (the user pressed, or the task ended). */
    fun clearGuide() {
        main.post {
            removeGuideNow()
            removeGuideSwipeNow()
        }
    }

    /** Removes only the guide ring (the arrow of the same step may stay). */
    fun clearGuideRing() {
        main.post { removeGuideNow() }
    }

    /**
     * U-5 (device finding: "pull down in the arrow's direction" but no arrow was seen): the guide's
     * arrow is drawn again and again until the step changes, not once for a second.
     */
    fun showGuideSwipe(swipe: Swipe) {
        main.post {
            removeGuideSwipeNow()
            val mark = TouchTrace.swipe(swipe, head) ?: return@post
            guideSwipe = show(TouchTrace.box(mark, pad)) { origin -> TouchTraceView(context, origin, null, mark) }
                ?.also { view ->
                    shown[view] = null
                    if (!ValueAnimator.areAnimatorsEnabled()) {
                        view.progress = 1f // the whole arrow, standing still
                        return@also
                    }
                    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = GUIDE_SWIPE_CYCLE_MS
                        repeatCount = ValueAnimator.INFINITE
                        addUpdateListener {
                            val elapsed = it.currentPlayTime % GUIDE_SWIPE_CYCLE_MS
                            view.progress = (elapsed.toFloat() / GUIDE_SWIPE_DRAW_MS).coerceAtMost(1f)
                            view.alpha = 1f
                        }
                    }
                    shown[view] = animator
                    animator.start()
                }
        }
    }

    fun clearGuideSwipe() {
        main.post { removeGuideSwipeNow() }
    }

    private var guideSwipe: TouchTraceView? = null

    private fun removeGuideSwipeNow() {
        guideSwipe?.let { v ->
            guideSwipe = null
            remove(v)
        }
    }

    private fun removeGuideNow(notify: Boolean = true) {
        val v = guide ?: return
        guide = null
        detach(v)
        if (notify) onGuideRing?.invoke(null)
    }

    private var guide: GuideMarkView? = null

    /** Removes every mark at once (service ending). Main thread. */
    fun release() {
        released = true
        main.removeCallbacksAndMessages(null)
        removeGuideNow()
        shown.keys.toList().forEach(::remove)
    }

    private fun show(box: Bounds, create: (Point) -> TouchTraceView): TouchTraceView? {
        if (released || box.isEmpty) return null
        val view = create(Point(box.left, box.top))
        return try {
            windowManager.addView(view, params(box))
            OwnOverlayWindows.register(view)
            view
        } catch (_: RuntimeException) {
            null // the service is going away; a missing mark must never stop the task
        }
    }

    /** Draws the mark in [drawMs], keeps it, then fades it out so it is gone after [totalMs]. */
    private fun animate(view: TouchTraceView, drawMs: Long, totalMs: Long) {
        shown[view] = null
        main.postDelayed({ remove(view) }, totalMs)
        if (!ValueAnimator.areAnimatorsEnabled()) {
            view.progress = 1f
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = totalMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val elapsed = it.currentPlayTime.coerceAtMost(totalMs)
                view.progress = (elapsed.toFloat() / drawMs).coerceAtMost(1f)
                val fadeFrom = totalMs - FADE_MS
                view.alpha = if (elapsed <= fadeFrom) 1f else 1f - (elapsed - fadeFrom).toFloat() / FADE_MS
            }
        }
        shown[view] = animator
        animator.start()
    }

    /** Main thread; a second call for the same mark does nothing. */
    private fun remove(view: TouchTraceView) {
        if (view !in shown) return
        shown.remove(view)?.cancel()
        detach(view)
    }

    private fun detach(view: android.view.View) {
        OwnOverlayWindows.unregister(view)
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
            // already gone with the service
        }
    }

    private fun params(box: Bounds) = WindowManager.LayoutParams(
        box.width,
        box.height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = box.left
        y = box.top
        title = OverlayController.OVERLAY_TITLE // NFG-40: the screen reader skips it
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private companion object {
        /** The ring grows quickly, so it is there when the finger lands. */
        const val GROW_MS = 150L
        const val TAP_TOTAL_MS = 900L

        /** The arrow is drawn about as fast as the finger moves (G-20 swipe: 5 x 60 ms + hold). */
        const val DRAW_MS = 380L
        const val SWIPE_TOTAL_MS = 1_200L
        const val FADE_MS = 300L

        /** How long the "Ben yapayım" ring stays if the user does not press. */
        const val GUIDE_MS = 20_000L

        /** The guide arrow is drawn in [GUIDE_SWIPE_DRAW_MS], stays, and is drawn again every cycle. */
        const val GUIDE_SWIPE_DRAW_MS = 700L
        const val GUIDE_SWIPE_CYCLE_MS = 1_800L
    }
}
