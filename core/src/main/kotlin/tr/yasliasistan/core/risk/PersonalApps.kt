package tr.yasliasistan.core.risk

/**
 * Apps whose buttons may carry a person's name or words (chat titles are clickable there). Elsewhere a
 * short button caption outside a list is written by the app's maker.
 */
internal object PersonalApps {
    private val PARTS = listOf(
        "whatsapp", "messag", "mms", "sms", "dialer", "phone", "incall", "contact", "mail", ".gm", "outlook", "instagram", "facebook", "orca", "katana",
        "telegram", "viber", "signal", "turkcell.bip", "skype", "discord", "twitter", "linkedin", "snapchat", "tiktok", "musically", "threads",
        "note", "keep", "calendar", "health", "saglik", "enabiz", "gallery", "photos", "reminder", "diary", "journal", "tachyon", "meet", "zoom", "teams",
        "edevlet", "turkiye.gov", "launcher", "systemui", "dating", "tinder", "family", "life360",
    )

    /** Personal, but nothing written or touched there reaches another person. */

    /** An unknown app counts as personal. */
    fun holdsPeople(packageName: String?): Boolean {
        val p = packageName?.lowercase() ?: return true
        return PARTS.any { it in p }
    }
}
