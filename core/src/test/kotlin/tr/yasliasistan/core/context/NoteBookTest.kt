package tr.yasliasistan.core.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.decision.DailyAction.Note
import tr.yasliasistan.core.decision.DailyAction.Note.Deed

class NoteBookTest {
    private val kept = HashMap<String, List<String>>()
    private val book = NoteBook(object : NoteBook.Store {
        override fun read(list: String) = kept[list].orEmpty()
        override fun write(list: String, items: List<String>) { kept[list] = items }
    })

    private fun shop(deed: Deed, vararg items: String) = book.run(Note(deed, true, items.toList()))

    @Test
    fun theShoppingListGrowsAndShrinks() {
        assertEquals("Listeye yazdım: süt, ekmek, maden suyu.", shop(Deed.ADD, "süt", "ekmek", "maden suyu"))
        assertEquals("Bu zaten listenizde.", shop(Deed.ADD, "Süt"))
        assertEquals("Listenizde 3 şey var: süt, ekmek, maden suyu.", shop(Deed.READ))
        assertEquals("Listeden çıkardım: süt.", shop(Deed.REMOVE, "sütü"))
        assertEquals("Listeden çıkardım: ekmek.", shop(Deed.REMOVE, "ekmeği"))
        assertEquals("Bunu listenizde bulamadım.", shop(Deed.REMOVE, "peyniri"))
        assertEquals("Alışveriş listenizi boşalttım.", shop(Deed.CLEAR))
        assertTrue(shop(Deed.READ).startsWith("Alışveriş listeniz boş."))
    }

    @Test
    fun notesAreReadNewestFirst() {
        book.run(Note(Deed.ADD, false, listOf("yarın kargo gelecek")))
        assertEquals("Notunuz: yarın kargo gelecek.", book.run(Note(Deed.READ, false)))
        book.run(Note(Deed.ADD, false, listOf("kapıcıya para ver")))
        assertEquals("2 notunuz var. Sonuncusu: kapıcıya para ver. Ondan önceki: yarın kargo gelecek.", book.run(Note(Deed.READ, false)))
        assertEquals("Notlarınızı sildim.", book.run(Note(Deed.CLEAR, false)))
    }

    @Test
    fun aThingIsFoundByItsName() {
        book.run(Note(Deed.ADD, false, listOf("gözlüğümü çekmeceye koydum")))
        book.run(Note(Deed.ADD, false, listOf("arabamı eksi ikiye park ettim")))
        assertEquals("Bana şöyle demiştiniz: gözlüğümü çekmeceye koydum.", book.run(Note(Deed.FIND, false, listOf("gözlüğüm"))))
        assertEquals("Bana şöyle demiştiniz: arabamı eksi ikiye park ettim.", book.run(Note(Deed.FIND, false, listOf("arabayı"))))
        assertTrue(book.run(Note(Deed.FIND, false, listOf("anahtar"))).startsWith("Bunu bana söylememiştiniz."))
    }
}
