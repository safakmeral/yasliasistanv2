package tr.yasliasistan.core.brain

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ExecutionCode
import tr.yasliasistan.core.action.ExecutionResult
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.risk.AppPolicy
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.SearchField
import tr.yasliasistan.core.screen.TextKind

sealed interface AgentResult {
    /** [text]: what to tell; [way]: the steps that led there, for the next time; [goal]: what they are good for. Both without anything personal. */
    data class Done(val text: String, val way: List<String>, val goal: String) : AgentResult

    /** [lost]: the way was not found; not just a bad line or no answer from the user. */
    data class Failed(val text: String, val lost: Boolean = false) : AgentResult
    data object Stopped : AgentResult
}

/** What the agent needs from the phone. All calls block and come from one worker thread. */
interface AgentWorld {
    /** The settled screen; null when it cannot be read. */
    fun look(): ScreenSnapshot?
    fun act(action: ScreenAction): ExecutionResult
    fun appNamed(name: String): InstalledApp?

    /** The pages of the phone's settings, each opened like an app; empty where they are not known. */
    val settingPages: List<InstalledApp>

    /** Single words of the names in the address book, normalized: they are neither stored nor searched for. */
    val people: Set<String>

    /** Looks up on the internet how something is done; null = nothing found. */
    fun research(question: String): String?
    fun nameOf(packageName: String?): String

    /** Why this app may not be touched (bank, password safe); null = it may. */
    fun closed(packageName: String?): String?

    /** The model's answer; null when nobody answered. */
    fun think(system: String, user: String): AgentThought?

    /** Asks the user; null = no answer. */
    fun ask(question: String): String?

    /** Says something to the user and goes on. */
    fun say(text: String)

    /** A yes from the user before [button] is pressed (sending, paying, deleting). */
    fun mayPress(button: String): Boolean
    val stopped: Boolean
    fun now(): Long
    fun sleep(ms: Long)
}

/**
 * Does a job on the screen the way a person does: look, take a step, look what became of it. Nothing is planned
 * ahead, so a window nobody expected is just the next screen. What each step really changed is written down for
 * the model, also what a box holds after typing.
 */
class ScreenAgent(private val world: AgentWorld, private val guard: PressGuard = PressGuard()) {

    /** [approved]: the user has said yes to this very job, sending included. [showOnly]: a page is wanted, nothing may be switched on it. */
    fun run(wish: String, notes: Notes = Notes(), approved: Boolean = false, showOnly: Boolean = false): AgentResult {
        val numbers = PrivateNumbers()
        val goal = numbers.hide(wish) + (if (approved) " (kullanıcı onayladı)" else "") + if (showOnly) AgentPrompt.SHOW_ONLY else ""
        val steps = ArrayList<String>()
        val hints = notes.lines.toMutableList()
        val personal by lazy { Personal(world.people) }
        val way = Trail(wish)
        val typing = Typing(numbers)
        val pages = SettingPages.like(wish, world.settingPages).map { it.label }
        var missed = 0
        val before = HashSet<String>()
        var again = 0
        var untried = false
        var researched = 0
        var pushed = false
        val until = world.now() + MAX_MS
        var silent = 0
        var asked = 0
        repeat(MAX_LOOKS) { look ->
            if (world.stopped) return AgentResult.Stopped
            if (world.now() > until) return AgentResult.Failed("Çok uzun sürdü, bitiremedim.", lost = true)
            val screen = world.look() ?: return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Ekranı okuyamadım.")
            screen.sealed?.let { title ->
                // The user presses; the phone sees by itself that the window is gone.
                world.say("Ekrandaki \"${title}\" penceresinin düğmesine Android yalnız sizin basmanıza izin veriyor. Siz basın, gerisini ben yaparım.")
                if (!pressed(title)) return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Pencere açık kaldı, devam edemedim.")
                steps += "pencere \"${numbers.hide(title)}\" → düğmesine kullanıcı kendisi bastı, pencere kapandı"
                return@repeat
            }
            val app = screen.windows.firstOrNull { it.active }?.packageName ?: screen.elements.firstOrNull()?.packageName
            // Only what is on the screen of an open app is sent; a bank's page never leaves the phone.
            val shown = if (world.closed(app) != null) "(bu uygulama asistana kapalı)" else ScreenText.of(screen.copy(elements = screen.elements.filter { world.closed(it.packageName) == null }), numbers)
            // Lost in the menus: a person would look it up now.
            if (!pushed && researched == 0 && (missed >= MISSED || again >= AGAIN || look >= LONG)) steps += "(takıldın)".also { pushed = true } + AgentPrompt.LOOK_UP
            val told = AgentPrompt.user(goal, hints, pages, steps, world.nameOf(app), shown)
            val thought = world.think(AgentPrompt.system(told), told)
            if (world.stopped) return AgentResult.Stopped
            if (thought == null) {
                if (++silent > MAX_SILENT) return AgentResult.Failed("İnternetteki yardımcı cevap vermedi.")
                world.sleep(SILENT_MS)
                return@repeat
            }
            silent = 0
            SafeLog.event(TAG, "step ${steps.size}: ${thought.moves}")
            var seen: ScreenSnapshot = screen
            // The very same screen and the same thing on it again: whatever changed in between led nowhere.
            thought.moves.first().let { m -> if (m.kind in REPEATS && !before.add("${m.kind} ${m.on} ${m.text} ${shown.hashCode()}")) again++ }
            val moves = ArrayDeque(thought.moves)
            while (moves.isNotEmpty()) {
                val move = moves.removeFirst().let { if (it.on == null) it.copy(on = called(it, seen)?.id) else it }
                if (world.stopped) return AgentResult.Stopped
                when (move.kind) {
                    // A page that was only to be shown speaks for itself.
                    MoveKind.DONE -> return AgentResult.Done(if (showOnly) "" else numbers.show(move.text.orEmpty()), way.steps.map(personal::strip), personal.strip(numbers.hide(wish), typing.dictated))
                    MoveKind.GIVE_UP -> {
                        if (untried) {
                            untried = false
                            steps += "olmadi \"${move.text.orEmpty()}\" → henüz bırakma: NOTLAR'daki yolu denemedin. Dene; notlar telefonda yapılamadığını söylüyorsa olmadi de"
                            break
                        }
                        if (pushed || researched > 0) return AgentResult.Failed(numbers.show(move.text ?: "Yapamadım."), lost = true)
                        pushed = true
                        steps += "olmadi \"${move.text.orEmpty()}\" → henüz bırakma" + AgentPrompt.LOOK_UP
                        break
                    }
                    MoveKind.RESEARCH -> {
                        val question = personal.strip(move.text.orEmpty(), typing.dictated)
                        val found = if (question.isBlank() || ++researched > MAX_RESEARCHED) null else world.research(question)
                        steps += "arastir \"$question\" → " + if (found == null) "bir şey bulunamadı, kendin dene" else "NOTLAR'a eklendi"
                        found?.let { hints += "İnternetten (\"$question\"): $it" }
                        untried = found != null
                        break
                    }
                    MoveKind.ASK -> {
                        if (++asked > MAX_ASKED) return AgentResult.Failed(numbers.show(move.text.orEmpty()))
                        val question = move.text ?: "Ne yapmamı istersiniz?"
                        val answer = world.ask(numbers.show(question)) ?: return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Cevap gelmedi, burada bıraktım.")
                        steps += "sor \"$question\" → kullanıcı: \"${numbers.hide(answer)}\""
                        break
                    }
                    else -> {
                        // The page is opened directly, not by way of the settings' first page.
                        if (move.kind == MoveKind.OPEN_APP && moves.firstOrNull()?.kind == MoveKind.OPEN_SETTING) continue
                        val did = step(move, seen, moves.firstOrNull(), numbers, approved, showOnly, typing)
                        // A no is the end of the job, not the beginning of a way around it.
                        if (did.refused) return AgentResult.Stopped
                        steps += did.told
                        untried = false
                        if (did.worked) way.add(move, seen) else if (move.kind != MoveKind.WAIT) missed++
                        if (did.lookAgain) {
                            // The model took a way that worked before: while the next button of it is there, it need not be asked.
                            val next = notes.after(way.steps).takeIf { did.worked } ?: break
                            seen = world.look()?.takeIf { it.sealed == null && called(next, it) != null } ?: break
                            moves.clear()
                            moves += next
                        }
                    }
                }
            }
        }
        return AgentResult.Failed("Çok adım denedim ama bitiremedim.", lost = true)
    }

    private fun pressed(title: String): Boolean {
        val until = world.now() + USER_MS
        while (!world.stopped && world.now() < until) {
            world.sleep(LOOK_MS)
            val now = world.look() ?: continue
            if (now.sealed != title) return true
        }
        return false
    }

    /** The way as it is worth remembering: without detours, line numbers and what was typed. */
    private class Trail(private val goal: String) {
        val steps = ArrayList<String>()

        fun add(move: AgentMove, on: ScreenSnapshot) {
            val e = move.on?.let(on::element)
            when (move.kind) {
                MoveKind.BACK -> { steps.removeLastOrNull(); return }
                MoveKind.HOME -> { steps.clear(); return }
                // Opened again: begun anew.
                MoveKind.OPEN_APP, MoveKind.OPEN_SETTING -> steps.indexOfFirst { it.startsWith(move.kind.wire) }.let { if (it >= 0) steps.subList(it, steps.size).clear() }
                else -> Unit
            }
            val step = move.kind.wire + when (move.kind) {
                MoveKind.TAP, MoveKind.LONG_PRESS -> " " + name(e)
                MoveKind.TYPE -> if (e != null && SearchField.isField(e, on)) " (arama kutusuna)" else " (kutuya)"
                MoveKind.OPEN_APP, MoveKind.OPEN_SETTING, MoveKind.SCROLL -> " " + move.text.orEmpty()
                else -> ""
            }
            if (steps.lastOrNull() != step) steps += step
        }

        /** Contents change and may be somebody's: only what looks like a menu's own words is kept. */
        private fun name(e: ScreenElement?): String {
            val label = e?.label?.substringBefore(',')?.trim().orEmpty()
            val menu = label.isNotEmpty() && label.length <= LONGEST_NAME && label.none(Char::isDigit) && !e!!.editable
            val wanted = e?.textKind == TextKind.LIST_CONTENT && e.packageName !in SETTINGS && label.length > 2 && label.lowercase() in goal.lowercase()
            return if (wanted) "(hedefteki satır)" else if (menu) label else "(uygun olan)"
        }
    }

    private class Did(val told: String, val worked: Boolean, val lookAgain: Boolean, val refused: Boolean = false)

    private fun step(move: AgentMove, seen: ScreenSnapshot, next: AgentMove?, numbers: PrivateNumbers, approved: Boolean, showOnly: Boolean, typing: Typing): Did {
        val e = move.on?.let(seen::element)
        val name = move.kind.wire + (move.on?.let { " $it" }.orEmpty()) + (if (e == null || e.secret || e.editable) "" else e.label?.let { " \"${numbers.hide(it).take(60)}\"" }.orEmpty())
        fun no(why: String) = Did("$name → olmadı: $why", worked = false, lookAgain = true)
        val action = when (move.kind) {
            MoveKind.TAP, MoveKind.LONG_PRESS -> {
                e ?: return no("bu numarada öge yok")
                world.closed(e.packageName)?.let { return no(it) }
                if (showOnly && (e.checkable || e.role in SWITCHES)) return no("yalnız gösterilmesi istendi, ayar değiştirilmez; sayfa açıksa iş bitti")
                if (!approved && guard.needsYes(e, seen) && !world.mayPress(e.label.orEmpty())) return Did(name, worked = false, lookAgain = true, refused = true)
                if (move.kind == MoveKind.TAP) ScreenAction.Tap(ElementRef.of(e)) else ScreenAction.LongPress(ElementRef.of(e))
            }
            MoveKind.TYPE -> {
                e ?: return no("bu numarada kutu yok")
                world.closed(e.packageName)?.let { return no(it) }
                if (e.secret) return no("gizli kutu; kullanıcı kendisi yazmalı")
                if (!e.editable) return no("buraya yazılamaz, önce kutuya dokun")
                // "05[TEL_1]": the models like to help; the phone finds the right beginning itself.
                val wanted = move.text?.let { t -> PHONE.matchEntire(t)?.takeIf { NumberRules.phoneKey(numbers.show(t).filter(Char::isDigit)) == null }?.groupValues?.get(1) ?: t } ?: return no("yazılacak metin yok")
                val text = numbers.show(wanted)
                // A name that is still there stands for nothing the user gave.
                if (PrivateNumbers.NAME.containsMatchIn(text)) return no("kullanıcı böyle bir numara vermedi; hedef bunu istemiyorsa iş bitti, istiyorsa sor")
                if (!SearchField.isField(e, seen)) typing.dictated += text
                return typed(e, text.take(ScreenAction.MAX_TEXT_CHARS), wanted, name, typing)
            }
            MoveKind.ENTER -> ScreenAction.Enter(e?.let(ElementRef::of))
            MoveKind.SCROLL -> ScreenAction.Scroll(
                e?.takeIf { it.scrollable }?.let(ElementRef::of),
                when (move.text?.lowercase()) {
                    "yukari", "yukarı" -> ScrollDirection.UP
                    "sag", "sağ" -> ScrollDirection.RIGHT
                    "sol" -> ScrollDirection.LEFT
                    else -> ScrollDirection.DOWN
                },
                ScrollLength.LONG,
            )
            MoveKind.BACK -> ScreenAction.Back
            MoveKind.HOME -> ScreenAction.Home
            MoveKind.OPEN_SETTING -> {
                val page = move.text?.let { SettingPages.named(it, world.settingPages) } ?: return no("bu adda bir ayar sayfası yok" + SettingPages.like(move.text.orEmpty(), world.settingPages).joinToString(", ") { it.label }.let { if (it.isEmpty()) "" else ", yakın adlar: $it" })
                ScreenAction.OpenApp(page)
            }
            MoveKind.OPEN_APP -> {
                val app = move.text?.let(world::appNamed) ?: return no("\"${move.text}\" adında yüklü uygulama yok")
                world.closed(app.packageName)?.let { return no(it) }
                ScreenAction.OpenApp(app)
            }
            else -> ScreenAction.Wait(WAIT_MS)
        }
        val r = world.act(action)
        val told = name + if (move.kind == MoveKind.SCROLL || move.kind == MoveKind.OPEN_APP || move.kind == MoveKind.OPEN_SETTING) " ${move.text.orEmpty()}" else ""
        return when {
            r.code != ExecutionCode.SUCCESS -> Did("$told → olmadı (${reason(r)})", worked = false, lookAgain = true)
            move.kind == MoveKind.WAIT -> Did("$told → beklendi", worked = false, lookAgain = true)
            r.screenChanged -> Did("$told → ekran değişti", worked = true, lookAgain = !stillThere(next, seen, r.screen))
            else -> Did("$told → ekran değişmedi", worked = false, lookAgain = true)
        }
    }

    /** The one thing on the screen with the name in [move]. Never a switch: whether it is on already has to be seen. */
    private fun called(move: AgentMove, on: ScreenSnapshot): ScreenElement? {
        val name = move.text?.takeIf { move.kind == MoveKind.TAP } ?: return null
        return on.elements.singleOrNull { it.actionable && !it.checkable && it.role !in SWITCHES && (it.label.equals(name, ignoreCase = true) || it.label?.substringBefore(',').equals(name, ignoreCase = true)) }
    }

    /** Keys of a calculator or a dial pad: the next one is still where it was, so there is nothing to think about. */
    private fun stillThere(next: AgentMove?, seen: ScreenSnapshot, now: ScreenSnapshot?): Boolean {
        val e = next?.takeIf { it.kind == MoveKind.TAP || it.kind == MoveKind.TYPE }?.on?.let(seen::element) ?: return false
        return now != null && now.sealed == null && now.elements.any { it.role == e.role && it.label == e.label && it.bounds == e.bounds && it.packageName == e.packageName }
    }

    /** What was typed in this job, and in which forms a number was already tried in which box. */
    private class Typing(val numbers: PrivateNumbers) {
        val dictated = LinkedHashSet<String>()
        private val tried = HashMap<String, MutableSet<String>>()

        /**
         * Boxes want a phone number with or without its 0 or +90, and seldom say which: the forms not yet tried here
         * come first, so a number the app refused is never typed the same way again.
         */
        fun forms(box: ScreenElement, text: String): List<String> {
            val national = NumberRules.phoneKey(text.filter(Char::isDigit))?.takeIf { it.length == 10 && text.none(Char::isLetter) } ?: return listOf(text)
            val used = tried.getOrPut("${box.windowId}/${box.bounds.left}/$national") { HashSet() }
            val all = listOf(text.filterNot(Char::isWhitespace), national, "0$national", "+90$national").distinct()
            if (used.containsAll(all)) used.clear()
            return all.filterNot { it in used }
        }

        fun tried(box: ScreenElement, form: String) {
            NumberRules.phoneKey(form.filter(Char::isDigit))?.let { tried["${box.windowId}/${box.bounds.left}/$it"]?.add(form) }
        }
    }

    /** What the box really holds afterwards is read back: half a number is seen at once. */
    private fun typed(box: ScreenElement, text: String, wanted: String, name: String, typing: Typing): Did {
        val told = "$name \"$wanted\""
        var target = box
        var holds = ""
        for (form in typing.forms(box, text)) {
            if (world.stopped) break
            typing.tried(box, form)
            val r = world.act(ScreenAction.TypeText(ElementRef.of(target), form))
            if (r.code != ExecutionCode.SUCCESS) return Did("$told → olmadı (${reason(r)})", worked = false, lookAgain = true)
            val now = (r.screen ?: world.look())?.elements?.firstOrNull { it.editable && it.windowId == box.windowId && kotlin.math.abs(it.bounds.top - box.bounds.top) < SAME_PLACE && kotlin.math.abs(it.bounds.left - box.bounds.left) < SAME_PLACE }
                ?: return Did("$told → yazıldı", worked = true, lookAgain = true)
            holds = now.label.orEmpty()
            if (holds(holds, form)) return Did("$told → yazıldı", worked = true, lookAgain = false)
            target = now
        }
        return Did("$told → kutuda şimdi \"${typing.numbers.hide(holds)}\" yazıyor, istenenle aynı değil", worked = false, lookAgain = true)
    }

    /** The box may put in spaces and leave out the 0 or the +90 it shows itself. */
    private fun holds(box: String, wanted: String): Boolean {
        val national = NumberRules.phoneKey(wanted.filter(Char::isDigit))?.takeIf { wanted.none(Char::isLetter) }
        if (national != null) return box.filter(Char::isDigit).let { it.endsWith(national) && it.removeSuffix(national) in setOf("", "0", "90", "0090") }
        return box.isNotEmpty() && squeezed(box).endsWith(squeezed(wanted))
    }

    private fun squeezed(s: String) = s.filter(Char::isLetterOrDigit).lowercase()

    private fun reason(r: ExecutionResult) = when (r.code) {
        ExecutionCode.SCREEN_CHANGED -> "ekran o sırada değişti"
        ExecutionCode.ELEMENT_NOT_FOUND -> "öge artık yok"
        ExecutionCode.REFUSED -> "bu ögeye asistan dokunamaz"
        else -> "telefon yapamadı"
    }

    private companion object {
        const val TAG = "Agent"
        const val MAX_LOOKS = 40
        const val MAX_MS = 5 * 60_000L
        const val MAX_SILENT = 3
        const val MAX_ASKED = 5
        const val MAX_RESEARCHED = 2

        /** So many steps without effect, returns to the same place, or looks at the screen, and the way is looked up. */
        const val MISSED = 3
        const val AGAIN = 2
        const val LONG = 9
        val REPEATS = setOf(MoveKind.TAP, MoveKind.LONG_PRESS, MoveKind.SCROLL, MoveKind.OPEN_APP, MoveKind.OPEN_SETTING)
        const val SILENT_MS = 1_500L
        const val USER_MS = 60_000L
        const val LOOK_MS = 700L
        const val WAIT_MS = 1_200L
        const val SAME_PLACE = 40
        const val LONGEST_NAME = 50
        val PHONE = Regex("[+\\d ]*(\\[TEL_\\d+])")
        val SETTINGS = AppPolicy.SETTINGS_PARTS
        val SWITCHES = setOf(ElementRole.SWITCH, ElementRole.CHECKBOX, ElementRole.RADIO)
    }
}
