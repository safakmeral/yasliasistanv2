package tr.yasliasistan.core.decision.rules

import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.text.TurkishText

/**
 * Matches the name part of a command against app labels.
 *
 * Words are joined without spaces before comparing, so "whats app" equals "WhatsApp" and
 * "e devleti" equals "e-Devlet" + case ending. Exact (whole label) matches win; only when there is
 * none are partial matches (a run of label words, at least [MIN_PARTIAL_LENGTH] letters) used.
 */
object AppNameMatcher {

    class Result(val apps: List<InstalledApp>, val exact: Boolean)

    private const val MIN_PARTIAL_LENGTH = 3

    /** Words that are not part of an app name ("uygulamasını", "lütfen", question particles). */
    private val fillerWords = setOf(
        "mi", "mu", "misin", "musun", "misiniz", "musunuz", "lutfen", "bana", "benim", "bir", "icin",
        "hemen", "simdi", "su", "sunu", "o", "onu", "bu", "bunu", "de", "da", "ki", "hadi", "haydi", "bakalim",
        "uygulama", "uygulamasi", "uygulamasini", "uygulamasina", "uygulamayi", "uygulamaya",
        "program", "programi", "programini", "olan", "olani", "olanini",
    )

    fun nameKey(tokens: List<String>): String = tokens.filterNot { it in fillerWords }.joinToString("")

    fun match(key: String, apps: List<InstalledApp>): Result {
        if (key.isEmpty()) return Result(emptyList(), exact = false)
        val exact = apps.filter { TurkishText.isStemWithSuffix(key, labelKey(it)) }
        if (exact.isNotEmpty()) return Result(exact, exact = true)
        val partial = apps.filter { app -> partialKeys(app).any { TurkishText.isStemWithSuffix(key, it) } }
        if (partial.isNotEmpty()) return Result(partial, exact = false)
        // "Yutup", "vatsap", "feysbuk": how the name is said, or how the recognizer wrote it down.
        SPOKEN.firstOrNull { (said, _) -> said.any { TurkishText.isStemWithSuffix(key, it) } }?.let { (_, real) ->
            val known = apps.filter { labelKey(it) == real }
            if (known.isNotEmpty()) return Result(known, exact = true)
        }
        return Result(closest(key, apps), exact = false)
    }

    /**
     * A slip of a letter or two ("istanbul kard", "instegram"): the nearest name, only when it is clearly
     * the nearest. The caller asks first, because such a match is never exact.
     */
    private fun closest(key: String, apps: List<InstalledApp>): List<InstalledApp> {
        if (key.length < MIN_FUZZY_LENGTH) return emptyList()
        val scored = apps.mapNotNull { app ->
            val label = labelKey(app)
            if (label.length < MIN_FUZZY_LENGTH || label[0] != key[0]) return@mapNotNull null
            val allowed = if (label.length >= LONG_NAME) 2 else 1
            val distance = ENDINGS.filter { key.endsWith(it) && key.length - it.length >= MIN_FUZZY_LENGTH }
                .minOf { distance(key.dropLast(it.length), label, allowed) }
            if (distance <= allowed) app to distance else null
        }
        val best = scored.minOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == best }.map { it.first }.takeIf { it.size <= MAX_CLOSE }.orEmpty()
    }

    /** Edit distance; anything over [limit] is reported as limit + 1. */
    internal fun distance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return minOf(row[b.length], limit + 1)
    }

    private const val MIN_FUZZY_LENGTH = 5
    private const val LONG_NAME = 8
    private const val MAX_CLOSE = 2
    private val ENDINGS = listOf("", "i", "u", "yi", "yu", "a", "e", "ya", "ye", "da", "de", "ta", "te", "in", "un")

    private val SPOKEN: List<Pair<Set<String>, String>> = listOf(
        setOf("yutup", "yutub", "yutube", "youtup", "yotup", "yotube", "utube") to "youtube",
        setOf("vatsap", "watsap", "vatsapp", "watsapp", "vadsap", "whatsap", "votsap", "vatsup", "whatsup") to "whatsapp",
        setOf("feysbuk", "feyzbuk", "facebok", "feysbok", "face", "feys") to "facebook",
        setOf("insta", "instegram", "istagram", "instigram", "inistagram") to "instagram",
        setOf("gugil", "gogil", "gugul", "googil") to "google",
        setOf("krom", "chrom", "kurom") to "chrome",
        setOf("mesenger", "mesincir", "mesencir") to "messenger",
        setOf("spotifay", "sipotify", "ispotify") to "spotify",
        setOf("netfliks", "netflik") to "netflix",
        setOf("tiktak", "tikitok", "tiktok") to "tiktok",
        setOf("edevlet", "idevlet") to "edevletkapisi",
        setOf("enabiz", "nabiz") to "enabiz",
    )

    private fun labelKey(app: InstalledApp) = TurkishText.tokens(app.label).joinToString("")

    /** Every contiguous run of label words except the whole label. */
    private fun partialKeys(app: InstalledApp): List<String> {
        val words = TurkishText.tokens(app.label)
        val keys = mutableListOf<String>()
        for (from in words.indices) {
            for (to in from + 1..words.size) {
                if (from == 0 && to == words.size) continue
                val key = words.subList(from, to).joinToString("")
                if (key.length >= MIN_PARTIAL_LENGTH) keys += key
            }
        }
        return keys
    }
}
