package tr.yasliasistan.core.dialog

import tr.yasliasistan.core.text.TurkishText
import tr.yasliasistan.core.wake.WakePhrase

/** Fixed spoken commands (PLAN G-17, V-12/TK-16; FG-12, FG-13, FG-23). */
enum class VoiceCommand {
    /** "Dur": stops whatever runs (FG-23). Highest priority. */
    STOP,

    /** "Tamam, hatırladım": "Tamam, kapatıyorum." and stop (FG-13). */
    REMEMBERED,

    /** "Baştan anlat": the explanation / guidance starts again from its first step (FG-12). */
    RESTART,

    /** "Tekrar söyle": the last sentence again. */
    REPEAT,

    /** "Neden": the layered explanation of G-39 (FG-15). */
    WHY,

    /** "Yavaş konuş": slow speech rate (G-08 setting) and the last sentence again (docs/SAPMALAR.md). */
    SLOWER,
}

/**
 * On-device matcher for [VoiceCommand] (no cloud, before any rule). A command is recognized only when
 * the whole utterance is the command, so "durumu söyle" or "annemi ara" never stop anything.
 * Polite fillers ("lütfen", "biraz") are ignored; words of six or more letters may differ by one
 * letter (recognizer slips such as "hatırladın"); shorter words must match exactly.
 * "Tekrar et" is not here: it means "do it again" (G-39). Never logs the text.
 */
object VoiceCommands {

    private val fillers = setOf(
        "lutfen", "hadi", "haydi", "bir", "biraz", "sen", "siz", "ben", "artik", "ya", "simdi",
        "misin", "musun", "misiniz", "musunuz",
    )

    // ASCII-folded phrases (TurkishText) after the fillers are removed.
    private val table: Map<VoiceCommand, List<String>> = mapOf(
        VoiceCommand.STOP to listOf(
            "dur", "dur dur", "durdur", "durun", "dursana", "sus", "yeter", "kes", "vazgec", "vazgectim",
            "iptal", "iptal et", "tamam dur",
        ),
        VoiceCommand.REMEMBERED to listOf(
            "tamam hatirladim", "hatirladim", "hatirladim tamam", "tamam hatirladim tesekkurler",
            "tamam hatirladim tesekkur ederim", "tamam anladim hatirladim",
        ),
        VoiceCommand.RESTART to listOf(
            "bastan anlat", "en bastan anlat", "bastan basla", "en bastan", "bastan al", "bastan soyle",
            "yeniden anlat", "bastan anlatir",
        ),
        VoiceCommand.REPEAT to listOf(
            "tekrar soyle", "tekrar soyler", "tekrarla", "tekrarlar", "daha soyle", "tekrar soyleyin",
            "ne dedin", "ne dediniz", "anlamadim", "duyamadim", "duymadim", "efendim",
        ),
        VoiceCommand.WHY to listOf("neden", "niye", "nicin", "neden ki", "niye ki", "peki neden", "ama neden"),
        VoiceCommand.SLOWER to listOf(
            "yavas konus", "yavas", "daha yavas", "daha yavas konus", "yavas soyle", "yavas konusur",
            "yavas konusun", "daha yavas konusur", "yavas oku",
        ),
    )

    private val entries: List<Pair<VoiceCommand, List<String>>> =
        table.flatMap { (command, phrases) -> phrases.map { command to it.split(' ') } }

    /**
     * M-2b: what the recognizer made of a lone "Dur" in the measurement ("Buz", "Duz", "Düz").
     * Accepted only when it is the whole utterance (one word, no fillers): stopping is always safe,
     * and "düz" inside a sentence never stops anything. The on-screen Dur button stays the main way.
     */
    private val stopSoundAlikes = setOf("buz", "duz")

    /** Said to the assistant itself: it goes away, whatever plays or was done last. */
    private val goodbyes = setOf(
        "kapan", "kapanabilirsin", "tamam kapan", "tamam kapanabilirsin", "kapat kendini", "kendini kapat", "gidebilirsin", "tamam gidebilirsin", "git", "tamam git", "isim bitti", "tamam isim bitti",
        "gorusuruz", "tesekkurler", "tesekkur ederim", "cok tesekkur ederim", "tamam tesekkurler", "tamam tesekkur ederim", "tamam sag ol", "tamam sagol", "sag ol", "sagol", "eyvallah",
        "hosca kal", "hoscakal", "hosca kalin", "hoscakalin", "gule gule", "iyi geceler", "iyi gunler", "iyi aksamlar", "gorusmek uzere", "allahaismarladik", "bay bay",
    )

    private val farewells = setOf(
        "tesekkurler", "tesekkur", "tesekkur ederim", "cok tesekkurler", "cok tesekkur ederim", "sag ol", "sagol", "sag olun", "sagolun",
        "cok sagol", "cok sag ol", "eyvallah", "tamam", "tamam bu kadar", "bu kadar", "hepsi bu", "hepsi bu kadar", "tamam tesekkurler",
        "tamam tesekkur ederim", "tamam sag ol", "tamam sagol", "yok", "yok sagol", "yok sag ol", "yok tesekkurler", "yok bu kadar",
        "baska yok", "hayir", "hayir tesekkurler", "hayir tesekkur ederim", "gerek yok", "istemiyorum", "kapat", "gorusuruz", "allah razi olsun",
    ) + goodbyes

    private val loneStop = Regex("d[ou][a-z]{0,2}|[st]ur|yet[ae]r")

    /**
     * "Dur" as the small model of "Liva" writes it ("doş", "sür"; measured 26.12.2026). Only during a
     * lesson and only when it is all that was said: the worst that can happen is that the lesson stops.
     */
    fun soundsLikeStop(text: String): Boolean {
        if (match(text) == VoiceCommand.STOP) return true
        val words = TurkishText.tokens(text).filterNot { it in fillers }
        return words.size == 1 && loneStop.matches(words[0])
    }

    /** B4: "teşekkürler", "tamam bu kadar": the user needs nothing more. Whole utterance only. */
    fun isFarewell(text: String): Boolean = polished(text) in farewells

    /** "Kapan", "tamam teşekkürler": clear also right after "Liva", when nothing was asked yet. */
    fun isGoodbye(text: String): Boolean = polished(text) in goodbyes

    /** "Kapan": closes also while a question of ours waits, unlike "teşekkürler", which may be what is to be written. */
    fun closesAnyway(text: String): Boolean = polished(text).let { it in goodbyes && CLOSING.containsMatchIn(it) }

    private val CLOSING = Regex("\\b(kapan\\w*|kapat|gidebilirsin|git)\\b")

    private fun polished(text: String): String =
        TurkishText.tokens(text).filterNot { it in setOf("lutfen", "simdilik", "artik", "canim", "yavrum", "evladim", "kizim", "oglum", "liva", "levi", "hadi", "sen") }.joinToString(" ")

    /** A command that ends with a lone "dur" or "vazgeç": nothing is to be done. */
    fun takenBack(text: String): Boolean {
        val words = TurkishText.tokens(text)
        return words.size >= 3 && words.last() in setOf("dur", "vazgec", "vazgectim")
    }

    fun match(text: String): VoiceCommand? {
        // "Liva, dur" counts like "dur".
        val all = TurkishText.tokens(WakePhrase.after(text) ?: text)
        if (all.size == 1 && all[0] in stopSoundAlikes) return VoiceCommand.STOP
        val words = all.filterNot { it in fillers }
        if (words.isEmpty() || words.size > MAX_WORDS) return null
        return entries.firstOrNull { (_, phrase) -> sameWords(words, phrase) }?.first
    }

    private fun sameWords(heard: List<String>, phrase: List<String>): Boolean =
        heard.size == phrase.size && heard.indices.all { near(heard[it], phrase[it]) }

    private fun near(a: String, b: String): Boolean {
        if (a == b) return true
        if (minOf(a.length, b.length) < MIN_FUZZY_LENGTH) return false
        return withinOneEdit(a, b)
    }

    /** Levenshtein distance <= 1. */
    internal fun withinOneEdit(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        val (short, long) = if (a.length <= b.length) a to b else b to a
        var i = 0
        while (i < short.length && short[i] == long[i]) i++
        if (i == short.length) return true
        return if (short.length == long.length) {
            short.substring(i + 1) == long.substring(i + 1)
        } else {
            short.substring(i) == long.substring(i + 1)
        }
    }

    private const val MAX_WORDS = 5
    private const val MIN_FUZZY_LENGTH = 6
}
