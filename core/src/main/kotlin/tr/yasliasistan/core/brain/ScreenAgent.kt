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

    /** The job thought over by a model that takes its time, with all that was seen; null when nobody answered. */
    fun advise(system: String, user: String): Advice? = null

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

    /** What this job did, for the one that follows it in the same talk ("hayır, öbürü"); without numbers. Any thread. */
    @Volatile var story: String? = null
        private set

    /**
     * [approved]: the user has said yes to this very job, sending included. [showOnly]: a page is wanted, nothing may be
     * switched on it. [talk]: the last sentences of the talk in the user's own words; [wish] is only what was made of them.
     */
    fun run(wish: String, notes: Notes = Notes(), approved: Boolean = false, showOnly: Boolean = false, talk: List<String> = emptyList()): AgentResult {
        val numbers = PrivateNumbers()
        val goal = numbers.hide(wish) + (if (approved) " (kullanıcı onayladı)" else "") + if (showOnly) AgentPrompt.SHOW_ONLY else ""
        val steps = ArrayList<String>()
        val hints = notes.lines.toMutableList()
        val personal by lazy { Personal(world.people) }
        val way = Trail(wish)
        val typing = Typing(numbers)
        val pages = SettingPages.like(wish, world.settingPages).map { it.label }
        val map = JobMap(numbers)
        var front: String? = null
        var missed = 0
        var again = 0
        var looks = 0
        var late = 0
        var untried = false
        var researched = 0
        var helped = 0
        var asked = 0
        val said = talk.map(numbers::hide)

        /** [topic] on the internet; false = nothing was found. */
        fun lookUp(topic: String): Boolean {
            val question = personal.strip(topic, typing.dictated)
            val found = if (question.isBlank() || ++researched > MAX_RESEARCHED) null else world.research(question)
            steps += "arastir \"$question\" → " + if (found == null) "bir şey bulunamadı, kendin dene" else "NOTLAR'a eklendi"
            found?.let { hints += "İnternetten (\"$question\"): $it" }
            return found != null
        }

        /** What the model sees of [s]: a bank's page never leaves the phone. */
        fun text(s: ScreenSnapshot): String =
            if (world.closed(front(s)) != null) "(bu uygulama asistana kapalı)" else ScreenText.of(s.copy(elements = s.elements.filter { world.closed(it.packageName) == null }), numbers)

        /** Before giving up or asking: a slow app may have gone on meanwhile, and then all of it was about an old screen. */
        fun wentOn(shown: String): Boolean {
            if (late >= MAX_LATE) return false
            world.sleep(LOOK_MS)
            val now = world.look() ?: return false
            if (now.sealed == null && text(now) == shown) return false
            late++
            steps += "(ekran bu arada değişti, yeniden bak)"
            return true
        }

        /** Stuck: everything that was seen and tried is thought over once more. Null = go on; otherwise what only the user can tell. */
        fun help(why: String): String? {
            helped++
            missed = 0
            again = 0
            looks = 0
            val told = AgentPrompt.stuck(helped, goal, said, front, hints, map.all(), steps)
            val advice = world.advise(AgentPrompt.ADVISE, told)
            SafeLog.event(TAG, "stuck $helped: advice=${advice != null} way=${advice?.way != null} question=${advice?.question != null} user=${advice?.forUser != null}")
            if (advice == null) {
                steps += why + AgentPrompt.LOOK_UP
                return null
            }
            hints.removeAll { it.startsWith(ADVICE) }
            advice.way?.let { hints += "$ADVICE: $it" }
            steps += "$why; iş baştan düşünüldü: \"${advice.why}\"" + if (advice.way == null) "" else "; NOTLAR'daki öneriyi izle"
            untried = advice.way != null
            if (advice.question != null && lookUp(advice.question)) untried = true
            // Once it goes on by itself; after that a person would ask the one beside them.
            return advice.forUser ?: if (helped > 1) "Aradığımı bulamadım. Hangi uygulamada ya da hangi bölümde olduğunu söyler misiniz?" else null
        }

        /** Asks the user and writes the answer down; false = there was none. */
        fun ask(question: String): Boolean {
            asked++
            val answer = world.ask(numbers.show(question)) ?: return false
            steps += "sor \"$question\" → kullanıcı: \"${numbers.hide(answer)}\""
            map.forgive()
            // Now there is something new to go by.
            helped = minOf(helped, 1)
            return true
        }
        val until = world.now() + MAX_MS
        var silent = 0
        repeat(MAX_LOOKS) {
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
            val shown = text(screen)
            val name = world.nameOf(front(screen))
            if (front == null) front = name
            map.arrive(screen, name, shown)
            looks++
            story = PrivateNumbers.NAME.replace("Hedef: $goal\n" + steps.takeLast(STORY).joinToString("\n"), "(numara)")
            // Lost: a person would stop pressing, think it over and look it up now.
            if (missed >= MISSED || again >= AGAIN || looks > LONG && helped == 0) {
                if (helped >= MAX_HELPED) return AgentResult.Failed("Birkaç yol denedim ama bulamadım. Nerede olduğunu biliyorsanız söyleyin, oradan devam edeyim.", lost = true)
                val forUser = help("(takıldın)")
                if (world.stopped) return AgentResult.Stopped
                if (forUser != null && asked < MAX_ASKED && wentOn(shown)) return@repeat
                if (forUser != null && asked < MAX_ASKED && !ask(forUser)) return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Cevap gelmedi, burada bıraktım.")
            }
            val told = AgentPrompt.user(goal, hints, pages, steps, name, shown, said, front, map.here())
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
            val moves = ArrayDeque(thought.moves)
            while (moves.isNotEmpty()) {
                val move = moves.removeFirst().let { if (it.on == null) it.copy(on = called(it, seen)?.id) else it }
                if (world.stopped) return AgentResult.Stopped
                when (move.kind) {
                    // A page that was only to be shown speaks for itself.
                    MoveKind.DONE -> return AgentResult.Done(if (showOnly) "" else numbers.show(move.text.orEmpty()), way.steps.map(personal::strip), personal.strip(numbers.hide(wish), typing.dictated))
                    MoveKind.GIVE_UP -> {
                        if (wentOn(shown)) break
                        if (untried) {
                            untried = false
                            steps += "olmadi \"${move.text.orEmpty()}\" → henüz bırakma: NOTLAR'daki yolu denemedin. Dene; notlar telefonda yapılamadığını söylüyorsa olmadi de"
                            break
                        }
                        if (helped > 0 || researched > 0) return AgentResult.Failed(numbers.show(move.text ?: "Yapamadım."), lost = true)
                        val forUser = help("olmadi \"${move.text.orEmpty()}\" → henüz bırakma")
                        if (forUser != null && wentOn(shown)) break
                        if (forUser != null && !ask(forUser)) return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Cevap gelmedi, burada bıraktım.")
                        break
                    }
                    MoveKind.RESEARCH -> {
                        untried = lookUp(move.text.orEmpty())
                        break
                    }
                    MoveKind.ASK -> {
                        if (wentOn(shown)) break
                        if (asked >= MAX_ASKED) return AgentResult.Failed(numbers.show(move.text.orEmpty()))
                        if (!ask(move.text ?: "Ne yapmamı istersiniz?")) return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Cevap gelmedi, burada bıraktım.")
                        break
                    }
                    else -> {
                        // The page is opened directly, not by way of the settings' first page.
                        if (move.kind == MoveKind.OPEN_APP && moves.firstOrNull()?.kind == MoveKind.OPEN_SETTING) continue
                        // Only on the screen the model saw: what follows in the same breath was decided for the screen after it.
                        val what = if (move.kind in REPEATS && seen === screen) what(move, seen, numbers) else null
                        val spent = what?.let(map::spent)
                        if (spent != null) {
                            steps += "$what → yapılmadı: bunu bu ekranda ${spent.times} kez denedin, sonuç hep aynı (${spent.came}). Yineleme, denenmemiş başka bir şey seç"
                            again = AGAIN
                            break
                        }
                        if (what != null && map.did(what)) again++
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

    private fun front(s: ScreenSnapshot) = s.windows.firstOrNull { it.active }?.packageName ?: s.elements.firstOrNull()?.packageName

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
                MoveKind.TAP, MoveKind.LONG_PRESS, MoveKind.SET -> " " + name(e)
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
        if (move.kind == MoveKind.SET) return set(e ?: return no("bu numarada çubuk yok"), move, name, showOnly, next)
        val action = when (move.kind) {
            MoveKind.TAP, MoveKind.LONG_PRESS -> {
                e ?: return no("bu numarada öge yok")
                if (ScreenText.isBar(e)) return no(USE_SET)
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
                if (numbers.invented(text)) return no("bu numarayı kullanıcı vermedi, uydurma" + (numbers.given()?.let { "; verdiği numara $it" } ?: "; söylemesini iste"))
                if (!SearchField.isField(e, seen)) typing.dictated += text
                return typed(e, text.take(ScreenAction.MAX_TEXT_CHARS), wanted, name, typing)
            }
            MoveKind.ENTER -> ScreenAction.Enter(e?.let(ElementRef::of))
            MoveKind.SCROLL -> if (e != null && ScreenText.isBar(e)) return no(USE_SET) else ScreenAction.Scroll(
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
        var r = world.act(action)
        // Signing in or loading takes some apps seconds, in which nothing on the page moves.
        if (r.code == ExecutionCode.SUCCESS && !r.screenChanged && (move.kind == MoveKind.TAP || move.kind == MoveKind.ENTER)) {
            val until = world.now() + PATIENCE_MS
            while (!world.stopped && !r.screenChanged && world.now() < until) {
                world.sleep(LOOK_MS)
                val now = world.look() ?: continue
                if (ScreenText.of(now, numbers) != ScreenText.of(seen, numbers)) r = ExecutionResult(ExecutionCode.SUCCESS, screenChanged = true, screen = now)
            }
        }
        val told = name + if (move.kind == MoveKind.SCROLL || move.kind == MoveKind.OPEN_APP || move.kind == MoveKind.OPEN_SETTING) " ${move.text.orEmpty()}" else ""
        return when {
            r.code != ExecutionCode.SUCCESS -> Did("$told → olmadı (${reason(r)})", worked = false, lookAgain = true)
            move.kind == MoveKind.WAIT -> Did("$told → beklendi", worked = false, lookAgain = true)
            r.screenChanged -> Did("$told → ekran değişti", worked = true, lookAgain = !stillThere(next, seen, r.screen))
            else -> Did("$told → ekran değişmedi", worked = false, lookAgain = true)
        }
    }

    /** A bar is moved the way a finger does it; one that did not follow is told its new place. Then it is read where it stands. */
    private fun set(bar: ScreenElement, move: AgentMove, name: String, showOnly: Boolean, next: AgentMove?): Did {
        fun no(why: String) = Did("$name → olmadı: $why", worked = false, lookAgain = true)
        world.closed(bar.packageName)?.let { return no(it) }
        if (showOnly) return no("yalnız gösterilmesi istendi, ayar değiştirilmez; sayfa açıksa iş bitti")
        if (!ScreenText.isBar(bar)) return no("bu bir çubuk değil")
        val percent = move.text?.let { PERCENT.find(it) }?.value?.toIntOrNull()?.takeIf { it <= 100 } ?: return no("metin alanına 0 ile 100 arasında bir yüzde yaz")
        val told = "$name %$percent"
        fun off(at: Float) = kotlin.math.abs(at - percent / 100f)
        // Bars go in steps of their own: the nearest one is the one that was asked for. It was read back, so an end planned with it stands.
        fun done(at: Float) = Did("$told → çubuk şimdi %${(at * 100).toInt()}, oldu; istenen yere en yakın basamak bu, yeniden ayarlama", worked = true, lookAgain = next?.kind != MoveKind.DONE)
        bar.rangeShare?.let { if (off(it) <= THERE) return done(it) }
        var stands: Float? = null
        for (touch in listOf(true, false)) {
            if (world.stopped) break
            val r = world.act(ScreenAction.SetSlider(ElementRef.of(bar), percent / 100f, touch = touch))
            val now = (r.screen ?: world.look())?.elements?.firstOrNull { ScreenText.isBar(it) && it.windowId == bar.windowId && it.viewId == bar.viewId && kotlin.math.abs(it.bounds.top - bar.bounds.top) < SAME_PLACE }
            stands = now?.rangeShare
            // Nothing to read: what the phone says has to do.
            if (stands == null && r.code == ExecutionCode.SUCCESS) return Did("$told → " + if (r.screenChanged) "ekran değişti" else "ekran değişmedi", r.screenChanged, lookAgain = true)
            if (stands != null && (off(stands) <= THERE || off(stands) <= NEAR && stands != bar.rangeShare)) return done(stands)
        }
        return Did("$told → çubuk yerinde kaldı" + stands?.let { " (%${(it * 100).toInt()})" }.orEmpty(), worked = false, lookAgain = true)
    }

    /** A step in words that stay the same when the lines of the screen get other numbers. */
    private fun what(move: AgentMove, seen: ScreenSnapshot, numbers: PrivateNumbers): String {
        val e = move.on?.let(seen::element)
        val on = e?.label?.takeIf { !e.secret && !e.editable }?.let { " \"${numbers.hide(it).take(60)}\"" } ?: move.on?.let { " $it numaralı adsız öge" + e?.viewId?.let { id -> " (${id.substringAfterLast('/')})" }.orEmpty() }.orEmpty()
        return move.kind.wire + on + if (move.kind == MoveKind.TAP || move.text == null) "" else " ${numbers.hide(move.text)}"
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
        const val MAX_RESEARCHED = 3
        const val MAX_HELPED = 3
        const val STORY = 12
        const val ADVICE = "Baştan düşününce bulunan yol"
        const val USE_SET = "bu bir çubuk; dokunma ve kaydırma işe yaramaz, ayarla eylemiyle yüzdesini ver"
        const val NEAR = 0.08f
        const val THERE = 0.035f
        val PERCENT = Regex("\\d{1,3}")

        /** So many steps without effect, repetitions on the same screen, or looks at the screen, and the job is thought over. */
        const val MISSED = 3
        const val AGAIN = 2
        const val LONG = 9
        val REPEATS = setOf(MoveKind.TAP, MoveKind.LONG_PRESS, MoveKind.SCROLL, MoveKind.OPEN_APP, MoveKind.OPEN_SETTING)
        const val SILENT_MS = 1_500L
        const val USER_MS = 60_000L
        const val LOOK_MS = 700L
        const val PATIENCE_MS = 3_500L
        const val MAX_LATE = 4
        const val WAIT_MS = 1_200L
        const val SAME_PLACE = 40
        const val LONGEST_NAME = 50
        val PHONE = Regex("[+\\d ]*(\\[TEL_\\d+])")
        val SETTINGS = AppPolicy.SETTINGS_PARTS
        val SWITCHES = setOf(ElementRole.SWITCH, ElementRole.CHECKBOX, ElementRole.RADIO)
    }
}
