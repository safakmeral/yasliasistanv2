package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.guide.TimeField.Part
import tr.yasliasistan.core.screen.Bounds

/** "Akşam 5": the hour and the minute are really set before "Kaydet" is shown. */
class TimeFieldTest {
    private fun samsung(hour: String, minute: String) = screen(
        el(1, "$hour, Saat", Bounds(200, 600, 440, 800), editable = true),
        el(2, "$minute, Dakika", Bounds(640, 600, 880, 800), editable = true),
        el(3, "Kaydet", Bounds(540, 2100, 1080, 2200)),
    )

    @Test
    fun wheelsOfA24HourPhone() {
        val hour = TimeField(Part.HOUR, 17, 0)
        val minute = TimeField(Part.MINUTE, 17, 0)
        assertFalse(hour.reached(samsung("06", "00")))
        assertEquals(1, hour.find(samsung("06", "00"))!!.id)
        assertTrue("17" in hour.sentence(samsung("06", "00")))
        assertTrue(hour.reached(samsung("17", "00")))
        assertFalse(minute.reached(samsung("17", "30")))
        assertTrue(minute.reached(samsung("17", "00")))
        assertNull(TimeField(Part.HALF, 17, 0).find(samsung("06", "00")))
    }

    @Test
    fun a12HourPhoneCountsToTwelve() {
        fun page(half: String, hour: String) = screen(
            el(1, half, Bounds(40, 600, 180, 800), editable = true),
            el(2, "$hour, Saat", Bounds(200, 600, 440, 800), editable = true),
            el(3, "00, Dakika", Bounds(640, 600, 880, 800), editable = true),
        )
        assertFalse(TimeField(Part.HALF, 17, 0).reached(page("ÖÖ", "5")))
        assertTrue(TimeField(Part.HALF, 17, 0).reached(page("ÖS", "5")))
        assertTrue(TimeField(Part.HOUR, 17, 0).reached(page("ÖS", "5")))
        assertTrue(TimeField(Part.HOUR, 0, 0).reached(page("ÖÖ", "12")))
    }
}
