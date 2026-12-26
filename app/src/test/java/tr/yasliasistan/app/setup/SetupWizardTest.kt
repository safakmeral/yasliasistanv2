package tr.yasliasistan.app.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupWizardTest {

    @Test
    fun everyPageComesOnceInOrder() {
        assertEquals(WizardPage.entries.size, SetupWizard.total)
        assertTrue(WizardPage.HOME_SCAN > WizardPage.ACCESSIBILITY) // the scan needs the service
        val seen = generateSequence(WizardPage.WELCOME, SetupWizard::next).toList()
        assertEquals(WizardPage.entries, seen)
        assertEquals((1..SetupWizard.total).toList(), seen.map(SetupWizard::number))
        assertNull(SetupWizard.next(WizardPage.TRY))
    }

    @Test
    fun backUndoesNextAndStopsAtTheFirstPage() {
        WizardPage.entries.forEach { page -> SetupWizard.next(page)?.let { assertEquals(page, SetupWizard.back(it)) } }
        assertNull(SetupWizard.back(WizardPage.WELCOME))
    }

    @Test
    fun anUnknownStoredPageStartsOver() {
        assertEquals(WizardPage.WELCOME, SetupWizard.fromName(null))
        assertEquals(WizardPage.WELCOME, SetupWizard.fromName("ESKI_SAYFA"))
        assertEquals(WizardPage.VOICE, SetupWizard.fromName("VOICE"))
    }

    @Test
    fun missingPartsAreListedAccessibilityFirst() {
        assertTrue(MissingPart.of(serviceConnected = true, micGranted = true).isEmpty())
        assertEquals(listOf(MissingPart.ACCESSIBILITY, MissingPart.MICROPHONE), MissingPart.of(serviceConnected = false, micGranted = false))
        assertEquals(listOf(MissingPart.MICROPHONE), MissingPart.of(serviceConnected = true, micGranted = false))
    }

    @Test
    fun batteryStepsFollowTheMaker() {
        assertEquals(BatteryMenu.SAMSUNG, BatteryMenu.of("samsung"))
        assertEquals(BatteryMenu.XIAOMI, BatteryMenu.of("Redmi"))
        assertEquals(BatteryMenu.OPPO, BatteryMenu.of("OnePlus"))
        assertEquals(BatteryMenu.OTHER, BatteryMenu.of("Google"))
    }
}
