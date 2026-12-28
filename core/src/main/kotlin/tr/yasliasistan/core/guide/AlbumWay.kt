package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.decision.PhotoAlbum
import tr.yasliasistan.core.screen.ScreenSnapshot

/** From the gallery's first page to one of its folders. Names are tried in their order: "Menü" before "Albümler" for the bin. */
class AlbumWay(private val album: PhotoAlbum) {
    /** The page the folders are on; nothing is touched when the folder shows already or that page is open. */
    val page = StepPlanner { s -> if (named(s, album.names) != null) ScreenAction.Wait(1) else named(s, album.way) }

    val folder = StepPlanner { s -> named(s, album.names) }

    private fun named(s: ScreenSnapshot, names: List<String>): ScreenAction? {
        for (name in names) {
            val tap = LabelTap(listOf(name))
            tap.plan(s)?.let { return it }
            // The open tab cannot be touched again.
            if (names === album.way && s.elements.any { !it.clickable && it.inListItem && tap.matches(it) }) return ScreenAction.Wait(1)
        }
        return null
    }
}
