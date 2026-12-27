package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.Restorable

/** "Ekran parlaklığını eski haline getir", "sesi önceki haline döndür", "yazılar eskisi gibi olsun". */
internal object RestoreIntents {
    private val back = Regex("\\b(eski|onceki|evvelki|ilk) (hal\\w*|ayar\\w*|seviye\\w*|boy\\w*|durum\\w*|duzey\\w*|deger\\w*)\\b|\\beskisi gibi\\b|\\b(eskisine|eskiye|oncekine)\\b")
    private val glue = Regex("^(getir\\w*|dondur\\w*|cevir\\w*|don|donsun|al|yap\\w*|olsun|gelsin|et|geri|tekrar|yeniden|ekran\\w*|telefon\\w*|seviye\\w*|ayar\\w*|boy\\w*|deger\\w*|medya|muzig\\w*|muzik)$")

    fun decide(t: List<String>): Decision? {
        val text = t.joinToString(" ")
        val m = back.find(text) ?: return null
        val rest = text.removeRange(m.range).split(' ').filter { it.isNotEmpty() && !Daily.isPolite(it) }
        val what = when {
            rest.any(CommandWords::isBrightnessNoun) -> Restorable.BRIGHTNESS
            rest.any(CommandWords::isTextNoun) -> Restorable.TEXT_SIZE
            rest.any(CommandWords::isVolumeNoun) -> Restorable.SOUND
            rest.any { it.startsWith("ekran") || it.startsWith("isig") } -> Restorable.BRIGHTNESS
            else -> return null
        }
        if (rest.any { !CommandWords.isBrightnessNoun(it) && !CommandWords.isTextNoun(it) && !CommandWords.isVolumeNoun(it) && !it.startsWith("isig") && !glue.matches(it) }) return null
        return act(what)
    }

    fun act(what: Restorable): Decision.Act = Daily.act(DailyAction.Restore(what), DailyTexts.restoring(what), DailyTexts.confirmRestoring(what))
}
