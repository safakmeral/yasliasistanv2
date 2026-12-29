package tr.yasliasistan.core.decision

import kotlin.math.roundToInt

/**
 * What has to be so before a job is done for the user. "Sesliye al" is not over when the phone has left its silent
 * mode but the bell can hardly be heard, and a song nobody hears was not played. Looked at in one place after every
 * job, for the kind of job and never for a sentence.
 */
enum class Wanted {
    /** Calls and messages are heard. */
    RINGS,

    /** The music or the video is heard. */
    SOUNDS,

    /** The assistant's own reading is heard. */
    SPEAKS,

    /** It will wake or remind the user later; the alarm's loudness is the user's own and is only spoken of. */
    WAKES;

    companion object {
        fun of(a: Action): Wanted? = when (a) {
            is DailyAction.Silence -> RINGS.takeIf { !a.on }
            is DailyAction.Play -> SOUNDS.takeIf { !a.channel }
            is DailyAction.PressMedia -> SOUNDS.takeIf { a.key in setOf(MediaKey.PLAY, MediaKey.NEXT, MediaKey.PREVIOUS, MediaKey.RESTART) }
            is DailyAction.ReadScreen -> SPEAKS
            is DailyAction.SetAlarm, is DailyAction.StartTimer, is DailyAction.MoveAlarm, is DailyAction.ExtendTimer -> WAKES
            else -> null
        }

        /**
         * The level a bell at [now] of [max] goes to, null = it is well as it is. [own]: how loud it was (0..1) when
         * the assistant silenced the phone; that comes back, unless it could not be heard either.
         */
        fun bell(now: Int, max: Int, own: Float?): Int? {
            val to = when {
                own != null && own >= HEARD -> (own * max).roundToInt()
                now < max * LOUD_ENOUGH -> (max * BELL).roundToInt()
                else -> now
            }
            return to.takeIf { it != now }
        }

        /** Only from nothing: how loud a song is, is the user's own choice. */
        fun song(now: Int, max: Int): Int? = if (now > 0) null else (max * SONG).roundToInt().coerceAtLeast(1)

        private const val HEARD = 0.25f
        private const val LOUD_ENOUGH = 0.5f
        private const val BELL = 0.55f
        private const val SONG = 0.4f
    }
}
