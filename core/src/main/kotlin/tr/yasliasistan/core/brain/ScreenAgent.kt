package tr.yasliasistan.core.brain

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ExecutionCode
import tr.yasliasistan.core.action.ExecutionResult
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

sealed interface AgentResult {
    /** [text]: what to tell; [way]: the steps that led there, for the next time. */
    data class Done(val text: String, val way: List<String>) : AgentResult
    data class Failed(val text: String) : AgentResult
    data object Stopped : AgentResult
}

/** What the agent needs from the phone. All calls block and come from one worker thread. */
interface AgentWorld {
    /** The settled screen; null when it cannot be read. */
    fun look(): ScreenSnapshot?
    fun act(action: ScreenAction): ExecutionResult
    fun appNamed(name: String): InstalledApp?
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
    fun run(wish: String, notes: List<String> = emptyList(), approved: Boolean = false, showOnly: Boolean = false): AgentResult {
        val numbers = PrivateNumbers()
        val goal = numbers.hide(wish) + (if (approved) " (kullanıcı onayladı)" else "") + if (showOnly) AgentPrompt.SHOW_ONLY else ""
        val steps = ArrayList<String>()
        val way = ArrayList<String>()
        val until = world.now() + MAX_MS
        var silent = 0
        var asked = 0
        repeat(MAX_LOOKS) {
            if (world.stopped) return AgentResult.Stopped
            if (world.now() > until) return AgentResult.Failed("Çok uzun sürdü, bitiremedim.")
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
            val told = AgentPrompt.user(goal, notes, steps, world.nameOf(app), shown)
            val thought = world.think(AgentPrompt.system(told), told)
            if (world.stopped) return AgentResult.Stopped
            if (thought == null) {
                if (++silent > MAX_SILENT) return AgentResult.Failed("İnternetteki yardımcı cevap vermedi.")
                world.sleep(SILENT_MS)
                return@repeat
            }
            silent = 0
            SafeLog.event(TAG, "step ${steps.size}: ${thought.moves}")
            for ((i, move) in thought.moves.withIndex()) {
                if (world.stopped) return AgentResult.Stopped
                when (move.kind) {
                    MoveKind.DONE -> return AgentResult.Done(numbers.show(move.text.orEmpty()), way)
                    MoveKind.GIVE_UP -> return AgentResult.Failed(numbers.show(move.text ?: "Yapamadım."))
                    MoveKind.ASK -> {
                        if (++asked > MAX_ASKED) return AgentResult.Failed(numbers.show(move.text.orEmpty()))
                        val question = move.text ?: "Ne yapmamı istersiniz?"
                        val answer = world.ask(numbers.show(question)) ?: return if (world.stopped) AgentResult.Stopped else AgentResult.Failed("Cevap gelmedi, burada bıraktım.")
                        steps += "sor \"$question\" → kullanıcı: \"${numbers.hide(answer)}\""
                        break
                    }
                    else -> {
                        val did = step(move, screen, thought.moves.getOrNull(i + 1), numbers, approved, showOnly)
                        // A no is the end of the job, not the beginning of a way around it.
                        if (did.refused) return AgentResult.Stopped
                        steps += did.told
                        if (did.worked) way += did.told.substringBefore(" →")
                        if (did.lookAgain) break
                    }
                }
            }
        }
        return AgentResult.Failed("Çok adım denedim ama bitiremedim.")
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

    private class Did(val told: String, val worked: Boolean, val lookAgain: Boolean, val refused: Boolean = false)

    private fun step(move: AgentMove, seen: ScreenSnapshot, next: AgentMove?, numbers: PrivateNumbers, approved: Boolean, showOnly: Boolean): Did {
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
                val text = move.text?.let(numbers::show) ?: return no("yazılacak metin yok")
                // A name that is still there stands for nothing the user gave.
                if (PrivateNumbers.NAME.containsMatchIn(text)) return no("kullanıcı böyle bir numara vermedi; hedef bunu istemiyorsa iş bitti, istiyorsa sor")
                return typed(e, text.take(ScreenAction.MAX_TEXT_CHARS), move.text, name, numbers)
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
            MoveKind.OPEN_APP -> {
                val app = move.text?.let(world::appNamed) ?: return no("\"${move.text}\" adında yüklü uygulama yok")
                world.closed(app.packageName)?.let { return no(it) }
                ScreenAction.OpenApp(app)
            }
            else -> ScreenAction.Wait(WAIT_MS)
        }
        val r = world.act(action)
        val told = name + if (move.kind == MoveKind.SCROLL || move.kind == MoveKind.OPEN_APP) " ${move.text.orEmpty()}" else ""
        return when {
            r.code != ExecutionCode.SUCCESS -> Did("$told → olmadı (${reason(r)})", worked = false, lookAgain = true)
            move.kind == MoveKind.WAIT -> Did("$told → beklendi", worked = false, lookAgain = true)
            r.screenChanged -> Did("$told → ekran değişti", worked = true, lookAgain = !stillThere(next, seen, r.screen))
            else -> Did("$told → ekran değişmedi", worked = false, lookAgain = true)
        }
    }

    /** Keys of a calculator or a dial pad: the next one is still where it was, so there is nothing to think about. */
    private fun stillThere(next: AgentMove?, seen: ScreenSnapshot, now: ScreenSnapshot?): Boolean {
        val e = next?.takeIf { it.kind == MoveKind.TAP || it.kind == MoveKind.TYPE }?.on?.let(seen::element) ?: return false
        return now != null && now.sealed == null && now.elements.any { it.role == e.role && it.label == e.label && it.bounds == e.bounds && it.packageName == e.packageName }
    }

    /** What the box really holds afterwards is read back: half a number is seen at once. */
    private fun typed(box: ScreenElement, text: String, wanted: String, name: String, numbers: PrivateNumbers): Did {
        val r = world.act(ScreenAction.TypeText(ElementRef.of(box), text))
        val told = "$name \"$wanted\""
        if (r.code != ExecutionCode.SUCCESS) return Did("$told → olmadı (${reason(r)})", worked = false, lookAgain = true)
        val now = (r.screen ?: world.look())?.elements?.firstOrNull { it.editable && it.windowId == box.windowId && kotlin.math.abs(it.bounds.top - box.bounds.top) < SAME_PLACE && kotlin.math.abs(it.bounds.left - box.bounds.left) < SAME_PLACE }
        val holds = now?.label.orEmpty()
        val same = squeezed(holds).endsWith(squeezed(text).trimStart('0')) && holds.isNotEmpty()
        return if (same || now == null) Did("$told → yazıldı", worked = true, lookAgain = now == null)
        else Did("$told → kutuda şimdi \"${numbers.hide(holds)}\" yazıyor, istenenle aynı değil", worked = false, lookAgain = true)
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
        const val SILENT_MS = 1_500L
        const val USER_MS = 60_000L
        const val LOOK_MS = 700L
        const val WAIT_MS = 1_200L
        const val SAME_PLACE = 40
        val SWITCHES = setOf(ElementRole.SWITCH, ElementRole.CHECKBOX, ElementRole.RADIO)
    }
}
