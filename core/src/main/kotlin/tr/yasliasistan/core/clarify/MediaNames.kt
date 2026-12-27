package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.rules.AppNameMatcher
import tr.yasliasistan.core.text.TurkishText

/**
 * Well-known singers, so that the name alone ("Müslüm Gürses", "Müslüm Gürses aç") is understood on the
 * phone. The recognizer writes no capital letters, so a name cannot be told from other words by its look.
 * Public names only; a singer who is missing is still found with "... dinlemek istiyorum" or "... aç".
 */
internal object MediaNames {
    private val names = listOf(
        "Müslüm Gürses", "Orhan Gencebay", "Ferdi Tayfur", "İbrahim Tatlıses", "Neşet Ertaş", "Zeki Müren", "Bülent Ersoy", "Barış Manço", "Cem Karaca", "Sezen Aksu",
        "Ajda Pekkan", "Nilüfer", "Emel Sayın", "Muazzez Abacı", "Muazzez Ersoy", "Müzeyyen Senar", "Safiye Ayla", "Hamiyet Yüceses", "Aşık Veysel", "Aşık Mahzuni Şerif",
        "Ahmet Kaya", "Selda Bağcan", "Edip Akbayram", "Erkin Koray", "Fikret Kızılok", "Kayahan", "Yıldız Tilbe", "Sibel Can", "Ebru Gündeş", "Kibariye",
        "Hakkı Bulut", "Cengiz Kurtoğlu", "Ümit Besen", "Arif Susam", "Selami Şahin", "Coşkun Sabah", "Ahmet Özhan", "Mustafa Keser", "Nuri Sesigüzel", "Bedia Akartürk",
        "Belkıs Akkale", "Sabahat Akkiraz", "Arif Sağ", "Musa Eroğlu", "Yavuz Bingöl", "Zara", "Volkan Konak", "Kazım Koyuncu", "Ankaralı Turgut", "Özay Gönlüm",
        "Nurettin Rençber", "Mahsun Kırmızıgül", "Özcan Deniz", "Alişan", "Azer Bülbül", "Hüseyin Altın", "Bergen", "Esengül", "Gülden Karaböcek", "Neşe Karaböcek",
        "Kamuran Akkor", "Nükhet Duru", "Erol Evgin", "İlhan İrem", "Tanju Okan", "Yıldırım Gürses", "Berkant", "Alpay", "Timur Selçuk", "Münir Nurettin Selçuk",
        "Tarkan", "Mustafa Sandal", "Serdar Ortaç", "Kenan Doğulu", "Candan Erçetin", "Sertab Erener", "Levent Yüksel", "Haluk Levent", "Teoman", "Duman",
        "Şebnem Ferah", "Funda Arar", "Sıla", "Hadise", "Gülşen", "Murat Boz", "Yalın", "Ferhat Göçer", "Rafet El Roman", "Mabel Matiz",
        "Melek Mosso", "Buray", "Zerrin Özer", "Ferdi Özbeğen", "Grup Yorum", "Moğollar", "MFÖ", "Yeni Türkü", "Ezginin Günlüğü", "Zülfü Livaneli",
    )
    private val byWords = names.associateBy { TurkishText.tokens(it).joinToString(" ") }

    /** The singer all of [words] name ("müslüm gürsesi", "müslüm kürses"); null = none. */
    fun find(words: List<String>): String? {
        if (words.isEmpty() || words.size > MAX_WORDS) return null
        val said = words.joinToString(" ")
        byWords[said]?.let { return it }
        return byWords.entries.firstOrNull { (key, _) ->
            val k = key.split(' ')
            k.size == words.size && k.size > 1 && k.indices.all { i -> sameWord(words[i], k[i], last = i == k.lastIndex) }
        }?.value ?: byWords.entries.firstOrNull { (key, _) -> key.length >= MIN_SINGLE && ' ' !in key && words.size == 1 && TurkishText.isStemWithSuffix(said, key) }?.value
    }

    private fun sameWord(said: String, name: String, last: Boolean): Boolean {
        if (said == name || (last && TurkishText.isStemWithSuffix(said, name))) return true
        // One wrong letter in a longer word; the other word of the name must fit as well.
        return name.length >= MIN_FUZZY && AppNameMatcher.distance(said, name, 1) <= 1
    }

    private const val MAX_WORDS = 4
    private const val MIN_SINGLE = 5
    private const val MIN_FUZZY = 5
}
