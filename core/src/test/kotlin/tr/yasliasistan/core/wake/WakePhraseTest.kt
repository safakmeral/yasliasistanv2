package tr.yasliasistan.core.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakePhraseTest {

    @Test
    fun theNameAloneOrAtTheStartIsACall() {
        listOf(
            "Liva", "liva.", "Liva!", "LİVA", "Hey Liva", "liva liva", "Liva, feneri aç", "liva saat kaç", "e Liva", "Bak Liva",
            // Written so by the small model, and nothing else was said:
            "Riva.", "Leva", "Niva!",
        ).forEach { assertTrue(it, WakePhrase.heardIn(it)) }
    }

    @Test
    fun ordinaryTalkAndTheOldCallDoNotCount() {
        listOf(
            "", "Hey", "hey", "Hey yardımcı", "yardımcı", "bizim Liva geldi", "Liva'yı ara", "Liva'ya söyle", "livayı", "Riva'ya gidelim", "riva deresi", "lira", "yüz lira", "hava", "ayva",
            "Elif", "Leyla", "zeytin olivya", "hey nasılsın", "ne var", "Ali var mı", "bir liva daha",
        ).forEach { assertFalse(it, WakePhrase.heardIn(it)) }
    }

    private val good = WakeConditions(
        enabled = true, micGranted = true, modelReady = true, screenOn = true, batteryPercent = 60,
        charging = false, inCall = false, assistantBusy = false,
    )

    @Test
    fun everyConditionCanKeepTheMicrophoneClosed() {
        assertTrue(good.mayListen)
        listOf(
            good.copy(enabled = false), good.copy(micGranted = false), good.copy(modelReady = false), good.copy(screenOn = false),
            good.copy(batteryPercent = 19), good.copy(inCall = true), good.copy(assistantBusy = true),
        ).forEach { assertFalse(it.toString(), it.mayListen) }
        assertTrue(good.copy(batteryPercent = 5, charging = true).mayListen)
        assertTrue(good.copy(batteryPercent = 20).mayListen)
    }

    @Test
    fun whatFollowsTheCallIsKept() {
        assertEquals("feneri aç", WakePhrase.after("Liva, feneri aç"))
        assertEquals("Ozan'ı ara", WakePhrase.after("Liva hey liva Ozan'ı ara"))
        assertEquals("", WakePhrase.after("Liva"))
        assertNull(WakePhrase.after("feneri aç"))
        assertNull(WakePhrase.after("Liva'yı ara")) // somebody called Liva
        assertNull(WakePhrase.after("hey yardımcı feneri aç"))
        assertNull(WakePhrase.after("hey")) // 27.12.2026: this crashed the listener on the phone
        assertNull(WakePhrase.after(""))
    }

    @Test
    fun itsOwnNameBeforeACommandIsDroppedButWakesNothing() {
        assertEquals("beş dakika say", WakePhrase.after("Levi beş dakika say"))
        assertEquals("feneri aç", WakePhrase.after("Liva, Levi feneri aç"))
        assertEquals(null, WakePhrase.after("Levi'yi ara"))
        assertEquals(false, WakePhrase.heardIn("Levi feneri aç"))
    }
}
