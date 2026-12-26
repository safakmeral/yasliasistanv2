package tr.yasliasistan.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.decision.rules.LockedPhoneRule

class LockedPhoneRuleTest {
    private var locked = true
    private val torch = Decision.Act(DailyAction.Torch(true), true, "?", "!")
    private val emergency = Decision.Act(DailyAction.Emergency, true, "?", "!")
    private val rule = LockedPhoneRule({ locked }, "KILITLI", Rule { c ->
        when (c.raw) {
            "saat" -> Decision.Say("BES")
            "fener" -> torch
            "imdat" -> emergency
            else -> null
        }
    })

    @Test
    fun onlyEmergencyAndSpokenAnswersPassTheLock() {
        assertEquals(Decision.Say("BES"), rule.apply(Command("saat")))
        assertEquals(emergency, rule.apply(Command("imdat")))
        assertEquals(Decision.Say("KILITLI"), rule.apply(Command("fener")))
        assertEquals(Decision.Say("KILITLI"), rule.apply(Command("whatsapp aç")))
        locked = false
        assertNull(rule.apply(Command("whatsapp aç")))
    }
}
