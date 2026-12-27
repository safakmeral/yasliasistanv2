package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** While the user chooses photos: "seçtim" is enough, the assistant presses "Bitti" itself (27.12.2026). */
object PhotoPicking {
    private val done = setOf("sectim", "sectik", "secildi", "bitti", "bitirdim", "tamam", "tamamdir", "oldu", "hazir", "ekle", "gonder", "yolla", "bukadar", "kadar", "devam", "hallettim", "koydum")
    private val glue = setOf("ben", "bu", "bunu", "bunlari", "onu", "su", "sunu", "fotografi", "fotograflari", "fotograf", "resmi", "resimleri", "hadi", "artik", "simdi", "sen", "tane", "bir", "iki", "uc", "hepsini", "hepsi", "lutfen", "evet", "et", "ya", "iste")

    /** The choosing is over; anything else said ("en üsttekini seç") is a wish of its own. */
    fun isDone(text: String): Boolean {
        val words = TurkishText.tokens(text)
        return words.isNotEmpty() && words.any { it in done } && words.all { it in done || it in glue }
    }

    /** The picker's own "Bitti" / "Ekle (2)" button. */
    val PRESS_DONE = StepPlanner { screen: ScreenSnapshot ->
        screen.elements.firstOrNull { e ->
            val words = e.label?.let(TurkishText::tokens).orEmpty()
            e.clickable && e.enabled && !e.editable && words.size in 1..3 && words[0] in BUTTONS && words.drop(1).all { it.all(Char::isDigit) || it == "adet" }
        }?.let { ScreenAction.Tap(ElementRef.of(it)) }
    }

    private val BUTTONS = setOf("bitti", "ekle", "tamam", "done", "add")
}
