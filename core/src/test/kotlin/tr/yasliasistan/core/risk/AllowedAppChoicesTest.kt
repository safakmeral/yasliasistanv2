package tr.yasliasistan.core.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowedAppChoicesTest {
    private val radio = "org.example.radio"
    private val clock = "com.sec.android.app.clockpackage"

    @Test
    fun startsWithTheDefaultListAndRemembersChanges() {
        val none = AllowedAppChoices()
        assertEquals(AppPolicy.DEFAULT_ALLOWED, none.allowed())
        val changed = none.with(radio, on = true).with(clock, on = false)
        assertTrue(radio in changed.allowed())
        assertFalse(clock in changed.allowed())
        val back = changed.with(radio, on = false).with(clock, on = true)
        assertFalse(radio in back.allowed())
        assertTrue(clock in back.allowed())
    }

    @Test
    fun aBankAppCannotBeTurnedOn() {
        val bank = BankBlock.PACKAGES.first()
        assertFalse(bank in AllowedAppChoices().with(bank, on = true).allowed())
        // Even a stored list that names a bank does not open it.
        val policy = AppPolicy { AllowedAppChoices(added = setOf(bank)).allowed() }
        assertEquals(AppVerdict.BANK_BLOCKED, policy.verdict(bank))
    }

    @Test
    fun settingsStaysOn() {
        assertTrue(AllowedAppChoices.ALWAYS_ON in AllowedAppChoices().with(AllowedAppChoices.ALWAYS_ON, on = false).allowed())
    }

    @Test
    fun aChangeCountsAtOnce() {
        var choices = AllowedAppChoices()
        val policy = AppPolicy { choices.allowed() }
        assertFalse(policy.allows(radio))
        choices = choices.with(radio, on = true)
        assertTrue(policy.allows(radio))
    }
}
