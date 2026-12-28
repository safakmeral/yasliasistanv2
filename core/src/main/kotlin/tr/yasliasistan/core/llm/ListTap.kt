package tr.yasliasistan.core.llm

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/**
 * "İlk haberi aç": the model sometimes names the list instead of its first entry. A list itself has no name and nothing
 * happens when it is touched, so its first named entry is meant; the user is not asked about "the marked place".
 */
internal object ListTap {
    fun into(tap: ScreenAction.Tap, screen: ScreenSnapshot): ScreenAction.Tap {
        val list = screen.element(tap.target.id)?.takeIf { it.windowId == tap.target.windowId && it.role == ElementRole.LIST && it.label.isNullOrBlank() && !it.clickable } ?: return tap
        val inside = screen.elements.filter { it.clickable && it.enabled && !it.editable && !it.secret && it.role != ElementRole.SWITCH && it.windowId == list.windowId && within(it, list) && !it.label.isNullOrBlank() }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
        // An entry has a sentence; "Close", "All" and the like are the list's own small buttons.
        val entry = inside.firstOrNull { it.label!!.length >= ENTRY } ?: inside.firstOrNull() ?: return tap
        return tap.copy(target = ElementRef.of(entry))
    }

    private fun within(e: ScreenElement, list: ScreenElement) = e.id != list.id && e.bounds.left >= list.bounds.left && e.bounds.right <= list.bounds.right && e.bounds.top >= list.bounds.top && e.bounds.top + e.bounds.height <= list.bounds.top + list.bounds.height

    private const val ENTRY = 15
}
