package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * Sends where the user is to the chat that is open in front: the paper clip, "Konum", "Mevcut konumunu gönder" (or the
 * live one). The user has said yes to it before. In another person's chat nothing is pressed. The names are read by what
 * they say, in Turkish and English, so a renamed button in a new version is still found.
 */
object LocationShare {
    private val attach = Regex("^(ekle|dosya ekle|ek ekle|eklenti|ekler|attach\\w*)$")
    private val place = Regex("^(konum|location)$")
    private val here = Regex("(mevcut|su anki|bulundugun\\w*|gecerli|simdiki) konum\\w*.*gonder|^konum\\w* gonder|send (your|my)? ?current location")
    private val live = Regex("canli konum\\w*.*(paylas|gonder)|share live location")
    private val sendLive = Regex("^(gonder|send|paylas|share)$")
    private val agree = Regex("^(devam|devam et|continue)$")

    /** [person]: the first name in the chat's head must be this one, when the head can be read. */
    fun steps(pkg: String, person: String, wantLive: Boolean): List<TaskStep> {
        fun step(name: String, vararg what: Regex) = TaskStep(
            StepPlanner { s ->
                if (PhotoGuideScreens.isOtherChat(s, person)) ScreenAction.HandOver(HandOverReason.NOT_FOUND)
                else what.firstNotNullOfOrNull { find(s, pkg, it) }?.let { ScreenAction.Tap(ElementRef.of(it)) }
            },
            inPackage = pkg, explore = null, name = name, verify = false, approved = true, told = false, patienceMs = PATIENCE_MS,
        )
        return if (wantLive) listOf(step("Ekle", attach), step("Konum", place), step("Canlı konum", live), step("Gönder", agree, sendLive))
        else listOf(step("Ekle", attach), step("Konum", place), step("Mevcut konumu gönder", here))
    }

    /** The page still shows the button that sends: nothing went out. */
    fun stillAsking(s: ScreenSnapshot, pkg: String): Boolean = find(s, pkg, here) != null

    private fun find(s: ScreenSnapshot, pkg: String, what: Regex): ScreenElement? = s.elements
        .filter { it.packageName == pkg && it.enabled && !it.editable && !it.secret && it.label != null }
        .filter { what.containsMatchIn(TurkishText.normalize(it.label!!.substringBefore('\n')).trim()) }
        .minByOrNull { (if (it.clickable) 0 else 1_000) + it.label!!.length }

    private const val PATIENCE_MS = 6_000L
}
