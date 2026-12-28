package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ActionKind
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.screen.Bounds

/** The notebook: a job that worked once is repeated without the cloud, also with another name in it. */
class PlanNotesTest {
    private val yt = "com.google.android.youtube"
    private var saved: String? = null
    private var now = 1_000_000L
    private val store = object : NoteStore {
        override fun load() = saved
        override fun save(text: String) { saved = text }
    }
    private val notes = PlanNotes(store) { now }

    private val open = NoteStep(ActionKind.OPEN_APP, yt, appLabel = "YouTube", activity = "M")
    private fun typing(text: String) = NoteStep(ActionKind.TYPE, yt, "Ara", "$yt:id/search", text = text)
    private fun tap(label: String) = NoteStep(ActionKind.TAP, yt, label)

    private fun learnSong() = notes.add(
        "Müslüm Gürses videosu bul", "Açıyorum.", null, listOf(open, tap("Ara"), typing("Müslüm Gürses"), tap("Müslüm Gürses - Affet - 4 dakika")),
    )

    @Test
    fun aSimilarCommandIsDoneFromTheNoteWithItsOwnWords() {
        assertTrue(learnSong())
        val found = notes.find("Zeki Müren videosu bul lütfen", null)!!
        assertEquals("Zeki Müren", found.slot)
        val steps = PlanNotes.tasksOf(found)
        val field = el(1, "Ara", Bounds(0, 0, 900, 100), pkg = yt, editable = true)
        val typed = steps[2].planner.plan(screen(field, pkg = yt)) as ScreenAction.TypeText
        assertEquals("Zeki Müren", typed.text)
        val wrong = el(1, "Müslüm Gürses - Affet", Bounds(0, 0, 900, 300), pkg = yt)
        val advert = el(2, "Sponsorlu Zeki Müren albümü", Bounds(0, 300, 900, 600), pkg = yt)
        val right = el(3, "Zeki Müren - Gitme Sana Muhtacım", Bounds(0, 600, 900, 900), pkg = yt)
        assertEquals(3, (steps[3].planner.plan(screen(wrong, advert, right, pkg = yt)) as ScreenAction.Tap).target.id)
        assertNull(steps[3].planner.plan(screen(wrong, advert, pkg = yt)))
    }

    @Test
    fun anotherJobIsNotTakenForTheNote() {
        learnSong()
        for (said in listOf("videosu bul", "Zeki Müren resmi bul", "alarm kur", "Müslüm Gürses videosu sil", "")) assertNull(said, notes.find(said, null))
        notes.add("bildirimleri kapat", "Kapatıyorum.", null, listOf(open, tap("Bildirimler")))
        assertNotNull(notes.find("bildirimleri kapatır mısın", null))
        for (said in listOf("bildirimleri aç", "bildirimleri kapatma", "bildirimleri")) assertNull(said, notes.find(said, null))
        notes.add("saati 5 yap", "Yapıyorum.", null, listOf(open, tap("5")))
        assertNull(notes.find("saati 6 yap", null))
    }

    @Test
    fun aNoteFromInsideAnAppCountsOnlyThere() {
        notes.add("sesini kapat", "Kapatıyorum.", yt, listOf(tap("Sesi kapat")))
        assertNotNull(notes.find("sesini kapat", yt))
        assertNull(notes.find("sesini kapat", "com.android.settings"))
        assertFalse(notes.add("sesini kapat", "x", null, listOf(tap("Sesi kapat")))) // nobody knows where it began
    }

    @Test
    fun whatStandsOnTheScreenOfThatMomentIsNotLearned() {
        for (said in listOf("ilk haberi aç", "ikinci sonuca gir", "şunu beğen", "alttaki düğmeye bas")) assertFalse(said, notes.add(said, "x", yt, listOf(tap("Deprem"))))
    }

    @Test
    fun aNoteThatNoLongerFitsAndAnOldOneAreGone() {
        learnSong()
        notes.drop(notes.find("Zeki Müren videosu bul", null)!!.note)
        assertNull(notes.find("Zeki Müren videosu bul", null))
        learnSong()
        now += 181L * 24 * 60 * 60 * 1000
        assertNull(notes.find("Zeki Müren videosu bul", null))
    }

    @Test
    fun damagedStorageIsAnEmptyNotebook() {
        for (text in listOf("", "{", "[]", """{"v":1}""", """{"v":9,"notes":[]}""")) assertTrue(text, PlanNotes.decode(text).isEmpty())
        learnSong()
        val again = PlanNotes.decode(saved)
        assertEquals(saved, PlanNotes.encode(again))
    }

    /** Names and messages of people are never written down. */
    @Test
    fun peopleAndMessagesAreNeverNoted() {
        val chat = el(1, "Ayşe Yılmaz", Bounds(0, 0, 900, 100), pkg = "com.whatsapp").copy(textKind = tr.yasliasistan.core.screen.TextKind.LIST_CONTENT)
        assertNull(PlanNotes.stepOf(ScreenAction.Tap(ElementRef.of(chat)), chat))
        val box = el(2, "Mesaj", Bounds(0, 100, 900, 200), pkg = "com.whatsapp", editable = true)
        assertNull(PlanNotes.stepOf(ScreenAction.TypeText(ElementRef.of(box), "geliyorum"), box))
        assertNotNull(PlanNotes.stepOf(ScreenAction.OpenApp(InstalledApp("WhatsApp", "com.whatsapp", "M")), null))
    }

    /** Device: Settings search; the box around the results said every row's words and was taken for the row. */
    @Test
    fun theRowIsTakenNotTheBoxAroundTheResults() {
        val set = "com.android.settings"
        val page = tr.yasliasistan.core.action.ActionFixtures.screen(
            el(1, "Sonuçlar (4), Telefon hakkında, Arama ayarları, Telefon", Bounds(0, 260, 1080, 2340), pkg = set),
            el(2, "Uygulama, Telefon hakkında", Bounds(28, 400, 1052, 550), pkg = set),
            el(3, "Telefon hakkında", Bounds(28, 559, 1052, 710), pkg = set),
            pkg = set,
        )
        val step = NoteStep(ActionKind.TAP, set, fromCommand = true)
        assertEquals(3, (NoteTarget(step, "telefon hakkında").plan(page) as tr.yasliasistan.core.action.ScreenAction.Tap).target.id)
    }

    @Test
    fun openingAnAppIsNotTheWholeJob() {
        val open = NoteStep(ActionKind.OPEN_APP, yt, appLabel = "YouTube", activity = "A")
        assertEquals(false, notes.add("müslüm gürses aç", "YouTube açılıyor.", null, listOf(open)))
        assertEquals(null, notes.find("müslüm gürses aç", null))
        assertEquals(true, notes.add("youtube uygulamasını açar mısın", "YouTube açılıyor.", null, listOf(open)))
    }
}
