package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.rules.AppNameMatcher
import tr.yasliasistan.core.text.TurkishText

/**
 * Puts right a misheard command word ("fenri aç", "alamı kapat", "titreşme al") when nothing on the phone
 * understood the sentence. Only words of the fixed command list are written in, one letter away from what
 * was heard; a word the list knows, a number, a name of the address book or an app stays as it is.
 * The caller reads the result back unless it is harmless.
 */
class CommandRepair(
    /** Words that mean something on this phone (names, apps): never changed. */
    private val isKnownName: (String) -> Boolean = { false },
) {
    fun repair(command: Command): Command? {
        val words = SpokenWords.of(command.raw).words
        if (words.size !in 1..MAX_WORDS) return null
        var changed = 0
        val fixed = words.map { w ->
            val n = w.norm
            if (n.length < MIN_LENGTH || ' ' in n || n.any(Char::isDigit) || n in vocabulary || Daily.isPolite(n) || isKnownName(n)) return@map w.raw
            val near = vocabulary.filter { it.length >= MIN_LENGTH && it[0] == n[0] && AppNameMatcher.distance(n, it, 1) == 1 }
            val best = near.singleOrNull() ?: return@map w.raw
            changed++
            best
        }
        if (changed == 0 || changed > MAX_CHANGES) return null
        // At least one word must have been heard right.
        if (changed == words.size) return null
        return Command(fixed.joinToString(" "))
    }

    private companion object {
        const val MIN_LENGTH = 4
        const val MAX_WORDS = 10
        const val MAX_CHANGES = 2

        /** Normalized words of the everyday commands. */
        val vocabulary: Set<String> = TurkishText.tokens(
            """
            alarm alarmı alarmlar alarmları alarmlarımı zamanlayıcı zamanlayıcıyı hatırlat hatırlatıcı uyandır dakika saat saniye yarın sabah öğlen akşam gece
            feneri fener bluetooth bluetoothu kablosuz karanlık aydınlık konumu mobil veriyi internet interneti ekranı ekran parlaklığı parlaklık yazıları büyüt küçült
            sesi sesini sessize sessizden titreşime titreşimden telefonu telefonun medya müzik müziği müziğin yükselt arttır artır azalt kapat kapatır
            mesaj gönder fotoğraf fotoğrafı fotoğrafları kamerayı galeriyi video videoyu rehber rehbere numarayı görüntülü
            bildirimleri bildirimlerimi youtube whatsapp whatsapptan harita haritada nerede eczane hastane şarkı şarkısı türkü dinlemek istiyorum izlemek
            pazartesi salı çarşamba perşembe cuma cumartesi pazar ayarla başlat durdur göster kurar kaldır iptal zil zilini
            """,
        ).toSet()
    }
}
