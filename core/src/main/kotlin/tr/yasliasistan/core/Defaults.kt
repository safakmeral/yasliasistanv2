package tr.yasliasistan.core

/**
 * Single place for tunable defaults approved on 17.11.2026 (docs/PLAN.md section 2).
 * Changing a value here changes the behaviour everywhere; keep the V-xx reference next to it.
 */
object Defaults {
    /**
     * After an answer the assistant keeps listening this long for the next command (final plan, B4),
     * only in a session the user started by voice; silence closes it without a word.
     */
    const val FOLLOW_UP_MS = 8_000L

    /** Once the user is heard talking in that time, the turn may take this long. */
    const val FOLLOW_UP_SPEAKING_MS = 12_000L

    /** V-07, V-12: how long a confirmation question waits; silence after this means "no". */
    const val CONFIRM_TIMEOUT_MS: Long = 10_000

    /**
     * UD-3 (FG-73): a step question's [CONFIRM_TIMEOUT_MS] starts when its spoken sentence ends; if the
     * voice never reports the end (no Turkish voice, engine error) the wait starts at most this long
     * after the question was put, so it can never hang.
     */
    const val CONFIRM_SPEECH_MAX_MS: Long = 15_000

    /**
     * G-26 (FG-73, FG-76): High risk needs a second "evet"; a second yes closer than this to the
     * first (a double tap, a bounced finger) is the same touch and does not count (docs/SAPMALAR.md).
     */
    const val HIGH_CONFIRM_GAP_MS: Long = 1_000

    /**
     * UD-3 (FG-76): the High second "evet" counts only this long after the second question was put
     * (shown and started speaking), so two quick presses before it can not confirm.
     */
    const val HIGH_SECOND_LISTEN_MS: Long = 2_000

    /** V-06 / NFG-23: if a wait exceeds this, the user hears a short progress notice. */
    const val PROGRESS_NOTICE_AFTER_MS: Long = 5_000

    /** Repeat interval of the progress notice while the wait continues (see docs/SAPMALAR.md). */
    const val PROGRESS_REPEAT_MS: Long = 10_000

    /** V-12: end of speech after this much silence while listening. */
    const val LISTEN_SILENCE_MS: Long = 3_500

    /** V-12: hard upper limit of a single listening turn. */
    const val LISTEN_MAX_MS: Long = 60_000

    /**
     * G-10 (see docs/SAPMALAR.md): at most this many options are read out in a "which one?"
     * question; with more, the user is asked to say the full name.
     */
    const val MAX_SPOKEN_OPTIONS: Int = 3

    /**
     * G-39 (see docs/SAPMALAR.md): the short-term conversation context ("onu da ara", "tekrar",
     * "neden?") is forgotten this long after the last command. RAM only, never stored.
     */
    const val CONTEXT_TTL_MS: Long = 300_000

    /**
     * V-17 / FG-27: most screen actions one "Sen yap" task may do (search scrolls count too);
     * beyond this the assistant stops and hands the task to the user. Final plan B5: 10 -> 25.
     */
    const val STEP_BUDGET: Int = 25

    /** V-18 / FG-36: idle time in a "Ben yapayım" guide before help is offered (adjustable). */
    const val GUIDE_IDLE_HELP_MS: Long = 20_000

    /** G-23 / FG-28: most scrolls while searching for one element that is not visible (see SAPMALAR). */
    const val EXPLORE_MAX_SCROLLS: Int = 5

    /** V-15 / NFG-59: metric records older than this are deleted automatically. */
    const val METRICS_RETENTION_DAYS: Int = 30

}
