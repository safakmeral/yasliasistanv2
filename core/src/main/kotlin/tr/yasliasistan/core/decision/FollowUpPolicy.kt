package tr.yasliasistan.core.decision

import tr.yasliasistan.core.text.TurkishText

/**
 * B4: after which jobs the microphone may open again for a next command. Never when a call, the
 * camera, a message or a lesson is on the screen: there the user talks to someone else or is busy.
 */
object FollowUpPolicy {
    fun allows(done: Action): Boolean = when (done) {
        is Action.CallContact, is Action.MessageContact, is Action.SendPhoto, is Action.OpenFix, Action.RequestContactsPermission -> false
        is DailyAction.CallNumber, is DailyAction.OpenCamera, is DailyAction.AddContact, is DailyAction.Teach, DailyAction.Emergency -> false
        is DailyAction.Search -> done.place != SearchPlace.YOUTUBE // a video may start talking
        is Action.OpenSystemScreen -> !done.guide
        is Action.OpenApp -> TurkishText.tokens(done.app.label).none { w -> QUIET.any(w::startsWith) }
        else -> true
    }

    private val QUIET = listOf(
        "kamera", "camera", "whatsap", "telefon", "phone", "mesaj", "messag", "messenger", "telegram", "bip", "signal", "instagram", "facebook",
        "youtube", "tiktok", "netflix", "muzik", "music", "spotify", "radyo", "radio", "tv", "ses", "kaydedici", "zoom", "meet", "skype", "viber",
    )
}
