package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.text.TurkishText

/** Phone, 29.12.2026: "kendi sesini aç" raised the ringer, "AI asistan sesini fulle" the music. */
class OwnVoiceTest {
    private fun target(said: String, playing: Boolean = false): String {
        val d = SoundIntents.decide(TurkishText.tokens(said), PhoneFacts.Sound(PhoneFacts.Ringer.NORMAL, playing)) as? Decision.Act ?: return "-"
        return when (val a = d.action) {
            is Action.AdjustVolume -> "${a.target}"
            is DailyAction.SetVolumeLevel -> "${a.target} ${a.percent}"
            else -> a.javaClass.simpleName
        }
    }

    @Test
    fun theVoiceOfTheAssistantIsItsOwn() {
        listOf("kendi sesini aç", "asistanın sesini yükselt", "yapay zeka asistan sesini artır", "senin sesin bana biraz kısık geliyor sesini yükselt", "asistanın konuşma sesini aç", "seni duyamıyorum")
            .forEach { assertEquals(it, SoundTarget.ASSISTANT.name, target(it)) }
        assertEquals("ASSISTANT 100", target("ai asistan sesini fulle"))
        assertEquals("ASSISTANT 80", target("asistan sesini yüzde 80 yap", playing = true))
    }

    @Test
    fun theOtherSoundsStayWhatTheyWere() {
        assertEquals("MEDIA", target("liva müziğin sesini aç"))
        assertEquals("RING", target("zil sesini aç"))
        assertEquals("CALL", target("konuşma sesini yükselt"))
    }
}
