package tr.yasliasistan.app.device

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.SystemClock
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.masking.MakerWords
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads an installed app's own texts (in the language it shows now) once and remembers their hashes, so masking can
 * tell the maker's words from the user's ([MakerWords]). Nothing leaves the phone. Blocking the first time (a few
 * hundred ms); called from the worker that prepares a cloud request.
 */
class AppWords(private val context: Context) {
    private val known = ConcurrentHashMap<String, MakerWords>()
    private var language = ""

    fun has(packageName: String, text: String): Boolean {
        val now = context.resources.configuration.locales.toLanguageTags()
        if (now != language) {
            known.clear()
            language = now
        }
        return known.getOrPut(packageName) { load(packageName) }.has(text)
    }

    /** The texts of [packages] are read beforehand, so the first question about their pages does not wait. */
    fun prepare(packages: Collection<String?>) = Thread({
        packages.filterNotNull().distinct().filterNot(known::containsKey).forEach { has(it, "x") }
    }, "app-words").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }.start()

    private fun load(packageName: String): MakerWords {
        val started = SystemClock.elapsedRealtime()
        val words = runCatching {
            val res = context.packageManager.getResourcesForApplication(packageName)
            @Suppress("DEPRECATION") // the app's texts in the phone's language, also when our own process started in another one
            res.updateConfiguration(Configuration(context.resources.configuration), context.resources.displayMetrics)
            MakerWords(texts(res))
        }.getOrElse { MakerWords(emptySequence()) }
        SafeLog.event(TAG, "app texts: ${words.size} in ${SystemClock.elapsedRealtime() - started} ms")
        return words
    }

    /** Resource numbers run without gaps: 0x7fTTNNNN, type TT, entry NNNN. */
    private fun texts(res: Resources): Sequence<CharSequence> = sequence {
        for (type in 1..MAX_TYPES) {
            val first = (APP_PACKAGE shl 24) or (type shl 16)
            val kind = (0..FIRST_TRIES).firstNotNullOfOrNull { i -> runCatching { res.getResourceTypeName(first + i) }.getOrNull() } ?: continue
            if (kind != "string" && kind != "plurals" && kind != "array") continue
            var missing = 0
            for (i in 0..0xffff) {
                val id = first + i
                val found: List<CharSequence>? = runCatching {
                    when (kind) {
                        "string" -> listOf(res.getText(id))
                        "plurals" -> listOf(1, 5).map { n -> res.getQuantityText(id, n) }
                        else -> res.getTextArray(id).filterNotNull()
                    }
                }.getOrNull()
                if (found == null) {
                    if (++missing > MAX_GAP) break
                } else {
                    missing = 0
                    yieldAll(found)
                }
            }
        }
    }

    private companion object {
        const val TAG = "AppWords"
        const val APP_PACKAGE = 0x7f
        const val MAX_TYPES = 40
        const val FIRST_TRIES = 3

        /** An entry may be missing in this phone's language or shape. */
        const val MAX_GAP = 60
    }
}
