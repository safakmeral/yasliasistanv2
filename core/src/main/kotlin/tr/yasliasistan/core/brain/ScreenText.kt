package tr.yasliasistan.core.brain

import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.LabelSource
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/** The screen as a person would read it out: one numbered line for each thing that can be read or touched. */
object ScreenText {
    fun of(screen: ScreenSnapshot, numbers: PrivateNumbers): String =
        screen.sealed?.let { "ÜSTTE KİLİTLİ PENCERE: \"${numbers.hide(it)}\" (Android içini göstermiyor, düğmesine yalnız kullanıcı basabilir)\n" }.orEmpty() + lines(screen, numbers)

    private fun lines(screen: ScreenSnapshot, numbers: PrivateNumbers) = screen.elements
        .filter { it.actionable || !it.label.isNullOrBlank() }
        .joinToString("\n") { "${it.id} ${line(it, numbers)}" }

    fun line(e: ScreenElement, numbers: PrivateNumbers): String {
        val label = e.label?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val shown = if (e.secret) "" else numbers.hide(label)
        val more = buildList {
            if (e.secret) add("gizli: buraya yalnız kullanıcı yazar")
            if (e.editable && !e.secret && (label.isEmpty() || e.labelSource == LabelSource.HINT)) add("boş")
            if (e.checkable) add(if (e.checked) "açık" else "kapalı")
            if (e.selected) add("seçili")
            if (!e.enabled) add("etkin değil")
            if (e.unlabeledIcon) add("adsız simge" + place(e))
            if (e.scrollable) add(if (e.moreBelow) "altında devamı var" else "kaydırılır")
        }
        return kind(e) + (if (shown.isEmpty()) "" else " \"$shown\"") + if (more.isEmpty()) "" else more.joinToString(", ", " (", ")")
    }

    /** The developer's name of a button without a label often tells what it is ("btn_close"). */
    private fun place(e: ScreenElement) = e.viewId?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()

    private fun kind(e: ScreenElement) = when {
        e.editable || e.role == ElementRole.TEXT_FIELD || e.role == ElementRole.PASSWORD_FIELD -> "kutu"
        e.role == ElementRole.BUTTON || e.role == ElementRole.ICON_BUTTON -> "düğme"
        e.role == ElementRole.SWITCH || e.role == ElementRole.CHECKBOX -> "anahtar"
        e.role == ElementRole.RADIO -> "seçenek"
        e.role == ElementRole.SLIDER -> "çubuk"
        e.role == ElementRole.TAB -> "sekme"
        e.role == ElementRole.LIST && e.scrollable -> "liste"
        e.role == ElementRole.IMAGE -> "resim"
        e.clickable -> "satır"
        else -> "yazı"
    }
}
