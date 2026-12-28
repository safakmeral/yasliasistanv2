package tr.yasliasistan.core.context

import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.text.TurkishText

/** Notes and the shopping list the user dictates. They live only in [store], which the phone keeps for this app alone. */
class NoteBook(private val store: Store) {
    interface Store {
        fun read(list: String): List<String>
        fun write(list: String, items: List<String>)
    }

    /** Does the job and says what came of it. */
    fun run(n: DailyAction.Note): String {
        val list = if (n.shopping) SHOPPING else NOTES
        val now = store.read(list)
        return when (n.deed) {
            DailyAction.Note.Deed.ADD -> {
                val fresh = n.items.filterNot { new -> n.shopping && now.any { TurkishText.normalize(it) == TurkishText.normalize(new) } }
                if (fresh.isEmpty()) return "Bu zaten listenizde."
                store.write(list, (now + fresh).takeLast(MAX_ITEMS))
                if (n.shopping) "Listeye yazdım: ${fresh.joinToString(", ")}." else if (PLACED.containsMatchIn(TurkishText.normalize(fresh.last()))) "Aklımda tuttum. Yerini sorarsanız söylerim." else "Not ettim. “Notlarımı oku” derseniz okurum."
            }
            DailyAction.Note.Deed.READ -> when {
                now.isEmpty() -> if (n.shopping) "Alışveriş listeniz boş. “Listeye süt ekle” diyebilirsiniz." else "Hiç notunuz yok. “Not al” deyip söylemeniz yeterli."
                n.shopping -> "Listenizde ${now.size} şey var: ${now.joinToString(", ")}."
                now.size == 1 -> "Notunuz: ${now[0]}."
                // The newest one is most likely the one that is wanted.
                else -> "${now.size} notunuz var. " + now.asReversed().take(MAX_SAID).mapIndexed { i, s -> "${ORDER[i]}: $s." }.joinToString(" ") + if (now.size > MAX_SAID) " Daha eskileri de var." else ""
            }
            DailyAction.Note.Deed.FIND -> tr.yasliasistan.core.clarify.Notes.find(now, TurkishText.tokens(n.items.joinToString(" ")))?.let { "Bana şöyle demiştiniz: $it." }
                ?: "Bunu bana söylememiştiniz. “Gözlüğümü çekmeceye koydum” gibi söylerseniz aklımda tutarım."
            DailyAction.Note.Deed.REMOVE -> {
                val gone = now.filter { have -> n.items.any { same(it, have) } }
                if (gone.isEmpty()) return "Bunu listenizde bulamadım."
                store.write(list, now - gone.toSet())
                "Listeden çıkardım: ${gone.joinToString(", ")}."
            }
            DailyAction.Note.Deed.CLEAR -> {
                if (now.isEmpty()) return if (n.shopping) "Listeniz zaten boş." else "Zaten hiç notunuz yok."
                store.write(list, emptyList())
                if (n.shopping) "Alışveriş listenizi boşalttım." else "Notlarınızı sildim."
            }
        }
    }

    /** "Sütü", "ekmeği" name "süt", "ekmek": the ending and the softened last letter are let go. */
    private fun same(said: String, kept: String): Boolean {
        val a = TurkishText.tokens(said)
        val b = TurkishText.tokens(kept)
        if (a.isEmpty() || a.size > b.size) return false
        return a.all { w -> b.any { k -> w == k || (k.length >= 2 && w.length - k.length in 0..3 && w.startsWith(k.dropLast(if (k.length > 3) 1 else 0))) } }
    }

    companion object {
        const val NOTES = "notlar"
        const val SHOPPING = "alisveris"
        private val PLACED = Regex("\\b(koydum|biraktim|sakladim|park ettim|yerlestirdim)\\b")
        private const val MAX_ITEMS = 200
        private const val MAX_SAID = 5
        private val ORDER = listOf("Sonuncusu", "Ondan önceki", "Üçüncüsü", "Dördüncüsü", "Beşincisi")
    }
}
