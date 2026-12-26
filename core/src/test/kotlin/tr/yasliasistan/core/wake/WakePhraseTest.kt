package tr.yasliasistan.core.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakePhraseTest {

    @Test
    fun nearSpellingsOfTheCallCount() {
        listOf(
            "Hey yardımcı", "hey yardımcı.", "Hey, Yardımcı!", "Ey yardımcı", "hey yardımcım", "Hey yardimci",
            "Hay yardımcı", "heyyardımcı", "hey yardım cı", "hey yardımcı saat kaç", "Hey yardımcıı", "he yardımcı", "hey yardıncı",
            // Heard by the phone instead of "hey yardımcı":
            "...eyardımcı.", "Ne yardımcı?", "Bey yardımcı.", "her yardımcı", "Eee yardımcı.", "herde yardımcı", "Yardımcı.",
        ).forEach { assertTrue(it, WakePhrase.heardIn(it)) }
    }

    @Test
    fun ordinaryTalkDoesNotCount() {
        listOf(
            "", "Yardımcı olur musunuz?", "çok yardımcı oldu", "bir yardımcı lazım", "komşumuz yardımsever", "bana yardımcı ol", "hey nasılsın", "hey yardım et", "hey yardım", "müdür yardımcısı geldi",
            "hep yardım ediyor", "hey yarın gelsene", "hey yavrum", "ev yardımcısı arıyoruz", "hey arkadaş", "he yarın cuma", "yardım lazım mı",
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
        assertEquals("feneri aç", WakePhrase.after("Hey yardımcı, feneri aç"))
        assertEquals("Ozan'ı ara", WakePhrase.after("hey yardımcı hey yardımcı Ozan'ı ara"))
        assertEquals("", WakePhrase.after("Hey yardımcı"))
        assertEquals("", WakePhrase.after("heyyardımcı"))
        assertNull(WakePhrase.after("feneri aç"))
        assertNull(WakePhrase.after("hey yardımcı ol bana"))
        assertNull(WakePhrase.after(""))
    }
}
