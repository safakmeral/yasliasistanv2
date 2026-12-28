package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ActionKind
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.WireAction
import tr.yasliasistan.core.cloud.CloudFixtures
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ScreenSnapshot

class NamedTapTest {
    private val settings = "com.android.settings"
    private fun page(pkg: String, vararg names: String) = screen(*names.mapIndexed { i, n -> el(i + 1, n, Bounds(0, i * 100, 1000, i * 100 + 90), pkg = pkg) }.toTypedArray(), pkg = pkg)
    private fun touched(name: String, page: ScreenSnapshot) = (NamedTap(name).plan(page) as? ScreenAction.Tap)?.target?.label

    @Test
    fun theNameIsFoundOnTheLivePage() {
        val list = page(settings, "Pil ve cihaz bakımı", "Ekran", "Ekran koruyucu")
        assertEquals("Pil ve cihaz bakımı", touched("Pil", list))
        assertEquals("Ekran", touched("ekran", list))
        assertNull(touched("Depolama", list))
        assertEquals("Yazı tipi ve boyutu", touched("Yazı tipi boyutu ve stili", page(settings, "Ekran modu", "Yazı tipi ve boyutu", "Edge panelleri")))
        assertNull("never among people", touched("Ayşe", page("com.whatsapp", "Ayşe")))
        assertFalse(NamedTap.allows("Gönder") || NamedTap.allows("Sesli ara") || NamedTap.allows("Tüm verileri sil"))
    }

    @Test
    fun aPlanMayGoOnByNamesButNotByNumbersOfAPageNobodySaw() {
        fun s(kind: ActionKind, element: Int? = null, text: String? = null, app: String? = null) = WireStep(WireAction(kind.wireName, element, text = text, app = app), "")
        val app = CloudFixtures.apps.first()
        fun decode(vararg steps: WireStep) = (ReplyDecoder(MaskingSession(CloudFixtures.contacts), ScreenSnapshot.EMPTY, null, CloudFixtures.apps)
            .decode(ModelReply.Plan("Bakıyorum.", true, steps.toList(), false)) as DecodedReply.Plan).task.steps
        val open = s(ActionKind.OPEN_APP, app = app.packageName)
        val way = decode(open, s(ActionKind.TAP, text = "Pil"), s(ActionKind.TAP, text = "Pil kullanımı"), s(ActionKind.DONE))
        assertEquals(listOf(null, "Pil", "Pil kullanımı"), way.map { it.named })
        assertEquals(1, decode(open, s(ActionKind.TAP, element = 4), s(ActionKind.TAP, text = "Pil")).size)
        assertEquals(1, decode(open, s(ActionKind.TAP, text = "Tümünü sil")).size)
        assertTrue(decode(open, s(ActionKind.DONE)).size == 1)
        assertEquals(listOf(null, "Pil"), decode(open, s(ActionKind.SCROLL), s(ActionKind.TAP, text = "Pil")).map { it.named })
    }
}
