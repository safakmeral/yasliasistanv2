package tr.yasliasistan.core.dialog

/**
 * Inputs to [DialogMachine]. Results carry the request id they belong to, so late results
 * from a stopped or older request are ignored. toString never prints user text (KVKK).
 */
sealed interface DialogEvent {
    /** The floating bubble was tapped: the only way a session (and the microphone) starts. */
    data object BubbleTapped : DialogEvent

    /** The on-screen "Dur" button (FG-11). Works in every state. */
    data object StopPressed : DialogEvent

    /**
     * Transcript of one listening turn. [partialOnly] is true when the recognizer gave no final result
     * and only its last partial text is left: such text never acts or confirms without a question
     * (NFG-18; UD-1 Ö-1).
     */
    data class Heard(val text: String, val partialOnly: Boolean = false) : DialogEvent {
        override fun toString() = "Heard(<${text.length} chars>, partialOnly=$partialOnly)"
    }

    /**
     * Barge-in (G-16, FG-14): the user started talking while a question was being spoken, or tapped
     * the bubble then. The speech stops; the answer itself comes later as [Heard].
     */
    data object UserInterrupted : DialogEvent

    /** The recognizer ended without a usable result (silence, noise, time limit). */
    data object ListenFailed : DialogEvent

    /**
     * A command typed instead of spoken (FG-04). From Idle (or while the closing sentence plays)
     * it starts a session without opening the microphone; during a session it counts as [Heard].
     * [command]: known to be meant for the phone, although alone it would be a word for the assistant ("durdur").
     */
    data class TextEntered(val text: String, val command: Boolean = false) : DialogEvent {
        override fun toString() = "TextEntered(<${text.length} chars>)"
    }

    /**
     * Listening is impossible right now (no permission, no Turkish pack, microphone busy).
     * While listening, the session ends and [reason] is said instead of "I did not hear you".
     */
    data class CannotListen(val reason: String) : DialogEvent {
        override fun toString() = "CannotListen"
    }

    /**
     * G-42: the heard words steered the running guide ("yardım", "sen yap"); the app already acted.
     * While listening, the turn ends with [sentence] and no command is decided.
     */
    data class HandledOnDevice(val sentence: String) : DialogEvent {
        override fun toString() = "HandledOnDevice"
    }

    /**
     * The decision engine understood the command; [readback] is the one-sentence question (FG-07).
     * [lowRisk]: the action is Low risk, so a soft assent ("olur", "tamam") also confirms it;
     * Medium/High risk needs an explicit "evet" (V-12; UD-1 Ö-2).
     */
    data class Understood(
        val requestId: Int,
        val readback: String,
        val lowRisk: Boolean = false,
        /** Said when the job takes a while after the "yes" ("Mesajı hazırlıyorum."). */
        val announcement: String? = null,
        val more: More = More.NONE,
    ) : DialogEvent {
        override fun toString() = "Understood(requestId=$requestId)"
    }

    /**
     * The decision engine understood a certain, Low-risk command (FG-71, Table 3: tell and do):
     * [announcement] is spoken ("Ayarlar uygulamasını açıyorum.") and the action runs at once,
     * without a yes/no question. Medium and High risk always use [Understood].
     */
    data class Proceeding(val requestId: Int, val announcement: String, val more: More = More.NONE) : DialogEvent {
        override fun toString() = "Proceeding(requestId=$requestId)"
    }

    /**
     * The decision engine answers without an action: either a question that needs an answer
     * ([expectsAnswer], e.g. choosing between matches) or a final sentence ("Bunu henüz yapamıyorum").
     */
    data class Replied(
        val requestId: Int,
        val text: String,
        val expectsAnswer: Boolean,
        /** false: nothing was understood, so no next command is waited for (B4; room noise must not loop). */
        val followUp: Boolean = true,
    ) : DialogEvent {
        override fun toString() = "Replied(requestId=$requestId, expectsAnswer=$expectsAnswer)"
    }

    /**
     * The words answered the open yes/no question after all ([yes]), or nobody could tell (null). [requestId] is
     * the one of the [DialogEffect.Decide] that asked.
     */
    data class AnswerRead(val requestId: Int, val yes: Boolean?) : DialogEvent

    /** The words were not meant for the assistant (a song, the television): it goes on waiting without a word. */
    data class NotForMe(val requestId: Int, val otherwise: String) : DialogEvent {
        override fun toString() = "NotForMe(requestId=$requestId)"
    }

    /**
     * Two jobs in one sentence: [then] is the part to do after this one, [answered] what the parts before it
     * already gave to say; it is spoken together with the last result.
     */
    data class More(val then: String? = null, val answered: String? = null) {
        override fun toString() = "More(then=${then != null}, answered=${answered != null})"

        companion object {
            val NONE = More()
        }
    }

    /** During a running job the user already said what comes next ("biraz daha"): done right after it. */
    data class NextCommand(val text: String) : DialogEvent {
        override fun toString() = "NextCommand(<${text.length} chars>)"
    }

    /** On-screen yes/no buttons of the confirmation question. */
    data class ConfirmTapped(val yes: Boolean) : DialogEvent

    /**
     * The typing screen opened (FG-04). While the user types, the confirmation timeout is paused,
     * because typing is not silence (UD-1 Ö-4). Typing ends with [TextEntered] or [StopPressed].
     */
    data object TypingStarted : DialogEvent

    data class ExecutionSucceeded(
        val requestId: Int,
        val doneText: String?,
        /** false: a call, camera, message or lesson is on the screen; the microphone must stay closed (B4). */
        val followUp: Boolean = true,
    ) : DialogEvent {
        override fun toString() = "ExecutionSucceeded(requestId=$requestId)"
    }

    data class ExecutionFailed(val requestId: Int, val reasonText: String?) : DialogEvent {
        override fun toString() = "ExecutionFailed(requestId=$requestId)"
    }

    /**
     * Answer to [DialogEffect.Explain] (G-17 "neden", G-39 text); [text] null when there is none.
     * A [token] the machine no longer waits for is ignored.
     */
    data class Explained(val token: Int, val text: String?) : DialogEvent {
        override fun toString() = "Explained(token=$token, text=${text != null})"
    }

    /** B4: live words arrive while waiting for the next command; the wait is extended. */
    data object UserSpeaking : DialogEvent

    /**
     * B4: during a running job the user said another command the rules know for certain: the old job
     * stops and [text] is decided. Anything else heard meanwhile is ignored.
     */
    data class NewCommand(val text: String) : DialogEvent {
        override fun toString() = "NewCommand(<${text.length} chars>)"
    }

    /** Text-to-speech finished (or was interrupted) for the utterance with this id. */
    data class SpeechFinished(val utteranceId: Int) : DialogEvent

    /** A timer requested by [DialogEffect.ScheduleTimer] elapsed. */
    data class TimerFired(val token: Int) : DialogEvent
}
