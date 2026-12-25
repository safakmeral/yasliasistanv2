package tr.yasliasistan.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import tr.yasliasistan.app.R

/** What the panel shows. Both sentences live in memory only, like the spoken ones. */
data class PanelContent(
    val phase: Phase,
    val heard: String?,
    val said: String?,
    val yesNo: Boolean,
    val type: Boolean,
)

/**
 * Conversation panel at the bottom of the screen (final plan, B6): what was heard, what the assistant
 * says, and the large Evet / Hayır / Yazarak söyle / Dur buttons. It is shown while the user talks,
 * is asked or is answered; while the assistant works on the screen it is gone, so it covers nothing.
 */
@SuppressLint("ViewConstructor")
class PanelView(
    context: Context,
    private val onStop: () -> Unit,
    private val onType: () -> Unit,
    private val onAnswer: (yes: Boolean) -> Unit,
) : ScrollView(context) {

    private val status = line(20f, bold = true, lines = 1)
    private val heard = line(20f, bold = false, lines = 2)
    private val said = line(SAID_SP, bold = true, lines = 6)
    private val answers = row()
    private val buttons = row()
    private val typeButton = button(R.string.type_button, R.string.type_button_description, R.color.panel_plain, R.color.panel_ink) { onType() }

    init {
        val pad = resources.getDimensionPixelSize(R.dimen.panel_padding)
        background = GradientDrawable().apply {
            cornerRadius = resources.getDimension(R.dimen.panel_corner)
            setColor(context.getColor(R.color.panel_background))
            setStroke(resources.getDimensionPixelSize(R.dimen.caption_border), context.getColor(R.color.panel_border))
        }
        elevation = resources.getDimension(R.dimen.overlay_elevation)
        isFillViewport = false
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        addView(column)
        column.addView(status, spaced(0))
        column.addView(heard, spaced(pad / 2))
        column.addView(said, spaced(pad / 2))
        // The same words are spoken; TalkBack would read them twice.
        said.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        answers.addView(button(R.string.confirm_yes, R.string.confirm_yes_description, R.color.panel_accent, R.color.panel_on_accent) { onAnswer(true) }, half(end = pad / 2))
        answers.addView(button(R.string.confirm_no, R.string.confirm_no_description, R.color.panel_plain, R.color.panel_ink) { onAnswer(false) }, half(start = pad / 2))
        column.addView(answers, spaced(pad))
        buttons.addView(typeButton, half(end = pad / 2))
        buttons.addView(button(R.string.stop_label, R.string.stop_description, R.color.panel_stop, R.color.panel_on_stop) { onStop() }, half(start = pad / 2))
        column.addView(buttons, spaced(pad))
    }

    fun render(c: PanelContent) {
        status.text = context.getString(
            when (c.phase) {
                Phase.LISTENING -> R.string.panel_listening
                Phase.ASKING -> R.string.panel_asking
                else -> R.string.panel_answer
            },
        )
        heard.show(c.heard?.let { context.getString(R.string.panel_heard, it) } ?: if (c.phase == Phase.LISTENING) context.getString(R.string.panel_speak_now) else null)
        said.show(c.said)
        answers.visibility = if (c.yesNo) View.VISIBLE else View.GONE
        typeButton.visibility = if (c.type) View.VISIBLE else View.GONE
    }

    private fun TextView.show(value: String?) {
        text = value.orEmpty()
        visibility = if (value.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    /** A long Turkish word is never cut in two on a narrow screen or with large text: the sentence shrinks a little instead. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(widthMeasureSpec) - 2 * resources.getDimensionPixelSize(R.dimen.panel_padding)
        if (room > 0) fitWords(said, SAID_SP, room)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fitWords(view: TextView, fullSp: Float, room: Int) {
        val full = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fullSp, resources.displayMetrics)
        val paint = Paint(view.paint).apply { textSize = full }
        val widest = view.text.split(' ').maxOfOrNull { paint.measureText(it) } ?: return
        val size = if (widest <= room) full else maxOf(full * MIN_SHARE, full * room / widest)
        if (kotlin.math.abs(view.textSize - size) > 0.5f) view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    }

    private fun line(sp: Float, bold: Boolean, lines: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(context.getColor(R.color.panel_ink))
        if (bold) typeface = Typeface.DEFAULT_BOLD
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = top }

    private fun half(start: Int = 0, end: Int = 0) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
        marginStart = start
        marginEnd = end
    }

    private fun button(label: Int, description: Int, fill: Int, ink: Int, onClick: () -> Unit) = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 2
        minHeight = resources.getDimensionPixelSize(R.dimen.panel_button_height)
        // Large, but a big font setting must not push the word out of the button.
        setAutoSizeTextTypeUniformWithConfiguration(16, 26, 1, TypedValue.COMPLEX_UNIT_SP)
        setTextColor(context.getColor(ink))
        text = context.getString(label)
        contentDescription = context.getString(description)
        val pad = resources.getDimensionPixelSize(R.dimen.caption_padding)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = resources.getDimension(R.dimen.panel_corner)
            setColor(context.getColor(fill))
            setStroke(resources.getDimensionPixelSize(R.dimen.caption_border), context.getColor(R.color.panel_border))
        }
        isClickable = true
        isFocusable = true
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
    }

    private companion object {
        const val SAID_SP = 26f

        /** Never smaller than this share of the full size. */
        const val MIN_SHARE = 0.6f
    }
}
