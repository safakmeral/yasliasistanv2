package tr.yasliasistan.app.brain

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import tr.yasliasistan.app.accessibility.ScreenActionRunner
import tr.yasliasistan.app.apps.AllowedApps
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.contacts.AndroidContactNameSource
import tr.yasliasistan.app.contacts.hasContactsPermission
import tr.yasliasistan.app.device.GuideMemory
import tr.yasliasistan.app.device.settingPages
import tr.yasliasistan.app.overlay.OverlayState
import tr.yasliasistan.app.overlay.Phase
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.app.session.DeviceActions
import tr.yasliasistan.core.action.PackageGate
import tr.yasliasistan.core.brain.Advice
import tr.yasliasistan.core.brain.AgentPrompt
import tr.yasliasistan.core.brain.AgentResult
import tr.yasliasistan.core.brain.AgentThought
import tr.yasliasistan.core.brain.AgentWorld
import tr.yasliasistan.core.brain.Lessons
import tr.yasliasistan.core.brain.LiveEvent
import tr.yasliasistan.core.brain.LivePrompt
import tr.yasliasistan.core.brain.Notes
import tr.yasliasistan.core.brain.PrivateNumbers
import tr.yasliasistan.core.brain.ScreenAgent
import tr.yasliasistan.core.brain.ScreenText
import tr.yasliasistan.core.brain.SettingPages
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DecisionLayer
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.rules.AppNameMatcher
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.contacts.ContactName
import tr.yasliasistan.core.risk.AppPolicy
import tr.yasliasistan.core.risk.BankBlock
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.StableScreen
import tr.yasliasistan.core.text.TurkishText
import tr.yasliasistan.speech.ears.LiveHearing
import tr.yasliasistan.speech.net.HttpGateway
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The new assistant: the live model talks and decides ([LiveTalk]), [PhoneTools] does what it asks for, and
 * [ScreenAgent] works on the screen where the phone has no ready way. The old rule-based session is only the
 * fallback without internet or consent. Main thread, unless noted.
 */
internal class Brain(
    private val service: AccessibilityService,
    private val apps: InstalledAppsSource,
    private val rules: DecisionLayer,
    private val devices: DeviceActions,
    private val runner: () -> ScreenActionRunner?,
    private val screen: () -> ScreenSnapshot?,
    private val host: Host,
) {
    interface Host {
        fun render(state: OverlayState)
        fun quietMusic(on: Boolean)
        fun musicPlays(): Boolean
        fun headphones(): Boolean
        fun launch(app: InstalledApp, /** On its first page, not where it was left. */ fresh: Boolean = false): Boolean
        fun launcher(): String?

        /** The app in front; null = not known. */
        fun front(): String?

        /** The live line did not open: the old session listens, beginning with [sound]. */
        fun fallBack(sound: ShortArray)
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "brain-work") }
    private val lessons = Lessons(GuideMemory::get, GuideMemory::put)
    private var talk: LiveTalk? = null
    private var tools: PhoneTools? = null

    /** The number of the job on the screen that runs; 0 = none. */
    @Volatile private var job = 0
    private var jobs = 0
    private var restsUntil = 0L

    /** The last job of this talk: "hayır, öbürü" is understood only with it. */
    private var lastAgent: ScreenAgent? = null

    /** A talk or a job is open: only then the screen is read. Any thread. */
    @Volatile var active = false
        private set

    fun mayStart(): Boolean = SystemClock.elapsedRealtime() >= restsUntil && AppConsents.isGranted(ConsentPurpose.CLOUD_TRANSFER) && LiveHearing.access() != null

    fun start() {
        if (talk != null) return
        val access = LiveHearing.access() ?: return
        active = true
        val phone = Phone()
        tools = PhoneTools(phone, lessons)
        val t = LiveTalk(access, TalkHost(), lessons.told() + host.front()?.let { LivePrompt.front(if ("permissioncontroller" in it) "izin isteyen bir pencere" else AllowedApps.labelOf(it) ?: it) }.orEmpty())
        talk = t
        // Quieter while the user speaks, so that the words are heard over the song.
        host.quietMusic(true)
        changed() // first: "Liva" lets go of the microphone
        t.start()
        worker.execute { apps.launchableApps() }
    }

    fun typed(text: String): Boolean = talk?.also { it.typed(text) } != null

    /** "Dur", "kapan", the bubble: silent, at once. */
    fun stop() {
        stopJob()
        talk?.end("stopped")
    }

    fun release() {
        stop()
        worker.shutdownNow()
    }

    /** One of the phone's own ways is stuck: the agent goes on to [goal], with or without a talk. */
    fun takeTo(goal: String, done: () -> Unit) {
        if (!AppConsents.isGranted(ConsentPurpose.CLOUD_TRANSFER)) return done()
        onScreen(goal, Notes(), showOnly = false) { done() }
    }

    private fun onScreen(goal: String, notes: Notes, showOnly: Boolean, then: (AgentResult) -> Unit) {
        stopJob()
        val hands = runner() ?: return then(AgentResult.Failed("Erişilebilirlik hizmeti kapalı."))
        val mine = ++jobs
        job = mine
        active = true
        changed()
        val said = talk?.lately.orEmpty()
        val known = lastAgent?.story?.let { notes.with("Aynı konuşmada bundan hemen önce yapılan ekran işi (kullanıcı onu düzeltiyor ya da sürdürüyor olabilir). $it") } ?: notes
        hands.runAgent(
            Gate,
            work = { act, isStopped -> ScreenAgent(World(mine, act, isStopped)).also { a -> main.post { if (job == mine) lastAgent = a } }.run(goal, known, showOnly = showOnly, talk = said) },
            crashed = AgentResult.Stopped,
        ) { r ->
            if (job == mine) {
                job = 0
                active = talk != null
                then(r)
                changed()
            }
        }
    }

    private fun stopJob() {
        if (job == 0) return
        job = 0
        runner()?.stop()
        tools?.forget()
    }

    private fun changed() {
        val t = talk ?: return
        val speaking = t.speaking
        // Our own words must be heard as well; after them the video is as loud as the user wants it.
        if (speaking) host.quietMusic(true) else if (loudAgain) host.quietMusic(false)
        host.render(
            OverlayState(
                sessionActive = true, listening = !speaking, typeVisible = !speaking,
                phase = if (speaking) Phase.ANSWERING else if (job != 0) Phase.WORKING else Phase.LISTENING, heard = t.heard, said = t.said,
            ),
        )
    }

    /** The user got what was asked for: no more ducking in this talk, except under our own voice. */
    private var loudAgain = false

    private inner class TalkHost : LiveTalk.Host {
        override fun call(call: LiveEvent.Call, answer: (JsonObject) -> Unit) = tools?.call(call, answer) ?: Unit
        override fun changed() = this@Brain.changed()
        override fun headphones() = host.headphones()
        override fun musicPlays() = host.musicPlays()
        override fun working() = job != 0
        override fun over(sound: ShortArray?) {
            talk = null
            tools?.forget()
            tools = null
            lastAgent = null
            loudAgain = false
            host.quietMusic(false)
            active = job != 0
            host.render(OverlayState.IDLE)
            if (sound != null) {
                // Not tried again and again while the free allowance of the minute is used up.
                restsUntil = SystemClock.elapsedRealtime() + REST_MS
                host.fallBack(sound)
            }
        }
    }

    private inner class Phone : PhoneTools.Phone {
        override fun contacts(then: (List<ContactName>?) -> Unit) = work({ if (hasContactsPermission(service)) AndroidContactNameSource(service).contactNames() else null }, then)
        override fun rules(sentence: String, then: (Decision?) -> Unit) = work({ rules.decide(Command(sentence)) }, then)
        override fun apps(): List<InstalledApp> = apps.launchableApps()
        override fun launch(app: InstalledApp) = closed(app.packageName) == null && host.launch(app, fresh = lessons.about(app.label))
        override fun front() = host.front()?.let { AllowedApps.labelOf(it) ?: it }
        override fun showsInApp(sentence: String, then: (Boolean) -> Unit) = work({
            val s = look()
            val front = s?.windows?.firstOrNull { it.active }?.packageName ?: s?.elements?.firstOrNull()?.packageName
            val ordinary = front != null && front != host.launcher() && front != service.packageName && AppPolicy.SETTINGS_PARTS.none { it == front } && closed(front) == null
            val names = if (ordinary) s!!.elements.filter { it.clickable && it.packageName == front }.mapNotNull { it.label } else emptyList()
            SettingPages.shown(sentence, names).also { SafeLog.event(TAG, "in app: $it, ordinary=$ordinary names=${names.size}") }
        }, then)
        override val devices get() = this@Brain.devices
        override fun screenNow(then: (String) -> Unit) = work({ look()?.let(::readable) ?: "okunamadı" }, then)
        override fun tell(text: String) { talk?.tell(text) }
        override val heard get() = talk?.heard.orEmpty()
        override val turns get() = talk?.turns ?: 0
        override fun later(ms: Long, does: () -> Unit) { main.postDelayed({ if (tools != null) does() }, ms) }
        override fun jobDone() {
            loudAgain = true
            if (talk?.speaking != true) host.quietMusic(false)
        }
        override fun close() {
            stopJob()
            talk?.end("asked to")
        }

        override fun onScreen(goal: String, notes: Notes, showOnly: Boolean, then: (AgentResult) -> Unit) = this@Brain.onScreen(goal, notes, showOnly, then)
    }

    private fun <T> work(does: () -> T, then: (T) -> Unit) {
        worker.execute {
            val r = runCatching(does)
            main.post { r.onSuccess(then).onFailure { SafeLog.event(TAG, "work failed: ${it.javaClass.simpleName}", SafeLog.Level.ERROR); stop() } }
        }
    }

    private fun look() = StableScreen.read(screen, SystemClock::sleep, screenWidth = service.resources.displayMetrics.widthPixels)

    private fun readable(s: ScreenSnapshot): String {
        val numbers = PrivateNumbers()
        return ScreenText.of(s.copy(elements = s.elements.filter { closed(it.packageName) == null }), numbers).take(MAX_TOLD)
    }

    /** The agent's eyes and hands; its worker thread. */
    private inner class World(
        private val mine: Int,
        private val act: (tr.yasliasistan.core.action.ScreenAction) -> tr.yasliasistan.core.action.ExecutionResult,
        private val isStopped: () -> Boolean,
    ) : AgentWorld {
        override fun look() = this@Brain.look().also { s ->
            LiveTalk.trace?.invoke("screen: windows=${s?.windows?.map { "${it.packageName}/${it.active}" }} sealed=${s?.sealed != null} elements=${s?.elements?.groupingBy { it.packageName }?.eachCount()} closed=${s?.elements?.mapNotNull { closed(it.packageName) }?.distinct()}")
        }
        override fun act(action: tr.yasliasistan.core.action.ScreenAction) = act.invoke(action)
        override fun appNamed(name: String): InstalledApp? {
            val all = apps.launchableApps()
            return all.firstOrNull { it.packageName == name || it.label.equals(name, ignoreCase = true) }
                ?: AppNameMatcher.match(AppNameMatcher.nameKey(TurkishText.tokens(name)), all).apps.minByOrNull { it.label.length }
        }
        override val settingPages by lazy { service.settingPages() }
        override val people by lazy {
            val own = apps.launchableApps().flatMap { TurkishText.tokens(it.label) }.toSet()
            (if (hasContactsPermission(service)) AndroidContactNameSource(service).contactNames() else emptyList()).flatMap { TurkishText.tokens(it.displayName) }.filter { it.length > 2 }.toSet() - own
        }
        override fun research(question: String) = AgentCloud.research(question)
        override fun nameOf(packageName: String?) = packageName?.let { AllowedApps.labelOf(it) ?: it } ?: "bilinmiyor"
        override fun closed(packageName: String?) = this@Brain.closed(packageName)
        override fun think(system: String, user: String) = AgentCloud.think(system, user)
        override fun advise(system: String, user: String) = AgentCloud.advise(system, user)
        override fun ask(question: String): String? = wait { then -> tools?.ask(question, then) }
        override fun say(text: String) { main.post { tools?.say(text) } }
        override fun mayPress(button: String): Boolean = wait<Boolean> { then -> tools?.askYes("\"$button\" düğmesine basılsın mı?", then) } == true
        override val stopped get() = isStopped() || job != mine
        override fun now() = SystemClock.elapsedRealtime()
        override fun sleep(ms: Long) = SystemClock.sleep(ms)

        private fun <T : Any> wait(ask: ((T) -> Unit) -> Unit): T? {
            val box = ArrayBlockingQueue<Any>(1)
            // Without a talk nobody can be asked.
            if (tools == null) return null
            main.post { ask { box.offer(it) } }
            val until = now() + ANSWER_MS
            while (!stopped && now() < until) {
                @Suppress("UNCHECKED_CAST")
                (box.poll(200, TimeUnit.MILLISECONDS) as T?)?.let { return it }
            }
            return null
        }
    }

    /**
     * Where the assistant never touches: banks and payment, password safes, the installer, apps the user turned
     * off. The window that asks for a permission is open to it: the user asks for just that ("evet'e bas").
     */
    private fun closed(packageName: String?): String? {
        val p = packageName?.lowercase() ?: return null
        return when {
            BankBlock.isBlocked(p, AllowedApps.labelOf(packageName)) -> "banka ve ödeme uygulamaları asistana kapalı"
            packageName in AllowedApps.removed.value -> "kullanıcı bu uygulamayı asistana kapattı"
            p == service.packageName || CLOSED.any { it in p } -> "bu ekran asistana kapalı, kullanıcı kendisi yapmalı"
            else -> null
        }
    }

    private val Gate = PackageGate { closed(it) == null }

    private companion object {
        const val TAG = "Brain"
        const val REST_MS = 45_000L
        const val ANSWER_MS = 60_000L
        const val MAX_TOLD = 6_000
        val CLOSED = listOf("packageinstaller", "samsungpass", "securefolder", "bitwarden", "onepassword", "lastpass", "dashlane", "keepass", "authenticator", "authy", "credentialmanager", "biometrics")
    }
}

/** One question to the agent's models through our own proxy; any worker thread. */
internal object AgentCloud {
    private val schema by lazy { Json.parseToJsonElement(AgentPrompt.SCHEMA) }
    private val gateway = HttpGateway()

    fun think(system: String, user: String): AgentThought? {
        val result = ask("agent", system, user, schema)
        LiveTalk.trace?.let { t ->
            // Only pages with made-up contents; the user's own screens are not even shown to a probe.
            if (TRACED.any { "EKRAN ($it)" in user }) {
                user.substringAfter("ADIMLAR").chunked(3_000).forEach(t)
                t("$result")
            } else {
                user.substringBefore("ADIMLAR").lines().filter { "işe yarayan yol" in it || it.startsWith("AYAR SAYFALARI") }.forEach { t("notes: $it") }
            }
        }
        return result?.let(AgentThought::read)
    }

    /** The door for thinking it over; while the proxy is an older one, the everyday door. */
    fun advise(system: String, user: String): Advice? {
        val form = Json.parseToJsonElement(AgentPrompt.ADVISE_SCHEMA)
        return (ask("advise", system, user, form) ?: ask("agent", system, user, form))?.let(Advice::read)?.also { a ->
            LiveTalk.trace?.invoke("advice: ${a.why} | yol: ${a.way} | soru: ${a.question} | kullanıcıya: ${a.forUser}")
        }
    }

    /** Only the question goes out, without anything personal in it, and whose Android it is: every maker has menus of its own. */
    fun research(question: String): String? {
        val asked = "$question (telefon: ${android.os.Build.MANUFACTURER}, Android ${android.os.Build.VERSION.RELEASE})"
        LiveTalk.trace?.invoke("research: $asked")
        val text = ask("research", AgentPrompt.RESEARCH, asked, Json.parseToJsonElement(AgentPrompt.RESEARCH_SCHEMA))?.get("text")?.jsonPrimitive?.content
        return text?.let(AgentPrompt::found)?.takeIf(String::isNotBlank)?.also { LiveTalk.trace?.invoke("found: $it") }
    }

    private fun ask(door: String, system: String, user: String, schema: JsonElement): JsonObject? {
        if (!AppConsents.isGranted(ConsentPurpose.CLOUD_TRANSFER)) return null
        val cloud = AppCloud.settings.current() ?: return null
        val body = buildJsonObject {
            put("v", 1)
            put("system", system)
            put("user", user)
            put("schema", schema)
        }.toString()
        val began = SystemClock.elapsedRealtime()
        val answer = runCatching { gateway.postJson("https://${cloud.address.host}/v1/$door", cloud.accessCode.value, body.toByteArray(), CONNECT_MS, READ_MS) }.getOrNull()
        SafeLog.event("Agent", "$door answered in ${SystemClock.elapsedRealtime() - began} ms, code=${answer?.code}")
        if (answer?.code != 200) return null
        return runCatching { Json.parseToJsonElement(answer.body).jsonObject.getValue("result").jsonObject }.getOrNull()
    }

    private val TRACED = listOf("Güvenlik Test", "İzin denetleyici", "com.google.android.permissioncontroller")
    private const val CONNECT_MS = 5_000
    private const val READ_MS = 24_000
}
