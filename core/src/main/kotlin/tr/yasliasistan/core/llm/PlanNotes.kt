package tr.yasliasistan.core.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import tr.yasliasistan.core.action.ActionKind
import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.TextKind
import tr.yasliasistan.core.masking.PersonalApps
import tr.yasliasistan.core.text.TurkishText

/** Where the notes are kept (the app's private storage; only text). */
interface NoteStore {
    fun load(): String?
    fun save(text: String)
}

/**
 * One step of a job that worked, described so that it is found again on another day and another layout:
 * by the element's name and the developer's view name, never by a place on the screen.
 * [fromCommand]: the text (typed or looked for) is the part of the command that changes ("Müslüm Gürses").
 */
data class NoteStep(
    val kind: ActionKind,
    val packageName: String? = null,
    val label: String? = null,
    val viewId: String? = null,
    val role: ElementRole? = null,
    val text: String? = null,
    val fromCommand: Boolean = false,
    val direction: ScrollDirection? = null,
    val appLabel: String? = null,
    val activity: String? = null,
) {
    override fun toString() = "NoteStep($kind)"
}

/** A job the assistant finished once: the words it was asked with, and how it was done. */
data class PlanNote(
    /** Words of the command; [SLOT] stands for the part that may change. */
    val words: List<String>,
    /** App the job started in when its first step does not open one; else null. */
    val startsIn: String?,
    val readback: String,
    val steps: List<NoteStep>,
    val usedAt: Long,
    /** Something was only changed: afterwards the user is brought back to where they were. */
    val goesBack: Boolean = false,
) {
    override fun toString() = "PlanNote(steps=${steps.size})"

    companion object {
        const val SLOT = "*"
    }
}

/**
 * The assistant's notebook: a job that needed the cloud (and maybe a question or several tries) is
 * written down once it succeeded, and the next similar command is done from the note, at once and
 * without the internet. "Müslüm Gürses dinlemek istiyorum" also serves "Zeki Müren dinlemek istiyorum":
 * what was typed is recognized as part of the command. A note that no longer fits the phone (an app's
 * update moved a button) is thrown away and the job goes on with the cloud from where it is.
 */
class PlanNotes(private val store: NoteStore, private val clock: () -> Long = System::currentTimeMillis) {

    class Found(val note: PlanNote, val slot: String?)

    @Synchronized
    fun find(command: String, frontPackage: String?): Found? {
        val said = words(command)
        if (said.isEmpty() || pointsAtScreen(command)) return null
        return read().filter { it.startsIn == null || it.startsIn == frontPackage }
            .firstNotNullOfOrNull { note -> match(note.words, said, command)?.let { Found(note, it.ifEmpty { null }) } }
    }

    @Synchronized
    fun used(note: PlanNote) = write(read().map { if (it.words == note.words && it.startsIn == note.startsIn) it.copy(usedAt = clock()) else it })

    @Synchronized
    fun drop(note: PlanNote) = write(read().filterNot { it.words == note.words && it.startsIn == note.startsIn })

    /** Writes the finished job down; false when it cannot be repeated from its steps. */
    @Synchronized
    fun add(command: String, readback: String, startedIn: String?, steps: List<NoteStep>, goesBack: Boolean = false): Boolean {
        if (steps.isEmpty() || steps.size > MAX_STEPS || onlyOpens(command, steps) || pointsAtScreen(command)) return false
        val opens = steps.first().kind == ActionKind.OPEN_APP
        if (!opens && startedIn == null) return false
        val typed = steps.firstOrNull { it.kind == ActionKind.TYPE }?.text
        val slot = typed?.let { slotIn(command, it) }
        val words = if (slot == null) words(command) else slot
        if (words.isEmpty() || words.size > MAX_WORDS) return false
        val marked = if (slot == null) steps else steps.map { s ->
            when {
                s.kind == ActionKind.TYPE && s.text == typed -> s.copy(fromCommand = true, text = null, label = null)
                s.label != null && containsAll(s.label, typed!!) -> s.copy(fromCommand = true, label = null)
                else -> s
            }
        }
        val note = PlanNote(words, if (opens) null else startedIn, readback, marked, clock(), goesBack)
        write((listOf(note) + read().filterNot { it.words == note.words && it.startsIn == note.startsIn }).take(MAX_NOTES))
        return true
    }

    // --- Commands --------------------------------------------------------------------------------

    /** The command with the typed words replaced by one [PlanNote.SLOT]; null when they are not in it, or little else is. */
    private fun slotIn(command: String, typed: String): List<String>? {
        val all = TurkishText.tokens(command.substringBefore('\n'))
        val part = TurkishText.tokens(typed)
        if (part.isEmpty() || part.size >= all.size) return null
        val at = (0..all.size - part.size).firstOrNull { i -> part.indices.all { sameWord(all[i + it], part[it]) } } ?: return null
        val before = all.take(at).filterNot { it in POLITE }
        val after = all.drop(at + part.size).filterNot { it in POLITE }
        if ((before + after).none { it.length >= MIN_TELLING && it !in GENERIC }) return null
        return before + PlanNote.SLOT + after
    }

    /** Null = another job; "" = the same job; else the words standing for the slot, as they were said. */
    private fun match(note: List<String>, said: List<String>, command: String): String? {
        val slot = note.indexOf(PlanNote.SLOT)
        if (slot < 0) {
            if (note.size != said.size) return null
            val left = said.toMutableList()
            // The order of Turkish words is free: "sesi biraz kıs", "biraz sesi kıs".
            for (w in note) {
                val i = left.indexOfFirst { sameWord(it, w) }
                if (i < 0) return null
                left.removeAt(i)
            }
            return ""
        }
        val before = note.take(slot)
        val after = note.drop(slot + 1)
        val size = said.size - before.size - after.size
        if (size !in 1..MAX_SLOT_WORDS) return null
        if (!before.indices.all { sameWord(said[it], before[it]) }) return null
        if (!after.indices.all { sameWord(said[said.size - after.size + it], after[it]) }) return null
        val wanted = said.subList(before.size, before.size + size)
        // The user's own spelling (İ, ş, capitals) is what gets typed.
        val raw = command.substringBefore('\n').split(Regex("\\s+")).filter { TurkishText.normalize(it) in wanted }
        return raw.joinToString(" ") { it.trim(',', '.', '!', '?', '"') }.ifEmpty { wanted.joinToString(" ") }
    }

    private fun words(command: String) = TurkishText.tokens(command.substringBefore('\n')).filterNot { it in POLITE }

    // --- Storage ---------------------------------------------------------------------------------

    private fun read(): List<PlanNote> = decode(store.load()).filter { clock() - it.usedAt <= UNUSED_LIMIT_MS && !onlyOpens(it.words.joinToString(" "), it.steps) }

    private fun write(notes: List<PlanNote>) = store.save(encode(notes))

    companion object {
        private const val VERSION = 1
        /** Its lists are there at once: a row not seen is further down, not still loading. */
        private const val SETTINGS = "com.android.settings"
        private const val MAX_NOTES = 60
        private const val MAX_STEPS = 15
        private const val MAX_WORDS = 14
        private const val MAX_SLOT_WORDS = 7
        private const val MIN_TELLING = 4
        private const val UNUSED_LIMIT_MS = 180L * 24 * 60 * 60 * 1000

        private val POLITE = setOf(
            "lutfen", "bana", "benim", "bir", "bi", "hemen", "simdi", "hadi", "haydi", "misin", "musun", "misiniz", "musunuz", "mi", "mu", "de", "da",
            "acaba", "biraz", "artik", "efendim", "hey", "yardimci", "liva", "levi", "zahmet", "olmazsa", "rica", "etsem", "ederim",
        )

        /** Verbs that fit any job: alone they do not tell which one is meant. */
        private val GENERIC = setOf("istiyorum", "isterim", "istesem", "goster", "gosterir", "yapar", "yapsana", "acar", "acsana", "acabilir", "bakar", "bulur", "soyle", "soyler")

        /** The steps only open an app, but the command says more than the app's name and "aç". */
        /** "İlk haberi aç", "şunu beğen": what is meant stands on the screen of that moment and is another one tomorrow. */
        internal fun pointsAtScreen(command: String): Boolean = TurkishText.tokens(command.substringBefore('\n')).any { it in POINTING }

        private val POINTING = setOf(
            "ilk", "ilkini", "birinci", "ikinci", "ikincisini", "ucuncu", "ucuncusunu", "dorduncu", "besinci", "son", "sonuncu", "sonuncusunu", "sonraki", "siradaki", "onceki", "diger", "digerini", "oteki", "obur",
            "bu", "bunu", "buna", "su", "sunu", "suna", "onu", "ona", "ustteki", "alttaki", "sagdaki", "soldaki", "ortadaki", "bastaki", "ekrandaki", "listedeki", "buradaki", "suradaki",
        )

        internal fun onlyOpens(command: String, steps: List<NoteStep>): Boolean {
            if (steps.isEmpty() || steps.any { it.kind != ActionKind.OPEN_APP }) return false
            return opensOnly(command, steps.last().appLabel.orEmpty())
        }

        /** [command] says more than "open the app called [label]". */
        internal fun opensOnly(command: String, label: String): Boolean {
            val app = TurkishText.tokens(label)
            val more = TurkishText.tokens(command.substringBefore('\n')).filterNot { w ->
                w in POLITE || w in GENERIC || w.startsWith("uygulama") || tr.yasliasistan.core.decision.rules.OpenAppRule.isOpenVerb(w) ||
                    app.any { a -> sameWord(a, w) || w.startsWith(a) || TurkishText.isStemWithSuffix(w, a) }
            }
            return more.isNotEmpty()
        }

        /** The same word, give or take a Turkish ending. Numbers and short words must be equal; "kapat" is not "kapatma". */
        internal fun sameWord(a: String, b: String): Boolean {
            if (a == b) return true
            if (a.any(Char::isDigit) || b.any(Char::isDigit)) return false
            if (minOf(a.length, b.length) < 4 || isNegative(a) != isNegative(b)) return false
            val shared = a.commonPrefixWith(b).length
            return shared >= 4 && shared * 10 >= maxOf(a.length, b.length) * 6
        }

        private fun isNegative(w: String) = NEGATIVE.containsMatchIn(w)
        private val NEGATIVE = Regex("(ma|me|mayin|meyin|mayi|meyi|masin|mesin|miyor|muyor)$")

        /** [label] names all of [wanted] ("Müslüm Gürses - Affet" for "müslüm gürses"). */
        internal fun containsAll(label: String, wanted: String): Boolean {
            val have = TurkishText.tokens(label)
            val want = TurkishText.tokens(wanted)
            return want.isNotEmpty() && want.all { w -> have.any { it == w || (w.length >= 4 && it.startsWith(w)) } }
        }

        // --- Steps -----------------------------------------------------------------------------------

        /** [action] as a note; null when the element has nothing it could be found by again. */
        fun stepOf(action: ScreenAction, element: ScreenElement?): NoteStep? = when {
            // In a chat or contacts app the rows are people and their words: such a job is never written down.
            action is ScreenAction.Targeted && PersonalApps.holdsPeople(action.target.packageName) &&
                (action is ScreenAction.TypeText || element == null || element.textKind != TextKind.UI_LABEL) -> null
            else -> describe(action, element)
        }

        private fun describe(action: ScreenAction, element: ScreenElement?): NoteStep? = when (action) {
            is ScreenAction.OpenApp -> NoteStep(ActionKind.OPEN_APP, action.app.packageName, appLabel = action.app.label, activity = action.app.activityName)
            is ScreenAction.Tap, is ScreenAction.LongPress -> {
                val ref = (action as ScreenAction.Targeted).target
                val label = ref.label?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
                if (label == null && ref.viewId == null) null else NoteStep(action.kind, ref.packageName, label, ref.viewId, ref.role)
            }
            is ScreenAction.TypeText -> NoteStep(ActionKind.TYPE, action.target.packageName, element?.label, action.target.viewId, action.target.role, action.text)
            is ScreenAction.Enter -> NoteStep(ActionKind.ENTER)
            ScreenAction.Back -> NoteStep(ActionKind.BACK)
            ScreenAction.Home -> NoteStep(ActionKind.HOME)
            // Up and down is searched for again on the live page; a sideways move is part of the way.
            is ScreenAction.Scroll -> NoteStep(ActionKind.SCROLL, direction = action.direction)
            is ScreenAction.SetSlider, is ScreenAction.Wait, is ScreenAction.HandOver, ScreenAction.Done -> null
        }

        /** The note's steps as a task; each looks its element up on the screen it finds. */
        fun tasksOf(found: Found): List<TaskStep> = found.note.steps.map { s ->
            if (s.kind == ActionKind.TAP && s.text == InAppSearch.SEARCH) {
                TaskStep(InAppSearch.Opener(s.packageName), explore = null, name = "arama", verify = false, told = false, patienceMs = 6_000)
            } else when (s.kind) {
                ActionKind.OPEN_APP -> TaskStep(StepPlanner.fixed(ScreenAction.OpenApp(InstalledApp(s.appLabel.orEmpty(), s.packageName.orEmpty(), s.activity.orEmpty()))), explore = null)
                ActionKind.ENTER -> TaskStep(StepPlanner.fixed(ScreenAction.Enter()), explore = null)
                ActionKind.BACK -> TaskStep(StepPlanner.fixed(ScreenAction.Back), explore = null)
                ActionKind.HOME -> TaskStep(StepPlanner.fixed(ScreenAction.Home), explore = null)
                ActionKind.SCROLL -> TaskStep(StepPlanner.fixed(ScreenAction.Scroll(null, s.direction ?: ScrollDirection.DOWN, ScrollLength.MEDIUM)), explore = null)
                else -> TaskStep(NoteTarget(s, found.slot), explore = ScrollDirection.DOWN, name = s.label, verify = false, patienceMs = if (s.packageName == SETTINGS) 1_200 else 5_000)
            }
        }

        // --- Text form -------------------------------------------------------------------------------

        fun encode(notes: List<PlanNote>): String = buildJsonObject {
            put("v", JsonPrimitive(VERSION))
            put("notes", buildJsonArray {
                notes.forEach { n ->
                    add(buildJsonObject {
                        put("words", JsonArray(n.words.map(::JsonPrimitive)))
                        put("in", n.startsIn?.let(::JsonPrimitive) ?: JsonNull)
                        put("say", JsonPrimitive(n.readback))
                        put("at", JsonPrimitive(n.usedAt))
                        if (n.goesBack) put("back", JsonPrimitive(true))
                        put("steps", JsonArray(n.steps.map(::encode)))
                    })
                }
            })
        }.toString()

        private fun encode(s: NoteStep): JsonObject = buildJsonObject {
            put("k", JsonPrimitive(s.kind.wireName))
            fun put(key: String, value: String?) { if (value != null) put(key, JsonPrimitive(value)) }
            put("p", s.packageName)
            put("l", s.label)
            put("id", s.viewId)
            put("r", s.role?.name)
            put("t", s.text)
            put("d", s.direction?.wireName)
            put("a", s.appLabel)
            put("c", s.activity)
            if (s.fromCommand) put("s", JsonPrimitive(true))
        }

        /** Empty for anything malformed or from another version. */
        fun decode(text: String?): List<PlanNote> = try {
            val root = kotlinx.serialization.json.Json.parseToJsonElement(text ?: return emptyList()).jsonObject
            if (root["v"]?.jsonPrimitive?.longOrNull != VERSION.toLong()) emptyList() else root["notes"]!!.jsonArray.map { e ->
                val n = e.jsonObject
                PlanNote(
                    words = n["words"]!!.jsonArray.map { it.jsonPrimitive.content },
                    startsIn = n["in"]?.jsonPrimitive?.contentOrNull,
                    readback = n["say"]!!.jsonPrimitive.content,
                    steps = n["steps"]!!.jsonArray.map { decodeStep(it.jsonObject) },
                    usedAt = n["at"]!!.jsonPrimitive.longOrNull!!,
                    goesBack = n["back"]?.jsonPrimitive?.booleanOrNull == true,
                )
            }
        } catch (_: RuntimeException) {
            emptyList()
        }

        private fun decodeStep(o: JsonObject): NoteStep {
            fun s(key: String) = o[key]?.jsonPrimitive?.contentOrNull
            return NoteStep(
                kind = ActionKind.ofWire(s("k"))!!, packageName = s("p"), label = s("l"), viewId = s("id"),
                role = s("r")?.let { r -> ElementRole.entries.firstOrNull { it.name == r } }, text = s("t"),
                fromCommand = o["s"]?.jsonPrimitive?.booleanOrNull == true, direction = ScrollDirection.ofWire(s("d")), appLabel = s("a"), activity = s("c"),
            )
        }
    }
}

/** Finds a note's element on the live screen: name and view name, then either one alone when it is the only one. */
internal class NoteTarget(private val step: NoteStep, private val slot: String?) : StepPlanner {

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        if (step.kind == ActionKind.TYPE) {
            val text = (if (step.fromCommand) slot else step.text) ?: return null
            val fields = own(screen).filter { it.editable }
            val field = fields.firstOrNull { step.viewId != null && it.viewId == step.viewId } ?: fields.firstOrNull { it.focused } ?: fields.firstOrNull { tr.yasliasistan.core.screen.SearchField.isField(it, screen) } ?: fields.singleOrNull()
            return field?.let { ScreenAction.TypeText(ElementRef.of(it), text) }
        }
        val e = find(own(screen).filter { it.clickable || it.longClickable }) ?: return null
        return if (step.kind == ActionKind.LONG_PRESS) ScreenAction.LongPress(ElementRef.of(e)) else ScreenAction.Tap(ElementRef.of(e))
    }

    private fun own(screen: ScreenSnapshot) = screen.elements.filter { it.enabled && !it.secret && (step.packageName == null || it.packageName == step.packageName) }

    private fun find(all: List<ScreenElement>): ScreenElement? {
        if (step.fromCommand) {
            val wanted = slot ?: return null
            val hits = all.filter { e -> !e.editable && e.label?.let { PlanNotes.containsAll(it, wanted) && !isAdvert(it) } == true }
            // A box around the whole result list carries all of its rows' words: the row is meant, not the box.
            val rows = hits.filter { box -> hits.none { it.id != box.id && inside(it.bounds, box.bounds) } }
            return rows.firstOrNull { it.label?.substringBefore(',')?.let(::key) == key(wanted) } ?: rows.firstOrNull()
        }
        val name = step.label?.let(::key)
        val named = if (name == null) emptyList() else all.filter { it.label?.substringBefore(',')?.let(::key) == name }
        named.firstOrNull { it.viewId == step.viewId && it.role == step.role }?.let { return it }
        named.firstOrNull()?.let { return it }
        // An icon without a name, or one whose name holds a changing count ("Mesajlar, 3 yeni").
        val same = if (step.viewId == null) emptyList() else all.filter { it.viewId == step.viewId && it.role == step.role }
        return if (name == null) same.singleOrNull() else null
    }

    private fun key(s: String) = TurkishText.normalize(s)

    private fun inside(a: Bounds, b: Bounds) = a != b && a.left >= b.left && a.right <= b.right && a.top >= b.top && a.bottom <= b.bottom

    companion object {
        private val ADVERT = setOf("reklam", "sponsorlu", "sponsored", "ad")

        fun isAdvert(label: String) = TurkishText.tokens(label).any { it in ADVERT }
    }
}
