package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.text.TurkishText

/** Splits a spoken message command into the person and the words to write (B2). */
internal object MessageWords {

    private fun isSay(w: String) = CommandWords.isMessageVerb(w) || CommandWords.isVerbOf(w, "soyle") || w in setOf("yazar", "atar", "yazip", "soyler")

    /** A message or photo for someone: its text may hold any word, so no everyday rule may read it. */
    fun isToPerson(raw: String): Boolean {
        val t = TurkishText.tokens(raw)
        if ("diye" in t && t.any(::isSay) && t.none { it.startsWith("hatirlat") }) return true
        val p = PersonIntent.parse(t) ?: return false
        return when (p.kind) {
            PersonIntent.Kind.MESSAGE -> true
            // "Fotoğraf çek" is the camera; "çek" sends only next to a messaging word or a person.
            PersonIntent.Kind.PHOTO -> !isCamera(t)
            PersonIntent.Kind.CALL -> p === PersonIntent.UNSUPPORTED || p.channel.isWhatsApp
        }
    }

    /** "Fotoğraf çek", "bir resmimi çek": the only verb is "çek", nothing is sent anywhere. */
    fun isCamera(t: List<String>): Boolean =
        t.any(CommandWords::isPhotoNoun) && t.any { CommandWords.isVerbOf(it, "cek") } &&
            t.none { CommandWords.isWhatsApp(it) || CommandWords.isSendStem(it) || CommandWords.isVerbOf(it, "at", "yolla", "ilet", "gonder") }

    class Split(val person: List<String>, val text: String)

    /**
     * "Ayşe'ye geç kalacağım diye mesaj at" -> [ayse], "geç kalacağım". [knownName]: do these words
     * name a saved contact. null = no person at the start or no message text.
     */
    fun split(raw: String, knownName: (List<String>) -> Boolean): Split? {
        val all = SpokenWords.of(raw).words
        if (all.none { w -> w.norm.split(' ').any(::isSay) }) return null
        val words = all.dropWhile { isLead(it.norm) }
        val n = personLength(words, knownName)
        if (n == 0) return null
        val person = words.take(n).flatMap { it.norm.split(' ') }
        var rest = words.drop(n).dropWhile { isLead(it.norm) || it.norm == "diye" }
        // "... mesaj at, geç kalıyorum (de)": the verb comes first, the text after it.
        if (rest.isNotEmpty() && isSay(rest.first().norm)) {
            rest = rest.drop(1).dropWhile { it.norm in politeVerbs || it.norm == "ki" || it.norm == "de" || it.norm == "lutfen" }
            rest = rest.dropLastWhile { it.norm == "de" || it.norm == "yaz" || it.norm == "diye" || it.norm == "lutfen" }
        } else {
            rest = rest.dropLastWhile { it.norm in politeVerbs || it.norm == "lutfen" }
            if (rest.isEmpty() || !isSay(rest.last().norm)) return null
            // "geleceğimi söyle" reports a sentence instead of dictating it: not ours without "diye".
            val said = CommandWords.isVerbOf(rest.last().norm, "soyle") || rest.last().norm == "soyler"
            rest = rest.dropLast(1).dropLastWhile { isLead(it.norm) }
            if (said && rest.lastOrNull()?.norm != "diye") {
                val last = rest.lastOrNull() ?: return null
                // "Geç kalacağımı söyle", "selam söyle": said again as the user would say it to that person.
                if (!TO_COME.matches(last.norm) && last.norm !in GREETINGS) return null
                val raw = if (last.norm in GREETINGS) last.raw else last.raw.dropLast(1)
                return Split(person, capital((rest.dropLast(1).map { it.raw } + raw).joinToString(" ")).take(MAX_TEXT))
            }
            if (rest.lastOrNull()?.norm == "diye") rest = rest.dropLast(1)
        }
        if (rest.isEmpty() || rest.all { CommandWords.isFiller(it.norm) || CommandWords.isPhotoNoun(it.norm) }) return null
        val text = rest.joinToString(" ") { it.raw }.trim()
        return Split(person, text.replaceFirstChar { if (it == 'i') 'İ' else it.uppercaseChar() }.take(MAX_TEXT))
    }

    /** "Selam söyle", "geç kalacağımı söyle": a word to pass on to somebody. */
    fun isWordToPass(t: List<String>): Boolean {
        val w = t.dropLastWhile { it in politeVerbs || it == "lutfen" }
        // "Ablama söyle geliyorum": the word comes after.
        val said = w.indexOfFirst { CommandWords.isVerbOf(it, "soyle") }
        if (said in 1..2 && w.size >= said + 2 && w[0] !in setOf("bana", "bize", "sana") && w[said - 1].last() in "ea") return true
        if (w.size < 3 || !(CommandWords.isVerbOf(w.last(), "soyle", "ilet") || w.last() == "soyler")) return false
        return w[w.size - 2] in GREETINGS || TO_COME.matches(w[w.size - 2])
    }

    /** "... yaz", "... gönder": something is to be written, with no messaging word. */
    fun endsWithWrite(raw: String): Boolean {
        val t = TurkishText.tokens(raw).dropLastWhile { it in politeVerbs || it == "lutfen" }
        return t.size >= 3 && CommandWords.isMessageVerb(t.last()) && t.none(CommandWords::isPhotoNoun)
    }

    /** "Helenim'e merhaba" (the verb was not said or not heard): a saved person in "to" form, then words. */
    fun splitBare(raw: String, isNameWord: (String) -> Boolean, knownName: (List<String>) -> Boolean): Split? {
        val words = SpokenWords.of(raw).words.dropWhile { isLead(it.norm) }
        val n = personLength(words, knownName)
        if (n == 0) return null
        val person = words.take(n).flatMap { it.norm.split(' ') }
        if (!knownName(person)) return null
        // "Ayşe saat kaçta gelecek" talks about her; "Ayşe'ye ..." is for her.
        if (words[n - 1].ending.isEmpty() && isNameWord(person.last())) return null
        val rest = words.drop(n).filterIndexed { i, w -> !(isLead(w.norm) && i == 0) }.dropLastWhile { it.norm == "diye" }
        if (rest.isEmpty() || rest.all { CommandWords.isFiller(it.norm) || isLead(it.norm) }) return null
        return Split(person, capital(rest.joinToString(" ") { it.raw }.trim()).take(MAX_TEXT))
    }

    /** The answer to "Ne yazmamı istersiniz?": "merhaba yaz", "merhaba diye yaz" -> "Merhaba". */
    fun answerText(raw: String): String {
        val words = raw.trim().split(Regex("\\s+"))
        val last = TurkishText.tokens(words.last()).singleOrNull()
        var text = if (words.size > 1 && last in setOf("yaz", "yazar", "yazin", "yazsana")) words.dropLast(1) else words
        if (text.size > 1 && text.size < words.size && TurkishText.tokens(text.last()).singleOrNull() == "diye") text = text.dropLast(1)
        return capital(text.joinToString(" "))
    }

    private fun capital(text: String) = text.replaceFirstChar { if (it == 'i') 'İ' else it.uppercaseChar() }

    private val politeVerbs = setOf("misin", "misiniz", "musun", "musunuz", "abilir", "olur", "mu")

    /** Channel and joining words around the person: "WhatsApp'tan", "bir mesaj", "kısa". */
    private fun isLead(w: String) =
        CommandWords.isWhatsApp(w) || CommandWords.isBusiness(w) || CommandWords.isSms(w) || CommandWords.isMessageNoun(w) ||
            w in setOf("lutfen", "bir", "bana", "hemen", "simdi", "uzerinden", "ile", "icin", "kisa", "app", "hadi", "sunu", "yardimci", "hey", "tane", "liva", "levi")

    private fun personLength(words: List<SpokenWords.Word>, known: (List<String>) -> Boolean): Int {
        // An apostrophe ending marks where the name stops: "Ayşe Yılmaz'a".
        val marked = words.take(MAX_NAME_WORDS + 1).indexOfFirst { it.ending in setOf("e", "a", "ye", "ya", "ne", "na") && !CommandWords.isWhatsApp(it.norm) }
        if (marked >= 0) return marked + 1
        for (n in minOf(MAX_NAME_WORDS, words.size - 1) downTo 1) {
            val name = words.take(n).flatMap { it.norm.split(' ') }
            if (name.last().last() in "ea" && name.none { isSay(it) || isLead(it) } && known(name)) return n
        }
        return 0
    }

    private val TO_COME = Regex(".+(ecegimi|acagimi)$")
    private val GREETINGS = setOf("selam", "selamlar", "merhaba", "gunaydin", "iyi geceler", "selamimi", "tesekkurler")
    private const val MAX_NAME_WORDS = 3
    private const val MAX_TEXT = 500
}
