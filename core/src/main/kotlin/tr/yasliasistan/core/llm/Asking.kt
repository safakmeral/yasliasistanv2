package tr.yasliasistan.core.llm

import tr.yasliasistan.core.text.TurkishText

/**
 * A question about the world ("köfte nasıl yapılır", "İstanbul ne zaman fethedildi") has nothing to do with the page in
 * front: it goes to the model without the page, and what comes back is said, never a page of search results.
 */
object Asking {
    private val ASKS = Regex(
        "\\bnasil (yapil|pisir|ekil|dikil|temizlen|cikar|yazil|saklan|kullanil|olus|sulan|buda|haslan|demlen|iyiles)\\w*|\\bnasil \\w{2,}(lir|lur|nir|nur)$|\\bne demek\\b|\\bnasil (denir|soylenir|okunur|yazilir)$|\\bne (pisir|yese|giyse|hediye al|izlese|okusa|yemek yap)\\w*|\\bne yapabilir(im|iz)$|\\b(fikra|bilmece|masal|hikaye|siir|saka|atasozu|ninni)\\w* (\\w+ )?(anlat|sor|soyle|oku|yap|patlat)\\w*$|\\b(film|dizi|kitap|yemek|hediye|isim|spor|oyun) (oner|tavsiye)\\w*|\\bnedir\\b|\\bne ise yarar\\b|\\bkim(dir|di)\\b|\\btarif(i|ler|leri)?( ver| soyle| anlat| lazim)?$|" +
            "\\b(neden|niye|nicin) \\w+|\\bne zaman (kuruldu|dogdu|oldu|fethedildi|basladi|bitti|icat edildi|yapildi|yazildi|budanir|ekilir|dikilir|toplanir|sulanir|acar|yenir)\\b|\\b(kim) (buldu|icat etti|yapti|yazdi|kurdu)\\b|\\b(en \\w+ (\\w+ )?)(hangisi|neresi|kim|nerede)\\b",
    )

    /** Words that make it a question about this phone, this page or somebody's own things. */
    private val HERE = Regex("^(bu|su|o|bununla|sununla|onunla|bundan|bunu|sunu|bunun|sunun|bunlar|bunlari|buradaki|burada|burasi)$|^(ekran|sayfa|telefon|uygulama|pil|sarj|mesaj|bildirim|ayar|internet|wifi|ses|foto|resim|resm|video|kamera|alarm|arama|numara|whatsap|youtub|google)\\w*$")
    private val SEARCHES = setOf("ara", "arat", "bul", "goster", "ac", "site", "sitesi")

    fun aboutTheWorld(raw: String): Boolean {
        val t = TurkishText.tokens(raw.substringBefore('\n'))
        return t.size in 2..14 && ASKS.containsMatchIn(t.joinToString(" ")) && t.none { HERE.matches(it) || it in SEARCHES }
    }

    private val SEARCH = Regex("^(internette|google\\S*|internetten) .+ ara$")

    /** [command]: what the model made of it. A search instead of an answer is read and told. */
    fun told(command: String?, raw: String): String? =
        if (command != null && aboutTheWorld(raw) && SEARCH.matches(command.trim().trimEnd('.').lowercase())) lookUp(raw) else command

    fun lookUp(raw: String) = "internetten bak: " + raw.substringBefore('\n').trim().trimEnd('.', '?', '!')
}
