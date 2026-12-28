package tr.yasliasistan.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tr.yasliasistan.app.listen.ListenSetupActivity
import tr.yasliasistan.app.listen.VoiceInputCoordinator
import tr.yasliasistan.app.listen.hasMicPermission
import tr.yasliasistan.app.metrics.AppMetrics
import tr.yasliasistan.app.overlay.OverlayCallbacks
import tr.yasliasistan.app.overlay.OverlayController
import tr.yasliasistan.app.overlay.OverlayState
import tr.yasliasistan.app.overlay.TouchTraceOverlay
import tr.yasliasistan.app.session.AssistantSession
import tr.yasliasistan.app.session.CachedAppsSource
import tr.yasliasistan.app.session.HandlerScheduler
import tr.yasliasistan.app.session.PackageManagerAppsSource
import tr.yasliasistan.app.session.ResourceTexts
import tr.yasliasistan.app.session.SessionPorts
import tr.yasliasistan.app.session.WorkerFailures
import tr.yasliasistan.app.session.WorkerThread
import tr.yasliasistan.app.session.launchApp
import tr.yasliasistan.app.typing.TypeCommandActivity
import tr.yasliasistan.app.typing.TypedCommands
import tr.yasliasistan.app.voice.AssistantVoice
import tr.yasliasistan.app.device.AndroidPhoneFacts
import tr.yasliasistan.core.guide.PageReading
import tr.yasliasistan.core.clarify.DailyRule
import tr.yasliasistan.core.clarify.TeachRule
import tr.yasliasistan.core.decision.DecisionCoordinator
import tr.yasliasistan.core.decision.DecisionEngine
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.RuleLayer
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.guide.GuideCommand
import tr.yasliasistan.core.guide.GuideCommands
import tr.yasliasistan.app.contacts.AndroidContactAccess
import tr.yasliasistan.app.contacts.ClarifyResourceTexts
import tr.yasliasistan.app.device.AndroidDeviceActions
import tr.yasliasistan.core.clarify.ClarificationEngine
import tr.yasliasistan.core.clarify.ClarificationRule
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.rules.OpenAppRule
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.context.ConversationContext
import tr.yasliasistan.core.metrics.ScreenMetrics
import tr.yasliasistan.core.Defaults
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.cloud.CloudResourceTexts
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.llm.CloudReadyLayer
import tr.yasliasistan.core.llm.LanguageModelLayer
import tr.yasliasistan.core.llm.PlanExecutor
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.masking.ScreenScope
import tr.yasliasistan.core.risk.AppPolicy
import tr.yasliasistan.core.risk.BlockingStepConfirmer
import tr.yasliasistan.core.risk.StepConfirmer
import tr.yasliasistan.core.risk.ConfirmButton
import tr.yasliasistan.core.risk.ConfirmPort
import tr.yasliasistan.core.risk.ConfirmQuestion
import tr.yasliasistan.core.risk.ConfirmSignal
import tr.yasliasistan.core.risk.StepConfirmRequest
import tr.yasliasistan.speech.recognition.SelectedSpeechEngine
import tr.yasliasistan.speech.tts.SpeechRate

/** In-process view of whether the system has bound our accessibility service. */
object AccessibilityServiceStatus {
    private val mutableConnected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()

    internal fun set(value: Boolean) {
        mutableConnected.value = value
    }
}

/**
 * Hosts the floating bubble and "Dur" overlays (G-06) and the end-to-end assistant session (G-11).
 * G-19: the screen is read only through [screenReader], on request and only while a task is open
 * (NFG-53). The window-change events the XML config subscribes to are never read here; they only
 * keep the system's node cache fresh on Android 10-11.
 */
class AssistantAccessibilityService : AccessibilityService(), OverlayCallbacks, TypedCommands.Listener {

    private var overlay: OverlayController? = null
    private val appWords by lazy { tr.yasliasistan.app.device.AppWords(applicationContext) }
    private var captionJob: Job? = null
    private var pagesJob: Job? = null
    private var writingJob: Job? = null
    private var bubbleJob: Job? = null

    /** B8: "Liva"; closed unless the user turned it on. */
    private var wake: tr.yasliasistan.app.wake.WakeController? = null
    private var voiceInput: VoiceInputCoordinator? = null

    /** The live model and its agent; the [session] below is the way without internet. */
    private var brain: tr.yasliasistan.app.brain.Brain? = null
    private var session: AssistantSession? = null
    private var worker: WorkerThread? = null
    private var contacts: AndroidContactAccess? = null

    /** G-19 snapshot source for the executor (G-20); returns null when no task is open. */
    internal var screenReader: ScreenReader? = null
        private set

    /** G-20 executor; stopped by "Dur" (FG-23). */
    private var screenActions: ScreenActionRunner? = null

    /** G-26: the open step question of "Sen yap" (Evet/Hayır answer it while it is pending). */
    private var stepConfirmer: BlockingStepConfirmer? = null

    /** G-38: language-model layer; [runPlan] runs its confirmed plans. */
    private var planLayer: LanguageModelLayer? = null

    /** G-21: touch dot and scroll arrow of "Sen yap" steps. */
    private var touchTrace: TouchTraceOverlay? = null

    /**
     * U-2: before a screen read the caption must stop taking taps, or the nodes fully under it
     * (WhatsApp's Send button) are reported as not visible. Runs on the main thread; true = changed.
     */
    private fun captionStopsTakingTaps(): Boolean {
        val controller = overlay ?: return false
        if (Looper.myLooper() == Looper.getMainLooper()) return controller.refreshCaptionTouch()
        val changed = java.util.concurrent.atomic.AtomicBoolean(false)
        val done = java.util.concurrent.CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                changed.set(controller.refreshCaptionTouch())
            } finally {
                done.countDown()
            }
        }
        done.await(CAPTION_SWITCH_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        return changed.get()
    }

    /** B5: a worker thread failed unexpectedly: the job ends cleanly and one sentence is said. */
    private fun recover() {
        screenActions?.stop()
        tr.yasliasistan.app.device.PhotoGuideTask.stop()
        tr.yasliasistan.app.device.GuideTask.stop()
        session?.abort()
        AssistantVoice.sayNow(getString(tr.yasliasistan.app.R.string.session_crashed))
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        WorkerFailures.listener = ::recover
        AccessibilityServiceStatus.set(true)
        overlay = OverlayController(this, this).also { it.show() }
        // G-08 / U-1c: spoken sentences are shown as text next to the bubble only with "Yazı desteği" on.
        captionJob = MainScope().launch {
            kotlinx.coroutines.flow.combine(
                AssistantVoice.caption,
                AssistantVoice.captionsOn,
                AssistantVoice.status,
            ) { said, on, status ->
                val voiceWorks = status is tr.yasliasistan.speech.tts.VoiceStatus.Ready ||
                    status == tr.yasliasistan.speech.tts.VoiceStatus.Checking
                tr.yasliasistan.app.overlay.CaptionPolicy.overlayText(on, voiceWorks, said)
            }.collect { overlay?.showCaption(it) }
        }
        writingJob = MainScope().launch {
            kotlinx.coroutines.flow.combine(AssistantVoice.captionsOn, AssistantVoice.status) { on, status ->
                on || !(status is tr.yasliasistan.speech.tts.VoiceStatus.Ready || status == tr.yasliasistan.speech.tts.VoiceStatus.Checking)
            }.collect { overlay?.writing = it }
        }
        pagesJob = MainScope().launch { tr.yasliasistan.app.ui.OwnPages.inFront.collect { overlay?.ownPageInFront = it } }
        session = createSession()
        val readingScreen = {
            session?.taskActive == true || brain?.active == true || screenActions?.debugTaskOpen == true || screenActions?.pressTaskOpen == true || tr.yasliasistan.app.device.PhotoGuideTask.active ||
                tr.yasliasistan.app.device.GuideTask.active || tr.yasliasistan.app.device.HomeScan.active
        }
        overlay?.readingScreen = readingScreen
        val reader = ScreenReader(this, isTaskActive = readingScreen, beforeRead = ::captionStopsTakingTaps)
        screenReader = reader
        ScreenActions.reader = reader
        // G-20: "Sen yap" executor; G-24 replaces the interim gate with the allowlist + bank block.
        // G-21/G-22: dot/arrow overlay and one-line narration of each verified step (worker -> main thread).
        val trace = TouchTraceOverlay(this).also { touchTrace = it; ScreenActions.guide = it }
        // Hafta-3 feedback: the caption keeps clear of the "Ben yapayım" ring.
        trace.onGuideRing = { box -> overlay?.avoidGuideRing(box) }
        val main = Handler(Looper.getMainLooper())
        val stepTexts = StepResourceTexts(this)
        // G-26: a Medium/High step is said, its target ringed, and the Evet/Hayır buttons wait for the answer.
        val confirmer = BlockingStepConfirmer(object : ConfirmPort {
            override fun ask(request: StepConfirmRequest, question: ConfirmQuestion) {
                val text = stepTexts.question(request, question)
                main.post {
                    overlay?.showStepConfirm(true)
                    session?.onStepQuestionShown()
                    request.target?.let { trace.showGuide(it, Defaults.CONFIRM_TIMEOUT_MS + Defaults.CONFIRM_SPEECH_MAX_MS) } // closed with the question
                    // UD-3: the 10 s answer wait starts when the question has been said; then the
                    // microphone listens for a spoken "evet"/"hayır" (judged only by StepConfirmFlow).
                    AssistantVoice.sayNext(text) {
                        stepConfirmer?.spoken(question)
                        main.post {
                            val confirmer = stepConfirmer
                            if (confirmer?.pending == true) session?.listenForStepAnswer(confirmer::submit)
                        }
                    }
                }
            }

            override fun close(confirmed: Boolean) {
                main.post {
                    overlay?.showStepConfirm(false)
                    session?.onStepQuestionClosed()
                    trace.clearGuide()
                }
            }
        }, speechMaxMs = Defaults.CONFIRM_SPEECH_MAX_MS).also { stepConfirmer = it }
        screenActions = ScreenActionRunner(
            this, reader, AssistantAppPolicy, session?.screenMetrics ?: ScreenMetrics.NONE,
            texts = stepTexts,
            // The job is done, not talked about: a sentence per step always came later than the step itself.
            narrator = tr.yasliasistan.core.action.Narrator.NONE,
            indicator = trace,
            confirmer = confirmer,
        )
            .also { ScreenActions.runner = it }
        ScreenActions.global = ::performGlobalAction
        ScreenActions.floating = { pkg -> windows.any { it.isInPictureInPictureMode && it.root?.packageName?.toString() == pkg } }
        ScreenActions.pageTexts = ::pageTexts
        ScreenActions.front = ::appInFront
        ScreenActions.onHome = { launcherPackage != null && appInFront() == launcherPackage }
        ScreenActions.readable = ::readable
        ScreenActions.pageHost = ::pageHost
        TypedCommands.register(this)
        val wakes = tr.yasliasistan.app.wake.WakeController(this, ::stopLesson, ::onBubbleTapped).also { wake = it }
        bubbleJob = MainScope().launch {
            kotlinx.coroutines.flow.combine(tr.yasliasistan.app.overlay.BubbleSettings.on, wakes.usable, wakes.locked) { on, called, locked -> (on || !called) && !locked }
                .collect { overlay?.bubbleWanted = it }
        }
        wakes.start()
        SafeLog.event(TAG, "service connected")
    }

    /** G-11: bubble -> on-device speech -> dialog -> decision -> voice -> action. */
    private fun createSession(): AssistantSession {
        val texts = ResourceTexts(this)
        val apps = CachedAppsSource(PackageManagerAppsSource(this), SystemClock::elapsedRealtime)
        val contacts = AndroidContactAccess(this).also { contacts = it }
        // G-37: clarification rules (contacts, messaging apps, settings) first, then "open app".
        val finder = ContactFinder(contacts)
        val clarify = ClarificationEngine(finder, apps, ClarifyResourceTexts(this), askText = true)
        // G-42 (FG-39): "sen yap" right after it ended a Settings guide does the rest first.
        val jobs = listOf(DailyRule(AndroidPhoneFacts(this), apps), ClarificationRule(clarify), OpenAppRule(apps))
        // B3: "öğret" reads the job with the same rules and shows it instead.
        val rules = RuleLayer(listOf(tr.yasliasistan.core.decision.rules.LockedPhoneRule(::phoneLocked, getString(tr.yasliasistan.app.R.string.phone_locked), jobs.first()), Rule(::guideHandover), TeachRule(jobs) { planLayer?.takeUnfinished() }) + jobs)
        // G-39 context, shared with the fixed "neden" command of G-17.
        val conversation = ConversationContext(texts, book = tr.yasliasistan.core.context.PhraseBook(tr.yasliasistan.app.device.GuideMemory.phrases), soundOn = tr.yasliasistan.app.device.SoundControl(this)::sounds)
        // G-38: language model last (NFG-24); silent like before when no proxy or no consent (no call).
        val model = languageModel(apps, contacts, conversation.talk::before).also { planLayer = it }
        val engine = DecisionEngine(rules, languageModel = CloudReadyLayer(AppCloud.client, model, local = model::local, offerConsent = {
            Decision.Act(
                Action.OpenFix(tr.yasliasistan.core.decision.AppFix.CLOUD_CONSENT),
                certain = false,
                readback = getString(tr.yasliasistan.app.R.string.cloud_offer_consent),
                announcement = getString(tr.yasliasistan.app.R.string.cloud_opening_fix),
            )
        }, withoutConsent = { Decision.Say(getString(tr.yasliasistan.app.R.string.cloud_no_consent)) }))
        val decisions = DecisionCoordinator(engine, texts, context = conversation, apps = AssistantAppPolicy, repair = tr.yasliasistan.core.clarify.CommandRepair(finder::isNameWord), cloud = model)
        val worker = WorkerThread().also { worker = it }
        val ears = SelectedSpeechEngine(this)
        // The first sentence after the phone was switched on should be as quick as the tenth.
        Thread({
            SystemClock.sleep(WARM_UP_AFTER_MS)
            val began = SystemClock.elapsedRealtime()
            appWords.prepare(listOf(appInFront(), "com.android.settings", "com.google.android.youtube", "com.android.chrome", "com.android.vending"))
            runCatching {
                decisions.isWholeAndHarmless("bu cümle yalnızca bir ısınma turu için söylendi")
                model.warmUp()
            }
            SafeLog.event(TAG, "warmed up in ${SystemClock.elapsedRealtime() - began} ms")
        }, "warm-up").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }.start()
        val devices = AndroidDeviceActions(this, plans = ::runPlan, findWay = ::findWay, masking = { MaskingSession(contacts.book().maskingIndex) })
        brain = tr.yasliasistan.app.brain.Brain(
            this, apps, rules = RuleLayer(jobs), devices = devices, runner = { screenActions }, screen = { screenReader?.snapshot() },
            host = BrainHost(),
        )
        return AssistantSession(
            scheduler = HandlerScheduler(),
            decisions = decisions,
            background = worker,
            speaker = AssistantVoice.speaker,
            texts = texts,
            ports = Ports(apps, contacts, worker),
            microphoneFactory = { ui ->
                // G-07/G-15: offline speech input (system recognizer or Whisper, EnginePolicy decides);
                // prepare() only checks availability, the mic stays closed.
                VoiceInputCoordinator(ears, ::hasMicPermission, ui, headphones = tr.yasliasistan.app.voice.Headphones(this)::connected)
                    .also { it.prepare(); voiceInput = it }
            },
            clock = SystemClock::elapsedRealtime,
            metricsSink = AppMetrics.store, // G-18: numbers and codes only, kept on the device
            devices = devices,
            explain = conversation::explain,
            followUpMs = Defaults.FOLLOW_UP_MS,
            voiceBusy = AssistantVoice::busy,
            alongside = ears::listensAlongside,
            announceAfterMs = ANNOUNCE_AFTER_MS,
            sayingNow = { AssistantVoice.caption.value },
        ).also {
            AssistantVoice.setBeforeSpeak(it::onBeforeSpeech)
            tr.yasliasistan.speech.ears.WholeCommands.knows = it::knowsWhole
        }
    }

    private fun phoneLocked() = getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked == true

    /**
     * G-38: the model layer. The executor and the step confirmer are created after the session in
     * [onServiceConnected], so they are looked up when a plan runs; without them no step is done.
     */
    private fun languageModel(apps: CachedAppsSource, contacts: AndroidContactAccess, talk: () -> List<tr.yasliasistan.core.context.TalkLog.Exchange>) = LanguageModelLayer(
        client = AppCloud.client,
        phrases = CloudResourceTexts(this),
        newMasking = { MaskingSession(contacts.book().maskingIndex) },
        // U-5: the model plans on a screen that stopped moving (a sliding page gives stale bounds).
        screen = {
            val began = SystemClock.elapsedRealtime()
            tr.yasliasistan.core.screen.StableScreen.read(                { screenReader?.snapshot() }, SystemClock::sleep,
                screenWidth = resources.displayMetrics.widthPixels, // G-38K: a page still sliding in is off the screen
            ).also { SafeLog.event(TAG, "page read in ${SystemClock.elapsedRealtime() - began} ms, ${it?.elements?.size} elements") }
        },
        scope = {
            val (allowed, hidden) = apps.launchableApps().partition { AssistantAppPolicy.verdict(it.packageName, it.label) == tr.yasliasistan.core.risk.AppVerdict.ALLOWED }
            // Parts of Settings without a launcher icon are read too; dropped, the model got an empty page there.
            val packages = allowed.mapTo(HashSet()) { it.packageName } + AppPolicy.SETTINGS_PARTS.filter(AssistantAppPolicy::allows)
            // The names of these apps go along as a list anyway; on a page that lists apps they are no secret either.
            val names = allowed.mapTo(HashSet()) { it.label.trim() }
            ScreenScope(allowedPackages = packages, hiddenAppNames = hidden.map { it.label }, alsoAllowed = AssistantAppPolicy::allows, makers = { pkg, text -> text.trim() in names || appWords.has(pkg, text) })
        },
        installedApps = apps::launchableApps,
        front = ::appInFront,
        device = tr.yasliasistan.app.device.PhoneInfo.current().describe(),
        notes = tr.yasliasistan.core.llm.PlanNotes(tr.yasliasistan.app.device.GuideMemory.planNotes),
        executor = PlanExecutor { steps, budget ->
            // The help ends with the choosing: what is done with the photos (and asked about) is the waiting task's business.
            if (choosingPhotos && !tr.yasliasistan.app.device.PhotoPick.waiting) TaskOutcome.Stopped(0)
            else screenActions?.planExecutor?.run(steps, budget) ?: TaskOutcome.Stopped(0)
        },
        confirmer = StepConfirmer { request -> stepConfirmer?.confirm(request) ?: false },
        talk = talk,
        pause = SystemClock::sleep,
    )

    /**
     * G-42 (FG-39): "sen yap" said during a Settings guide: the same goal in "Sen yap" mode (an existing
     * Low-risk action); the task runner takes only the steps the user had not done yet.
     */
    private fun guideHandover(command: Command): Decision? {
        if (GuideCommands.match(command.raw) != GuideCommand.DO_IT) return null
        val screen = tr.yasliasistan.app.device.GuideTask.handoverScreen
            ?: return tr.yasliasistan.app.device.GuideTask.takeHandoverAction()?.let { job ->
                Decision.Act(
                    job,
                    certain = true,
                    readback = getString(tr.yasliasistan.app.R.string.guide_handover_readback),
                    announcement = getString(tr.yasliasistan.app.R.string.guide_handover_announcement),
                )
            }
        return Decision.Act(
            Action.OpenSystemScreen(screen, raise = null, guide = false),
            certain = true,
            readback = getString(tr.yasliasistan.app.R.string.guide_handover_readback),
            announcement = getString(tr.yasliasistan.app.R.string.guide_handover_announcement),
        )
    }

    /** G-38: a confirmed plan runs on the "assistant-act" thread; [done] gets the sentence to say. */
    private fun runPlan(plan: Action.RunPlan, done: (tr.yasliasistan.app.session.DeviceResult) -> Unit): Boolean {
        val layer = planLayer ?: return false
        val runner = screenActions ?: return false
        runner.runPlan(work = { layer.run(plan) }, stopped = CloudResourceTexts(this)::planStopped) {
            done(tr.yasliasistan.app.session.DeviceResult.Done(it, back = layer.returnsAfterRun))
        }
        return true
    }

    /** A job of our own is stuck on the way: the cloud (or the note of an earlier time) takes it to [goal]. */
    private fun findWay(goal: String, done: () -> Unit) {
        val layer = planLayer ?: return done()
        val runner = screenActions ?: return done()
        val command = Command(goal)
        worker?.run(
            work = { runCatching { layer.local(command) ?: layer.plan(command) }.getOrNull() },
            deliver = { d ->
                val plan = (d as? Decision.Act)?.action as? Action.RunPlan
                if (plan == null) done() else runner.runPlan(work = { layer.run(plan) }, stopped = { "" }) { done() }
            },
        ) ?: done()
    }

    /** A plan runs only to help with choosing photos. */
    @Volatile
    private var choosingPhotos = false

    /** "En üsttekini seç" while the photos are chosen: the cloud does that one thing on the page in front. */
    private fun helpWithPhotos(words: String) {
        val layer = planLayer ?: return
        val runner = screenActions ?: return
        worker?.run(
            work = { runCatching { layer.plan(Command("Göndermek için fotoğraf seçme sayfasındayım. $words. Seçim bitince Bitti ya da Ekle düğmesine dokun.")) }.getOrNull() },
            deliver = { d ->
                val plan = (d as? Decision.Act)?.action as? Action.RunPlan
                if (plan != null && tr.yasliasistan.app.device.PhotoPick.waiting) runner.runPlan(work = {
                    choosingPhotos = true
                    try { layer.run(plan) } finally { choosingPhotos = false }
                }, stopped = { "" }) {
                    if (tr.yasliasistan.app.device.PhotoPick.waiting && it.isNotEmpty()) AssistantVoice.sayNow(it)
                }
            },
        )
    }

    /** The app in the big window; the launcher counts too. */
    private fun appInFront(): String? = runCatching {
        val apps = windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
        (apps.firstOrNull { it.isActive } ?: apps.firstOrNull { it.isFocused } ?: apps.maxByOrNull { it.layer })?.root?.packageName?.toString()
    }.getOrNull()

    private val launcherPackage: String? by lazy {
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    private val music by lazy { tr.yasliasistan.app.voice.MusicQuieter(this) }

    private inner class Ports(
        private val apps: CachedAppsSource,
        private val contacts: AndroidContactAccess,
        private val worker: WorkerThread,
    ) : SessionPorts {
        override fun render(state: OverlayState) {
            // "Liva" works again as soon as the last word is said, not when the panel closes.
            // During a lesson it stays open over our voice too: "dur" must work there.
            if (state.phase == tr.yasliasistan.app.overlay.Phase.THINKING) wake?.wordsHeard()
            wake?.assistantBusy = state.stopVisible || state.cloudBusy || (AssistantVoice.busy && !lessonRunning)
            if (state.stopVisible) AssistantVoice.keepAwake()
            overlay?.render(state)
        }

        override fun launch(app: InstalledApp): Boolean = launchApp(app).also { appWords.prepare(listOf(app.packageName)) }

        override fun openTyping() = startOwnActivity(TypeCommandActivity::class.java)

        override fun openVoiceSetup() = startOwnActivity(ListenSetupActivity::class.java)

        // G-37: the address book (names only, in memory) is warmed too while the user talks.
        override fun slowDown() = AssistantVoice.setRate(SpeechRate.SLOW)

        override fun stopScreenActions() {
            tr.yasliasistan.app.device.PhotoPick.forget()
            screenActions?.stop()
            planLayer?.giveUp()
            AppCloud.giveUp()
        }

        override fun retellSteps() {
            screenActions?.retell()
        }

        override fun steer(text: String, working: Boolean): String? {
            if (working) {
                if (tr.yasliasistan.app.device.PhotoPick.waiting && tr.yasliasistan.core.dialog.VoiceCommands.match(text) == null) {
                    when {
                        tr.yasliasistan.core.dialog.ConfirmationParser.parse(text) == tr.yasliasistan.core.dialog.ConfirmationParser.Answer.NO -> {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                            tr.yasliasistan.app.device.PhotoPick.deliver(emptyList())
                        }
                        !tr.yasliasistan.app.device.PhotoPick.onHeard(text) -> helpWithPhotos(text)
                    }
                    return ""
                }
                // FG-39: "ben yapayım" during "Sen yap": the task stops and the rest is shown as a guide.
                if (planLayer?.busy != true && GuideCommands.match(text) == GuideCommand.SELF && screenActions?.switchToGuide() == true) {
                    SafeLog.event(TAG, "switch to guide")
                }
                return null
            }
            return tr.yasliasistan.app.device.GuideTask.onHeard(this@AssistantAccessibilityService, text)
        }

        override fun hint(text: String): Boolean = planLayer?.hear(text) == true

        override fun frontApp(): String? = appInFront()

        override fun bringBack(app: String) {
            if (appInFront() == app) return
            SafeLog.event(TAG, "back to where the user was")
            val back = if (app == launcherPackage) null else packageManager.getLaunchIntentForPackage(app)
            // The launcher intent brings an open app to the front as it was left; nothing is started anew.
            if (back == null || runCatching { startActivity(back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) performGlobalAction(GLOBAL_ACTION_HOME)
        }

        override fun waitsForUser() = tr.yasliasistan.app.device.PhotoPick.waiting

        override fun quietMusic(on: Boolean) = music.set(on)

        override fun prefetchApps() = worker.execute {
            appWords.prepare(listOf(appInFront()))
            apps.launchableApps()
            contacts.prefetch()
        }
    }

    /** What the live talk shows and hears of the phone. */
    private inner class BrainHost : tr.yasliasistan.app.brain.Brain.Host {
        private val ears = tr.yasliasistan.app.voice.Headphones(this@AssistantAccessibilityService)
        private val audio = getSystemService(android.media.AudioManager::class.java)

        override fun render(state: OverlayState) {
            if (state.heard?.isNotEmpty() == true) wake?.wordsHeard()
            wake?.assistantBusy = state.stopVisible
            overlay?.render(state)
        }
        override fun quietMusic(on: Boolean) = music.set(on)
        override fun musicPlays() = audio?.isMusicActive == true
        override fun headphones() = ears.connected()
        override fun launch(app: InstalledApp) = launchApp(app)
        override fun fallBack(sound: ShortArray) {
            tr.yasliasistan.speech.whisper.CallTail.offer(sound, SystemClock.elapsedRealtime())
            session?.onBubbleTapped()
        }
    }

    private fun startOwnActivity(type: Class<*>) {
        startActivity(
            Intent(this, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    override fun onBubbleTapped() {
        SafeLog.event(TAG, "bubble tapped")
        brain?.let {
            if (it.active) return it.stop()
            if (session?.taskActive != true && !phoneLocked() && !lessonRunning && it.mayStart()) return it.start()
        }
        tr.yasliasistan.app.device.PhotoGuideTask.stop() // a new command ends a running guide
        // G-42: the generic guide only pauses; "yardım" / "sen yap" steer it, any other command ends it.
        tr.yasliasistan.app.device.GuideTask.pause()
        session?.onBubbleTapped()
    }

    private val lessonRunning: Boolean
        get() = tr.yasliasistan.app.device.GuideTask.active || tr.yasliasistan.app.device.PhotoGuideTask.active

    /** "Dur" said during a lesson. */
    private fun stopLesson(): Boolean {
        val running = lessonRunning
        if (running) {
            onStopPressed()
            AssistantVoice.sayNow(getString(tr.yasliasistan.app.R.string.dialog_stopped))
        }
        return running
    }

    override fun onStopPressed() {
        SafeLog.event(TAG, "stop pressed")
        if (brain?.active == true) brain?.stop()
        screenActions?.stop() // first: no further step may start (FG-23)
        tr.yasliasistan.app.device.PhotoGuideTask.stop()
        tr.yasliasistan.app.device.GuideTask.stop()
        session?.onStopPressed()
    }

    override fun onTypePressed() {
        SafeLog.event(TAG, "type pressed")
        tr.yasliasistan.app.device.GuideTask.stop() // a typed command ends a paused guide
        session?.onTypePressed()
    }

    override fun onConfirmTapped(yes: Boolean) {
        SafeLog.event(TAG, "confirm button pressed")
        // G-26: an open step question takes the answer first; otherwise it belongs to the dialog.
        val button = if (yes) ConfirmButton.YES else ConfirmButton.NO
        if (stepConfirmer?.submit(ConfirmSignal.Tapped(button)) == true) return
        session?.onConfirmTapped(yes)
    }

    override fun onTyped(text: String) {
        if (brain?.typed(text) == true) return
        if (GuideCommands.match(text) == null) tr.yasliasistan.app.device.GuideTask.stop()
        session?.onTyped(text)
    }

    override fun onSpeakRequested() = onBubbleTapped()

    override fun onTypingCancelled() {
        session?.onTypingCancelled()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onScreenChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // NFG-53: events are never read, except the user's own click while a "Ben yapayım" guide
        // runs (G-41): its place, label and id go to the guide in memory only, never logged.
        if (event == null || event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return
        if (!tr.yasliasistan.app.device.GuideTask.active) return
        val pkg = event.packageName?.toString()
        if (pkg == packageName) return // the assistant's own bubble and buttons
        val source = event.source
        val bounds = source?.let { node ->
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            tr.yasliasistan.core.screen.Bounds(r.left, r.top, r.right, r.bottom)
        }
        val label = event.contentDescription?.toString() ?: event.text?.joinToString(" ")?.takeIf { it.isNotBlank() }
        tr.yasliasistan.app.device.GuideTask.onUserTap(
            tr.yasliasistan.core.guide.UserTap(pkg, bounds, label, source?.viewIdResourceName),
        )
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        SafeLog.event(TAG, "service disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        super.onDestroy()
    }

    private fun tearDown() {
        TypedCommands.register(null)
        wake?.release()
        wake = null
        WorkerFailures.listener = null
        ScreenActions.runner = null
        ScreenActions.global = null
        ScreenActions.floating = null
        ScreenActions.pageTexts = null
        ScreenActions.front = null
        ScreenActions.onHome = null
        ScreenActions.readable = null
        ScreenActions.pageHost = null
        ScreenActions.guide = null
        ScreenActions.reader = null
        tr.yasliasistan.app.device.PhotoGuideTask.stop()
        tr.yasliasistan.app.device.GuideTask.stop()
        brain?.release()
        brain = null
        screenActions?.shutdown()
        screenActions = null
        touchTrace?.release()
        touchTrace = null
        AssistantVoice.setBeforeSpeak(null)
        session?.close()
        session = null
        tr.yasliasistan.speech.ears.WholeCommands.knows = { false }
        planLayer = null
        screenReader = null
        worker?.shutdown()
        worker = null
        contacts?.release()
        contacts = null
        voiceInput?.release()
        voiceInput = null
        writingJob?.cancel()
        writingJob = null
        bubbleJob?.cancel()
        bubbleJob = null
        pagesJob?.cancel()
        pagesJob = null
        captionJob?.cancel()
        captionJob = null
        overlay?.hide()
        overlay = null
        AccessibilityServiceStatus.set(false)
    }

    private companion object {
        const val TAG = "A11yService"
        /** A job that is still running after this is named; quicker ones only say their result. */
        const val ANNOUNCE_AFTER_MS = 1_500L
        const val WARM_UP_AFTER_MS = 2_000L
        const val CAPTION_SWITCH_WAIT_MS = 300L
    }

    /** Texts of the page in front, in reading order; fields the user types into are left out. */
    private fun pageTexts(): List<String> {
        val out = ArrayList<String>()
        var left = MAX_PAGE_NODES
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo, depth: Int) {
            if (left-- <= 0 || depth > MAX_PAGE_DEPTH || n.isPassword || n.isEditable) return
            (n.text ?: n.contentDescription)?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        rootInActiveWindow?.let { walk(it, 0) }
        return out
    }

    /** For reading aloud: written words, not the names of buttons; of a web page only the page, from what is in sight to its end. */
    private fun readable(): List<PageReading.Piece> {
        val root = rootInActiveWindow ?: return emptyList()
        var left = MAX_PAGE_NODES
        fun page(n: android.view.accessibility.AccessibilityNodeInfo, depth: Int): android.view.accessibility.AccessibilityNodeInfo? {
            if (left-- <= 0 || depth > MAX_PAGE_DEPTH) return null
            if (tr.yasliasistan.core.screen.isWebContent(n.className?.toString().orEmpty().substringAfterLast('.'))) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let { c -> page(c, depth + 1)?.let { return it } }
            return null
        }
        val out = ArrayList<PageReading.Piece>()
        val at = android.graphics.Rect()
        var parents = 0
        var letters = 0
        var begun = false
        val web = page(root, 0)
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo, parent: Int, besideText: Boolean, depth: Int) {
            if (left-- <= 0 || letters > MAX_READ || depth > MAX_PAGE_DEPTH || n.isPassword || n.isEditable) return
            val text = (n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription?.takeIf { besideText })?.toString().orEmpty()
            val seen = n.isVisibleToUser
            if (!seen && (web == null || !begun) && n.childCount == 0) return
            if (!seen && web == null) return
            val button = n.className?.toString().orEmpty().endsWith("Button") || (n.isClickable && !besideText && text.trim().count { it == ' ' } < MIN_LINK_WORDS)
            if (text.isNotBlank() && !button && (seen || begun)) {
                if (seen) begun = true
                n.getBoundsInScreen(at)
                out += PageReading.Piece(text, parent, at.top, at.bottom, n.isHeading)
                letters += text.length
                if (web != null) return
            }
            val children = (0 until n.childCount).mapNotNull(n::getChild)
            // A link among written words is a part of the sentence, not a button.
            val sentence = web != null && children.any { !it.isClickable && it.childCount == 0 && !it.text.isNullOrBlank() && !it.isHeading }
            val me = if (web == null) -1 else ++parents
            children.forEach { walk(it, if (me < 0) --parents else me, sentence && it.className?.toString()?.endsWith("Button") != true, depth + 1) }
        }
        left = MAX_PAGE_NODES
        walk(web ?: root, 0, false, 0)
        return out
    }

    /** The address bar lies outside the page itself; whichever browser it is, it shows the name of the site. */
    private fun pageHost(): String? {
        var left = MAX_BAR_NODES
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo): String? {
            if (left-- <= 0 || tr.yasliasistan.core.screen.isWebContent(n.className?.toString().orEmpty().substringAfterLast('.'))) return null
            n.text?.toString()?.let(tr.yasliasistan.core.guide.DutyPharmacies::hostOf)?.let { return it }
            for (i in 0 until n.childCount) n.getChild(i)?.let { c -> walk(c)?.let { return it } }
            return null
        }
        return rootInActiveWindow?.let(::walk)
    }
}

private const val MAX_PAGE_NODES = 4_000
private const val MAX_PAGE_DEPTH = 60
private const val MAX_READ = 20_000
private const val MAX_BAR_NODES = 200
private const val MIN_LINK_WORDS = 3
