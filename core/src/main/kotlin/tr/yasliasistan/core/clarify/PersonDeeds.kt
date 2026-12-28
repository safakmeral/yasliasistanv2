package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.PersonDeed
import tr.yasliasistan.core.text.TurkishText

/**
 * What is asked about a saved person besides calling and writing: "Ayşe'ye konumumu gönder", "Mehmet'in numarası ne",
 * "Mehmet'in numarasını Ayşe'ye at", "babamın mesajlarını aç". The words left over name the person.
 */
internal object PersonDeeds {
    class Said(val deed: PersonDeed, val person: List<String>, val other: List<String>? = null)

    private val send = Regex("^(gonder|at|yolla|ilet|paylas|ver)\\w{0,6}$")
    private val filler = setOf(
        "whatsapp", "whatsapptan", "whatsappdan", "whatsapp'tan", "tan", "dan", "ten", "den", "den", "uzerinden", "mesajla", "mesaj", "olarak", "olan", "su", "anki", "simdiki", "bana", "lutfen", "misin",
        "misiniz", "hemen", "benim", "bir", "kisisine", "kisisinin", "kisisi", "sms", "ile", "la", "le", "olan", "telefon", "cep", "acaba", "istiyorum", "hadi", "bulundugum", "yeri", "yerin", "kayitli",
    )

    fun parse(command: Command): Said? {
        val words = SpokenWords.of(command.raw).words.flatMap { w -> if (' ' in w.norm && '\'' !in w.raw && '’' !in w.raw) w.norm.split(' ').map { Part(it, it, "") } else listOf(Part(TurkishText.normalize(w.stem), w.norm.replace(" ", ""), w.ending)) }
        if (words.size !in 2..10) return null
        val t = words.map { it.whole }
        val last = t.last { it !in filler || it == "istiyorum" }
        val place = t.indexOfFirst { it.startsWith("konum") && !it.startsWith("konumlandir") }
        if (place >= 0 && t.any(send::matches) && t.none { it.startsWith("ayar") }) {
            val deed = if (t.any { it == "canli" || it == "anlik" }) PersonDeed.SEND_LIVE_LOCATION else PersonDeed.SEND_LOCATION
            return Said(deed, names(words) { it.startsWith("konum") || it == "canli" || it == "anlik" || send.matches(it) })
        }
        // It is spoken into the chat by the user: nobody else can record it for them.
        if (t.any { it.startsWith("sesli") } && t.any { it.startsWith("mesaj") } && t.any(send::matches)) return Said(PersonDeed.VOICE_MESSAGE, names(words) { it.startsWith("sesli") || it.startsWith("mesaj") || send.matches(it) })
        val number = t.indexOfFirst { it.startsWith("numara") || it in setOf("telefonu", "telefonunu", "nosu", "nosunu") }
        if (number > 0) {
            val owner = names(words.take(number)) { false }
            val after = words.drop(number + 1)
            if (owner.isEmpty() || owner.any { it in setOf("bu", "kendi", "su") || it.startsWith("oda") || it.first().isDigit() }) return null
            if (after.any { send.matches(it.whole) }) {
                val to = names(after) { send.matches(it) || it.startsWith("soyle") }
                // "Ayşe'ye Mehmet'in numarasını gönder": the one it goes to was named first.
                if (to.isEmpty()) {
                    val i = words.take(number).indexOfFirst { it.isGoal }
                    if (i < 0 || i + 1 >= number) return if (t.any { it.startsWith("ver") }) Said(PersonDeed.SAY_NUMBER, owner) else null
                    return Said(PersonDeed.SEND_CONTACT, names(words.take(i + 1)) { false }, names(words.subList(i + 1, number)) { false })
                }
                return Said(PersonDeed.SEND_CONTACT, to, owner)
            }
            if (after.all { Regex("^(ne|nedir|neydi|kac|kacti|soyle\\w*|oku\\w*|ogren\\w*|bul\\w*|goster\\w*|ac|bak\\w*|numarasi|lazim)$").matches(it.whole) || it.whole in filler } && after.isNotEmpty()) {
                return Said(if (after.any { it.whole.startsWith("goster") || it.whole == "ac" }) PersonDeed.SHOW_CARD else PersonDeed.SAY_NUMBER, owner)
            }
            return null
        }
        val chat = t.indexOfFirst { Regex("^(mesajlar\\w+|sohbet\\w+|yazisma\\w+|konusma(mi|sini|larini|lari|miza)\\w*)$").matches(it) }
        if (chat > 0 && Regex("^(ac|goster|bak|gir|oku|getir)\\w{0,5}$").matches(last)) {
            val who = names(words.take(chat)) { false }
            if (who.isNotEmpty() && who.none { it.startsWith("son") || it.startsWith("gelen") || it.startsWith("yeni") || it.startsWith("okunma") || it.startsWith("butun") }) return Said(PersonDeed.OPEN_CHAT, who)
        }
        return null
    }

    private class Part(val stem: String, val whole: String, val ending: String) {
        /** "Ayşe'ye", "Mehmet'e", and without the apostrophe "aysegule", "babama". */
        val isGoal get() = if (ending.isNotEmpty()) ending in setOf("e", "a", "ye", "ya", "ne", "na") else whole.length > 3 && (whole.endsWith("ye") || whole.endsWith("ya") || whole.endsWith("ma") || whole.endsWith("me") || whole.endsWith("e") || whole.endsWith("a"))
    }

    private fun names(words: List<Part>, job: (String) -> Boolean): List<String> =
        words.filterNot { job(it.whole) || it.whole in filler || it.stem in filler }.map { it.stem }.filter { it.isNotEmpty() }
}
