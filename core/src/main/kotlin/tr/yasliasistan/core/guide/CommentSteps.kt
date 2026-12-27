package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.masking.PersonalApps
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.SearchField
import tr.yasliasistan.core.text.TurkishText

/**
 * Writes one approved comment under what is open in the app in front (YouTube, or another app built alike).
 *
 * Nothing is tied to one phone's words: the box is the wide strip at the bottom of the comments panel whatever its
 * hint says ("Size neyi düşündürdü?", "Düşüncelerinizi paylaşın…"), and the send button is the one next to the field
 * that was not there before the text was typed. It is pressed once, and only while the field holds exactly the
 * approved text; a second press could post it twice.
 */
class CommentSteps(private val text: String) {
    /** The app the job began in; it never goes on in another one. */
    @Volatile
    var app: String? = null
        private set

    /** The page says that nobody can comment here. */
    @Volatile
    var closed = false
        private set

    /** A page of many videos is open: which one is meant is not clear, and a comment under the wrong one is public. */
    @Volatile
    var unclear = false
        private set

    /** The text is in the field. */
    @Volatile
    var written = false
        private set

    @Volatile
    private var before: Set<Key> = emptySet()

    /** To the open text field: the comments, then their box. */
    fun open(): List<TaskStep> = listOf(
        TaskStep(on { s -> if (field(s) != null || box(s) != null) LOOK else if (isFeed(s)) { unclear = true; ScreenAction.HandOver(HandOverReason.UNSURE) } else opener(s)?.let(::tap) }, name = "Yorumlar", explore = ScrollDirection.DOWN, verify = false, approved = true, told = false, patienceMs = 3_000),
        TaskStep(on { s -> if (field(s) != null) LOOK else box(s)?.let(::tap) }, name = "yorum kutusu", explore = null, verify = false, approved = true, told = false, patienceMs = 4_000),
        TaskStep(on { s -> field(s)?.let { LOOK } }, name = "yorum kutusu", explore = null, told = false, patienceMs = 4_000),
    )

    /** Types the text and presses send; with [dry] the button is only looked for ([onButton]) and never pressed. */
    fun write(dry: Boolean = false, onButton: (ScreenElement) -> Unit = {}): List<TaskStep> {
        val type = TaskStep(
            on { s -> field(s)?.let { f -> before = keys(s); ScreenAction.TypeText(ElementRef.of(f), text) } },
            name = "yorum kutusu", explore = null, verify = false, approved = true, told = false, patienceMs = 3_000,
        )
        val press = TaskStep(
            on { s -> ready(s)?.let { b -> onButton(b); if (dry) LOOK else tap(b) } },
            name = "gönder düğmesi", explore = null, verify = false, approved = true, told = false, patienceMs = 3_000,
        )
        if (dry) return listOf(type, press)
        // A slow connection: the text leaves the field when the comment is taken.
        val sent = TaskStep(on { s -> if (holding(s) == null) LOOK else null }, name = "gönder düğmesi", explore = null, told = false, patienceMs = 6_000)
        return listOf(type, press, TaskStep(StepPlanner.fixed(ScreenAction.Wait(SETTLE_MS)), explore = null), sent)
    }

    private fun on(find: (ScreenSnapshot) -> ScreenAction?) = StepPlanner { s ->
        val front = s.frontPackage()
        if (app == null) app = front
        when {
            front == null || front != app || PersonalApps.holdsPeople(front) || "launcher" in front -> ScreenAction.HandOver(HandOverReason.NOT_FOUND)
            isClosed(s) -> { closed = true; ScreenAction.HandOver(HandOverReason.NOT_FOUND) }
            else -> find(s)
        }
    }

    private fun tap(e: ScreenElement) = ScreenAction.Tap(ElementRef.of(e))

    private fun mine(s: ScreenSnapshot) = s.elements.filter { it.packageName == app && !it.secret }

    // --- The way to the field --------------------------------------------------------------------

    private fun isClosed(s: ScreenSnapshot) = mine(s).any { e ->
        !e.inListItem && TurkishText.normalize(e.label.orEmpty()).let { it.length <= 80 && CLOSED.containsMatchIn(it) }
    }

    /** YouTube's front page plays its videos inside the list; elsewhere more than one "Yorumlar" on the page says it. */
    private fun isFeed(s: ScreenSnapshot): Boolean =
        mine(s).any { SendButtonLocator.viewEntry(it) in FEED_IDS } || openers(s).size > 1

    private fun openers(s: ScreenSnapshot) = mine(s).filter { it.clickable && it.enabled && !it.editable && isOpener(it.label) }

    /** "Yorumlar, 2,4 Mn", "1.204 yorumu görüntüle", "Yorum yap". */
    internal fun opener(s: ScreenSnapshot): ScreenElement? = openers(s).firstOrNull()

    private fun isOpener(label: String?): Boolean {
        val t = TurkishText.tokens(label ?: return false)
        if (t.none(::isNoun) || t.any { it in NOT_OPENER || it.startsWith("begen") || it.startsWith("yanit") }) return false
        return isNoun(t.first()) && t.size <= 8 || t.size <= 5
    }

    private fun isNoun(w: String) = w.startsWith("yorum") || w.startsWith("comment")

    /** The strip under the comments' own list; its hint may say anything. */
    internal fun box(s: ScreenSnapshot): ScreenElement? {
        val all = mine(s)
        val width = s.elements.maxOfOrNull { it.bounds.right } ?: return null
        val height = s.elements.maxOf { it.bounds.bottom }
        val strips = all.filter { it.clickable && it.enabled && !it.editable && it.bounds.width >= width / 2 && it.bounds.height <= height / 8 }
        strips.firstOrNull { e -> TurkishText.normalize(e.label.orEmpty()).let { it.length <= 60 && ADDS.containsMatchIn(it) } }?.let { return it }
        if (all.none { !it.clickable && isHeading(it.label) }) return null
        val lists = all.filter { it.role == ElementRole.LIST }
        return strips.filter { e -> !e.inListItem && e.bounds.centerY > height * 3 / 4 && lists.none { e.bounds.centerY in it.bounds.top..it.bounds.bottom } }
            .maxByOrNull { it.bounds.bottom }
    }

    /** "Yorumlar", "Yorumlar. 10", "Yorumlar 2,4 Mn". */
    private fun isHeading(label: String?): Boolean {
        val t = TurkishText.tokens(label ?: return false)
        return t.firstOrNull() in HEADINGS && t.size <= 4 && t.drop(1).all { w -> w.any(Char::isDigit) || w in UNITS }
    }

    internal fun field(s: ScreenSnapshot): ScreenElement? {
        val fields = mine(s).filter { it.editable && it.enabled && !SearchField.isField(it, s) }
        return fields.firstOrNull { it.focused } ?: fields.maxByOrNull { it.bounds.bottom }
    }

    // --- The send button -------------------------------------------------------------------------

    private fun holding(s: ScreenSnapshot): ScreenElement? {
        val want = TurkishText.normalize(text).trim()
        return mine(s).firstOrNull { e ->
            e.editable && TurkishText.normalize(e.label.orEmpty()).trim().let { if (want.length <= COMPARE) it == want else it.startsWith(want.take(COMPARE)) }
        }
    }

    private fun ready(s: ScreenSnapshot): ScreenElement? {
        val field = holding(s) ?: return null
        written = true
        return sendButton(s, field)
    }

    internal fun sendButton(s: ScreenSnapshot, field: ScreenElement): ScreenElement? {
        val height = s.elements.maxOf { it.bounds.bottom }
        val near = mine(s).filter { e ->
            e.clickable && e.enabled && !e.editable && e.bounds.height <= height / 8 &&
                e.bounds.bottom >= field.bounds.top - height / 20 && e.bounds.top <= field.bounds.bottom + height / 12
        }
        near.filter { SendButtonLocator.isSendLabel(it.label) || SendButtonLocator.viewEntry(it) in SendButtonLocator.SEND_IDS }.maxByOrNull { it.bounds.right }?.let { return it }
        near.filter { TurkishText.normalize(it.label.orEmpty()).trim() in POSTS }.maxByOrNull { it.bounds.right }?.let { return it }
        // No name we know: the only thing right of the field that came with the text.
        val right = near.filter { it.bounds.left >= field.bounds.right - field.bounds.width / 10 }
        return right.filter { key(it) !in before }.singleOrNull()
    }

    private data class Key(val label: String?, val viewId: String?, val role: ElementRole, val enabled: Boolean)

    private fun key(e: ScreenElement) = Key(e.label, e.viewId, e.role, e.enabled)
    private fun keys(s: ScreenSnapshot) = mine(s).filter { it.clickable }.map(::key).toSet()

    override fun toString() = "CommentSteps"

    private companion object {
        val LOOK = ScreenAction.Wait(1)
        const val SETTLE_MS = 1_000L
        const val COMPARE = 60
        val CLOSED = Regex("\\byorumlar (kapali|kapatildi|devre disi)|\\bcomments are (turned )?off\\b")
        val ADDS = Regex("\\b(yorum (ekle|yaz|yap)|yorumunuzu|add a comment|leave a comment)")
        val HEADINGS = setOf("yorumlar", "comments")
        val UNITS = setOf("mn", "b", "bin", "milyon", "k", "m")
        val FEED_IDS = setOf("inline_playback_time_bar", "home_tabs_bar", "youtube_logo")
        val NOT_OPENER = setOf("hakkinda", "about", "gonder", "gonderin", "send", "kapat", "close", "siralama", "sirala", "sort")
        val POSTS = setOf("paylas", "yayinla", "post", "publish", "yorum yap", "yorum ekle", "yorumu paylas", "comment")
    }
}
