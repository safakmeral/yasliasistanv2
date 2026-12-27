package tr.yasliasistan.core.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** User's decision of 26.12.2026: no question for each touch in YouTube or the clock; people, money and deleting stay guarded. */
class OpenAppsTest {
    private val risk = RiskClassifier()
    private val tube = "com.google.android.youtube"
    private val clock = "com.sec.android.app.clockpackage"

    private fun touch(label: String?, pkg: String, screen: List<String> = emptyList()) =
        risk.classify(RiskInput(StepKind.TOUCH, targetLabel = label, targetUnknown = label == null, packageName = pkg, screenTexts = screen)).level

    @Test
    fun everydayTouchesAreNotAskedAbout() {
        for (l in listOf("Alarm ekle", "Ekle", "Kaydet", "20:00", null)) assertEquals("$l", Risk.LOW, touch(l, clock))
        for (l in listOf("Müslüm Gürses, 3,1 Mn abone", "Müslüm Gürses • 1,2 B abone • 300 video", "Oynatma listesine kaydet", "İndir", "Ara", null)) assertEquals("$l", Risk.LOW, touch(l, tube))
        assertEquals(Risk.LOW, risk.classify(RiskInput(StepKind.TYPE, targetLabel = "Saat", packageName = clock)).level)
    }

    @Test
    fun whatReachesOthersOrCostsMoneyIsStillAskedEverywhere() {
        for (l in listOf("Gönder", "Paylaş", "Yayınla", "Yanıtla", "Katıl")) assertTrue(l, touch(l, tube) >= Risk.MEDIUM)
        for (l in listOf("Abone ol", "Satın al", "Sil", "Ödeme yap", "Premium satın al, 3 ay")) assertEquals(l, Risk.HIGH, touch(l, tube))
        assertEquals(Risk.HIGH, touch("Sil", clock))
        assertEquals(Risk.HIGH, touch("Devam", tube, listOf("Kart numarası", "Son kullanma tarihi")))
    }

    @Test
    fun appsWithPeopleOrPrivateThingsAreNeverOnTheList() {
        for (p in listOf("com.whatsapp", "com.samsung.android.dialer", "com.google.android.gm", "com.google.android.apps.photos", "com.sec.android.gallery3d", "com.google.android.apps.maps",
            "com.samsung.android.app.notes", "com.sec.android.app.myfiles", "com.android.settings", "com.android.chrome", null)) assertFalse("$p", OpenApps.contains(p) || OpenApps.isPublic(p))
        // The store's texts are public, but its buttons may cost money: nothing is relaxed there.
        assertTrue(OpenApps.isPublic("com.android.vending"))
        assertFalse(OpenApps.contains("com.android.vending"))
        for (l in listOf("Ekle", "Kaydet", null)) assertTrue("$l", touch(l, "com.whatsapp") >= Risk.MEDIUM)
        // Alarm names are the user's own words ("ilacımı"): no question there, but they are not sent openly.
        assertFalse(OpenApps.isPublic(clock))
    }
}
