package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/** The places are those of YouTube on the A15 (2026-12-27); names and hints are changed on purpose. */
class CommentStepsTest {
    private val yt = "com.google.android.youtube"
    private fun e(id: Int, label: String?, l: Int, t: Int, r: Int, b: Int, tap: Boolean = true, role: ElementRole = ElementRole.BUTTON, edit: Boolean = false, on: Boolean = true) =
        el(id, label, Bounds(l, t, r, b), role = role, pkg = yt, clickable = tap, editable = edit, enabled = on)

    private fun page(vararg e: ScreenElement, pkg: String = yt) = screen(*e, pkg = pkg)

    private val video = page(
        e(1, "Yorumlama sanatı üzerine uzun bir söyleşi ve daha birçok konu", 0, 688, 1080, 884),
        e(2, "Diğer 19 kişiyle birlikte bu videoyu beğen", 505, 884, 620, 1019),
        e(3, "Yorumlar, 2,4 Mn", 34, 1042, 1046, 1272),
        e(4, "Başka bir video - 1 saat", 0, 1318, 1080, 2143),
    )

    private fun panel(hint: String?, vararg more: ScreenElement) = page(
        e(7, "Yorumlar", 0, 722, 945, 857, tap = false, role = ElementRole.OTHER),
        e(8, "Yorumlar hakkında", 810, 722, 945, 857),
        e(14, null, 0, 996, 1080, 2059, tap = false, role = ElementRole.LIST),
        e(37, "Toplam 804 yanıtı görüntüle", 0, 1981, 1080, 2059),
        e(38, hint, 34, 2079, 1046, 2180), *more,
    )

    private fun input(text: String, right: Int, vararg more: ScreenElement) = page(
        e(5, text, 173, 1199, right, 1300, role = ElementRole.TEXT_FIELD, edit = true),
        e(6, "Zaman damgası ekle", right + 34, 1198, right + 136, 1300),
        e(7, "GIF ekle", right + 153, 1198, right + 255, 1300),
        e(8, "❤", 0, 1320, 154, 1455), *more,
    )

    private fun TaskStep.on(s: ScreenSnapshot) = planner.plan(s)
    private fun ScreenAction?.tapped() = (this as? ScreenAction.Tap)?.target?.id

    @Test
    fun `the comments and their box are found whatever the hint says`() {
        for (hint in listOf("Size neyi düşündürdü?", "💭 Düşüncelerinizi paylaşın…", "Yorum ekleyin...", null)) {
            val (comments, box, field) = CommentSteps("Çok güzel").open()
            assertEquals(3, comments.on(video).tapped())
            assertNull(box.on(video))
            assertEquals(38, box.on(panel(hint)).tapped())
            assertNull(field.on(panel(hint)))
            assertTrue(field.on(input("Size neyi düşündürdü?", 771)) is ScreenAction.Wait)
        }
    }

    @Test
    fun `no opener is taken for another button`() {
        val c = CommentSteps("Çok güzel").open().first()
        assertNull(c.on(page(e(1, "Yorumlar hakkında", 0, 0, 100, 100), e(2, "Bu yorumu beğen", 0, 200, 100, 300), e(3, "Haber yorumu dinlemek isteyen herkes için uzun bir program", 0, 400, 1080, 600))))
        assertEquals(4, c.on(page(e(4, "1.204 yorumu görüntüle", 900, 1200, 1000, 1300))).tapped())
    }

    @Test
    fun `a heading may carry the number of comments`() {
        for (heading in listOf("Yorumlar. 10", "Yorumlar 2,4 Mn", "Comments 1.2K")) {
            val s = page(e(5, heading, 0, 425, 945, 560, tap = false), e(7, null, 0, 564, 1080, 2059, tap = false, role = ElementRole.LIST), e(48, "✏️ Tarzı tarif edin", 34, 2079, 1046, 2180))
            assertEquals(48, CommentSteps("Çok güzel").open()[1].on(s).tapped())
        }
    }

    @Test
    fun `on a page of many videos nothing is opened`() {
        val front = page(e(19, "Yorumlar", 724, 1150, 837, 1263), e(23, "0 dakika 49 saniye", 0, 904, 1080, 1005).copy(viewId = "com.google.android.youtube:id/inline_playback_time_bar"))
        val two = page(e(1, "Yorumlar", 724, 550, 837, 663), e(2, "Yorumlar", 724, 1150, 837, 1263))
        for (s in listOf(front, two)) CommentSteps("Çok güzel").let { c ->
            assertEquals(ScreenAction.HandOver(HandOverReason.UNSURE), c.open().first().on(s))
            assertTrue(c.unclear)
        }
    }

    private fun typed(c: CommentSteps, vararg button: ScreenElement): ScreenAction? {
        c.open().first().on(video)
        val (type, press) = c.write()
        assertEquals("Çok güzel", (type.on(input("Size neyi düşündürdü?", 771)) as ScreenAction.TypeText).text)
        return press.on(input("Çok güzel", 636, *button))
    }

    @Test
    fun `the button that came with the text is pressed`() {
        assertEquals(9, typed(CommentSteps("Çok güzel"), e(9, "Yorum gönder", 945, 1202, 1046, 1303)).tapped())
        assertEquals(9, typed(CommentSteps("Çok güzel"), e(9, "Uç bakalım", 945, 1202, 1046, 1303)).tapped())
        assertEquals(9, typed(CommentSteps("Çok güzel"), e(9, null, 945, 1202, 1046, 1303)).tapped())
    }

    @Test
    fun `without a sure button nothing is pressed and the text stays`() {
        val none = CommentSteps("Çok güzel")
        assertNull(typed(none))
        assertTrue(none.written)
        assertNull(typed(CommentSteps("Çok güzel"), e(9, null, 900, 1202, 960, 1303), e(10, "Mikrofon", 970, 1202, 1046, 1303)))
        assertNull(typed(CommentSteps("Çok güzel"), e(9, "Yorum gönder", 945, 1202, 1046, 1303, on = false)))
    }

    @Test
    fun `another text in the field is never sent`() {
        val c = CommentSteps("Çok güzel")
        c.open().first().on(video)
        val send = e(9, "Yorum gönder", 945, 1202, 1046, 1303)
        assertNull(c.write()[1].on(input("Çok güzel değil", 636, send)))
        assertNull(c.write()[1].on(input("Çok", 636, send)))
    }

    @Test
    fun `it is sent once and done when the text has left the field`() {
        val c = CommentSteps("Çok güzel")
        c.open().first().on(video)
        val steps = c.write()
        assertEquals(4, steps.size)
        assertNull(steps.last().on(input("Çok güzel", 636, e(9, "Yorum gönder", 945, 1202, 1046, 1303))))
        assertTrue(steps.last().on(panel("Yorum ekleyin...")) is ScreenAction.Wait)
    }

    @Test
    fun `closed comments, another app and chats are left alone`() {
        val c = CommentSteps("Çok güzel")
        assertEquals(ScreenAction.HandOver(HandOverReason.NOT_FOUND), c.open().first().on(page(e(1, "Yorumlar kapalı. Daha fazla bilgi", 0, 900, 1080, 1000, tap = false))))
        assertTrue(c.closed)
        assertTrue(c.open().first().on(page(pkg = "com.sec.android.app.launcher")) is ScreenAction.HandOver)
        assertTrue(CommentSteps("Çok güzel").open().first().on(page(pkg = "com.whatsapp")) is ScreenAction.HandOver)
        assertTrue(CommentSteps("Çok güzel").open().first().on(page(pkg = "com.sec.android.app.launcher")) is ScreenAction.HandOver)
    }

    @Test
    fun `a search box is not the comment box`() {
        val s = page(el(1, "YouTube'da arayın", Bounds(100, 80, 900, 180), role = ElementRole.TEXT_FIELD, pkg = yt, editable = true).copy(labelSource = tr.yasliasistan.core.screen.LabelSource.HINT))
        assertNull(CommentSteps("Çok güzel").also { it.open().first().on(s) }.field(s))
    }
}
