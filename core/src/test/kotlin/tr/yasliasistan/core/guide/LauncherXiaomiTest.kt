package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.guide.GuideFixtures.el
import tr.yasliasistan.core.guide.GuideFixtures.screen
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.OwnWindowFilter
import tr.yasliasistan.core.screen.RawNode
import tr.yasliasistan.core.screen.RawWindow
import tr.yasliasistan.core.screen.ScreenCompressor
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.WindowKind
import tr.yasliasistan.core.screen.XiaomiHome

/** Xiaomi's home screen, shaped like the Redmi Note 12 Pro (MIUI 14) read on 29.12.2026; made-up app names. */
class LauncherXiaomiTest {
    private val miui = "com.miui.home"

    private fun cell(col: Int, row: Int) = Bounds(33 + col * 254, 164 + row * 305, 287 + col * 254, 463 + row * 305)
    private fun icon(name: String, col: Int, row: Int) = el(name, cell(col, row), pkg = miui)

    private fun dots(count: Int, vararg selected: Int): List<ScreenElement> = (1..count).map { i ->
        el("$i. ekran", Bounds(392 + i * 37, 1995, 429 + i * 37, 2032), role = ElementRole.ICON_BUTTON, pkg = miui).copy(selected = i in selected)
    }

    private fun home(dots: List<ScreenElement>, vararg items: ScreenElement): ScreenSnapshot =
        screen(*items, *dots.toTypedArray(), icon("Telefon", 0, 6), pkg = miui)

    @Test
    fun `the selected dot is the page and dots are not apps`() {
        val v = LauncherView.read(home(dots(6, 4), icon("Galeri", 0, 0)))
        assertEquals(LauncherSurface.HOME, v.surface)
        assertEquals(4 to 6, v.page to v.pageCount)
        assertEquals(setOf("Galeri", "Telefon"), v.icons.map { it.label }.toSet())
    }

    @Test
    fun `between two pages the page is unknown`() {
        assertEquals(0 to 6, LauncherView.read(home(dots(6, 3, 4))).let { it.page to it.pageCount })
        assertEquals(0 to 6, LauncherView.read(home(dots(6))).let { it.page to it.pageCount })
    }

    @Test
    fun `One UI page labels win, a screen dot label changes nothing there`() {
        val pkg = "com.sec.android.app.launcher"
        val oneUi = arrayOf(
            el("Ana ekran Sayfa 2 / 3.", Bounds(41, 0, 1039, 1990), clickable = false, pkg = pkg),
            el("Sayfa 1 / 3. ", Bounds(490, 1862, 540, 1912), pkg = pkg),
            el("Sayfa 2 / 3. ", Bounds(540, 1862, 590, 1912), pkg = pkg).copy(selected = true),
            el("Galeri", cell(0, 0), "icon_container", pkg = pkg),
        )
        val odd = el("5. ekran", cell(1, 0), "icon_container", pkg = pkg).copy(selected = true)
        val v = LauncherView.read(screen(*oneUi, odd, pkg = pkg))
        assertEquals(LauncherSurface.HOME, v.surface)
        assertEquals(2 to 3, v.page to v.pageCount)
        assertTrue(v.icons.any { it.label == "5. ekran" })
    }

    private fun folder(name: String, col: Int, row: Int) = icon(name, col, row).copy(previewsApps = true)
    private fun id(name: String) = "$miui:id/$name"

    private fun openFolder(name: String, vararg apps: ScreenElement) = screen(
        el(null, Bounds(0, 0, 1080, 2176), pkg = miui).copy(viewId = id("folder_cling")),
        el(null, Bounds(32, 579, 1048, 2105), pkg = miui).copy(viewId = id("folder")),
        el(name, Bounds(195, 579, 468, 852), role = ElementRole.TEXT, pkg = miui).copy(viewId = id("title")),
        *apps, pkg = miui,
    )

    @Test
    fun `a folder is known by its previews, on Xiaomi only`() {
        fun tree(pkg: String) = ScreenCompressor().compress(
            listOf(
                RawWindow(
                    1, WindowKind.APPLICATION, packageName = pkg, bounds = Bounds(0, 0, 1080, 2400),
                    root = RawNode(
                        bounds = Bounds(0, 0, 1080, 2400),
                        children = listOf(
                            RawNode(
                                description = "Oyunlar", clickable = true, bounds = cell(0, 0),
                                children = listOf(RawNode(bounds = cell(0, 0), children = listOf(RawNode(viewId = "$pkg:id/preview_icons_container", bounds = cell(0, 0))))),
                            ),
                            RawNode(description = "Galeri", clickable = true, bounds = cell(1, 0)),
                        ),
                    ),
                ),
            ),
            OwnWindowFilter("tr.yasliasistan.app", emptySet(), "Levi"),
        )
        val v = LauncherView.read(tree(miui))
        assertEquals(listOf("Oyunlar"), v.folders.map { it.label })
        assertEquals(listOf("Galeri"), v.icons.map { it.label })
        assertTrue(XiaomiHome.needsDetail(tree(miui)))
        val samsung = tree("com.sec.android.app.launcher")
        assertTrue(LauncherView.read(samsung).folders.isEmpty())
        assertFalse(XiaomiHome.needsDetail(samsung))
    }

    @Test
    fun `the first app of an open folder counts although Xiaomi calls it not clickable`() {
        fun cell(name: String, col: Int, tap: Boolean) = RawNode(
            description = name, clickable = tap, bounds = cell(col, 2),
            children = listOf(RawNode(viewId = id("icon_container"), bounds = cell(col, 2), children = listOf(RawNode(description = name, viewId = id("icon_icon"), bounds = cell(col, 2))))),
        )
        fun icons(pkg: String): List<String?> {
            val full = Bounds(0, 0, 1080, 2176)
            val grid = RawNode(longClickable = true, viewId = id("folder_grid_view"), bounds = full, children = listOf(cell("Satranç", 0, false), cell("Tavla", 1, true)))
            val root = RawNode(bounds = full, children = listOf(RawNode(clickable = true, viewId = id("folder_cling"), bounds = full, children = listOf(grid))))
            val s = ScreenCompressor().compress(listOf(RawWindow(1, WindowKind.APPLICATION, packageName = pkg, bounds = full, root = root)), OwnWindowFilter("tr.yasliasistan.app", emptySet(), "Levi"))
            return LauncherView.read(s).icons.map { it.label }
        }
        assertEquals(listOf("Satranç", "Tavla"), icons(miui))
        assertFalse("Satranç" in icons("com.sec.android.app.launcher"))
    }

    @Test
    fun `a badge is not part of the name`() {
        assertEquals("galeri", LauncherView.appName(icon("Galeri kaynağından 1 okunmamış", 0, 0)))
        assertEquals("Oyunlar", LauncherView.folderName(folder("Oyunlar kaynağından 12 okunmamış", 0, 0)))
    }

    @Test
    fun `an open folder is a folder and not a home page`() {
        val v = LauncherView.read(openFolder("Klasör", icon("Satranç", 0, 2)))
        assertEquals(LauncherSurface.FOLDER, v.surface)
        assertEquals("Klasör", v.folderTitle)
        assertEquals(listOf("Satranç"), v.icons.map { it.label })
    }

    @Test
    fun `the tour opens folders, comes back from a news page and never swipes up`() {
        val tour = LauncherTour()
        var page = 2
        var open: String? = null
        var news = false
        var newsShown = false
        val moves = ArrayList<LauncherTour.Move>()
        do {
            val s = when {
                news -> screen(el("Haber", cell(0, 0), "card", pkg = miui), pkg = miui)
                open != null -> openFolder(open!!, icon(if (open == "Klasör") "Satranç" else "Tavla", 0, 2))
                page == 2 -> home(dots(3, 2), folder("Klasör", 0, 0), folder("Oyunlar", 1, 0), icon("Galeri", 2, 0))
                else -> home(dots(3, page), icon("Uygulama $page", 1, 1))
            }
            val m = tour.next(LauncherView.read(s)).also { moves += it }
            when (m) {
                is LauncherTour.Move.OpenFolder -> open = m.folder.label
                LauncherTour.Move.CloseFolder -> open = null
                is LauncherTour.Move.SwipePage ->
                    if (!m.toRight && page == 2 && !newsShown) { news = true; newsShown = true } else page += if (m.toRight) 1 else -1
                LauncherTour.Move.GoHome -> news = false
                else -> Unit
            }
        } while (m !is LauncherTour.Move.Done && m !is LauncherTour.Move.Abort && moves.size < 100)
        assertEquals(LauncherTour.Move.Done(true), moves.last())
        assertTrue(moves.none { it is LauncherTour.Move.OpenDrawer })
        val map = tour.result(1)
        assertEquals(listOf(null, "Oyunlar"), listOf("Satranç", "Tavla").map { map.lookup(it)!!.folder })
        assertEquals(listOf(1, 2, 3), listOf("Uygulama 1", "Galeri", "Uygulama 3").map { map.lookup(it)?.page })
        assertEquals(null, map.lookup("Oyunlar"))
    }

    @Test
    fun `an app that is nowhere is opened directly, not looked for by swiping up`() {
        val s = AppIconSearch("Yok", doIt = true)
        assertEquals(AppIconSearch.Move.LaunchIntent, s.next(LauncherView.read(home(dots(1, 1), icon("Galeri", 0, 0)))))
    }

    @Test
    fun `the tour goes through all pages and learns every icon`() {
        val tour = LauncherTour()
        var page = 3
        var move: LauncherTour.Move
        var n = 0
        do {
            move = tour.next(LauncherView.read(home(dots(6, page), icon("Uygulama $page", 1, 1))))
            when (move) {
                is LauncherTour.Move.SwipePage -> page += if (move.toRight) 1 else -1
                LauncherTour.Move.GoHome -> page = 3
                else -> Unit // no app list on this phone: the swipe up leaves the same page
            }
        } while (move !is LauncherTour.Move.Done && move !is LauncherTour.Move.Abort && ++n < 100)
        assertEquals(LauncherTour.Move.Done(true), move)
        assertEquals(3, page)
        val map = tour.result(1)
        assertEquals(6, map.homePages)
        assertEquals((1..6).toList(), (1..6).map { map.lookup("Uygulama $it")?.page })
        assertEquals(7, map.entries.size)
    }
}
