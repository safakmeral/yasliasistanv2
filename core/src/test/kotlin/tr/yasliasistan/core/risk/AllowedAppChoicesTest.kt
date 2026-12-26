package tr.yasliasistan.core.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowedAppChoicesTest {
    private val radio = "org.example.radio"

    private fun policy(choices: () -> AllowedAppChoices) = AppPolicy(removedNow = { choices().removed })

    @Test
    fun everyAppIsOnUntilTheUserTurnsItOff() {
        var choices = AllowedAppChoices()
        val policy = policy { choices }
        assertTrue(policy.allows(radio))
        choices = choices.with(radio, on = false)
        assertFalse(choices.isOn(radio))
        assertFalse(policy.allows(radio)) // counts at once
        choices = choices.with(radio, on = true)
        assertTrue(policy.allows(radio))
    }

    @Test
    fun aBankAppCannotBeTurnedOn() {
        val bank = BankBlock.PACKAGES.first()
        assertEquals(AppVerdict.BANK_BLOCKED, policy { AllowedAppChoices().with(bank, on = true) }.verdict(bank))
    }

    @Test
    fun settingsStaysOn() {
        assertTrue(AllowedAppChoices().with(AllowedAppChoices.ALWAYS_ON, on = false).isOn(AllowedAppChoices.ALWAYS_ON))
    }
}
