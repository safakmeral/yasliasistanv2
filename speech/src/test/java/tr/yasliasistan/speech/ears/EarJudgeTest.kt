package tr.yasliasistan.speech.ears

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.speech.ears.Ear.Said
import tr.yasliasistan.speech.ears.Ear.Silent
import tr.yasliasistan.speech.ears.Ear.Waiting

class EarJudgeTest {
    private fun pick(phone: String?, small: Ear, large: Ear, final: Boolean = true) = EarJudge.pick(phone, final, listOf("sesi kız"), small, large)

    @Test
    fun theTwoOnThePhoneAgreeSoNobodyWaits() {
        val p = pick("wifiyi kapat", Said("Wi-Fi'yi kapat."), Waiting)!!
        assertEquals("Wi-Fi'yi kapat.", p.text)
        assertFalse(p.unsure)
    }

    @Test
    fun theyDifferSoTheLargeOneDecides() {
        assertNull(pick("eleciğimi hatırlat", Said("ilacımı hatırlattı"), Waiting))
        val p = pick("eleciğimi hatırlat", Said("ilacımı hatırlattı"), Said("İlacımı hatırlat."))!!
        assertEquals("İlacımı hatırlat.", p.text)
        assertEquals(listOf("ilacımı hatırlattı", "eleciğimi hatırlat", "sesi kız"), p.others)
        assertFalse(p.unsure)
    }

    @Test
    fun withoutTheInternetThePhoneGoesOnAlone() {
        val p = pick("zil sesini aç", Said("Zih sesini aç."), Silent)!!
        assertEquals("zil sesini aç", p.text)
        assertEquals(listOf("Zih sesini aç.", "sesi kız"), p.others)
        assertEquals("sesi kıs", pick("sesi kıs", Silent, Silent)!!.text)
    }

    @Test
    fun aCertainSentenceNeedNotWaitForTheSlowestEar() {
        assertTrue("two heard the same", EarJudge.settled("Saat kaç?", knows = false, phone = null, large = "Saat kaç?"))
        assertTrue("the phone's own is behind", EarJudge.settled("Feneri aç.", knows = true, phone = "feneri", large = null))
        assertTrue(EarJudge.settled("Feneri aç.", knows = true, phone = null, large = null))
        assertTrue(EarJudge.settled("Liva saat kaç?", knows = true, phone = "riva saat kaç", large = null))
        assertTrue(EarJudge.settled("Liva saat kaç?", knows = true, phone = "liva", large = null))
        assertFalse("nobody else, and it is no known command", EarJudge.settled("Feneri aç.", knows = false, phone = null, large = null))
        assertFalse("another says something else", EarJudge.settled("Feneri aç.", knows = true, phone = "pencereyi", large = null))
        assertFalse(EarJudge.settled("Feneri aç.", knows = true, phone = null, large = "Pencereyi aç."))
        assertFalse("more words will come", EarJudge.settled("Helenim'e", knows = true, phone = "helenim'e", large = "Helenim'e"))
    }

    @Test
    fun wordsOnlyOneHeardAreAskedBack() {
        assertTrue(pick(null, Said("feneri aç"), Silent)!!.unsure)
        assertTrue(pick(null, Silent, Said("feneri aç"))!!.unsure)
        assertNull(pick(null, Waiting, Said("feneri aç")))
        assertFalse(pick(null, Said("feneri aç"), Said("Feneri aç."))!!.unsure)
        assertTrue(pick("feneri", Silent, Silent, final = false)!!.unsure)
    }

    @Test
    fun digitsAndWordsAreTheSame() {
        assertTrue(EarJudge.same("saat 15.30'da ilacımı hatırlat", "Saat on beş otuzda ilacımı hatırlat."))
        assertTrue(EarJudge.same("120 lira", "Yüz yirmi lira"))
        assertFalse(EarJudge.same("7'de alarm kur", "yirmi yedide alarm kur"))
    }

    @Test
    fun nobodyHeardAnything() = assertNull(pick(null, Silent, Silent)!!.text)
}
