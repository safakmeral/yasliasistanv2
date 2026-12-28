package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import tr.yasliasistan.app.R
import tr.yasliasistan.app.contacts.ContactsPermissionActivity
import tr.yasliasistan.app.contacts.hasContactsPermission
import tr.yasliasistan.app.session.DeviceActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.clarify.PhoneEntry
import tr.yasliasistan.core.clarify.PhoneNumbers
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.AppFix
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PersonDeed
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.SystemScreen
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.core.guide.GuideRecipes
import tr.yasliasistan.core.guide.ModeSwitch
import tr.yasliasistan.core.guide.RouteGoal
import tr.yasliasistan.core.guide.RouteSource
import tr.yasliasistan.core.guide.SettingsRoutes
import tr.yasliasistan.core.guide.SliderAdjust
import tr.yasliasistan.core.llm.CloudRouteAsker
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.masking.ContactName

/**
 * Android side of the G-37 actions, all through standard intents that need no new permission
 * (NFG-68): ACTION_DIAL only fills in the number (the user presses call), ACTION_SENDTO / the
 * WhatsApp chat link only open a new message (the user sends it). The number is read from the
 * address book for the chosen person at this moment only, kept in memory and never logged.
 */
class AndroidDeviceActions(
    context: Context,
    /** G-38: runs a confirmed model plan and reports its one sentence on the main thread; null = no runner. */
    private val plans: ((Action.RunPlan, (DeviceResult) -> Unit) -> Boolean)? = null,
    /** U-4: masking for route questions (with the address book's names, like the planning layer). */
    private val masking: () -> MaskingSession = { MaskingSession() },
    /** Takes a stuck job to the named place with the cloud's help, then calls back. */
    private val findWay: (String, () -> Unit) -> Unit = { _, done -> done() },
) : DeviceActions {
    private val context = context.applicationContext
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private val daily = DailyDeviceActions(this.context)
    private val sound = SoundControl(this.context)
    private val clock = ClockTasks(this.context)
    private val switches = SwitchTask(this.context)
    private val sliders = SliderTask(this.context)
    private val press = ApprovedPressTask(this.context)
    private val store = StoreTask(this.context)
    private val things = ThingTask(this.context)
    private val usage = UsageTask { scroll(DailyAction.ScrollPage(down = true), it) }
    private val lessons = TeachTask(this.context) { CloudRouteAsker(AppCloud.client, masking) }

    override fun run(action: Action): DeviceResult = when (action) {
        is DailyAction -> daily.run(action)
        is Action.CallContact -> withNumber(action.contact) { number ->
            open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), R.string.device_dialer_opened)
        }
        is Action.MessageContact -> withNumber(action.contact) { number -> message(number, action.channel) }
        is Action.AdjustVolume -> sound.step(action)
        is Action.OpenSystemScreen ->
            if (action.guide) {
                guide(action.screen)
            } else {
                GuideTask.takeHandover() // G-42: "sen yap" during a brightness guide: the screen itself is opened
                open(Intent(Settings.ACTION_DISPLAY_SETTINGS), R.string.device_screen_opened)
            }
        is Action.OpenFix -> when (action.fix) {
            // The internet panel only shows the switches; the user turns on what is missing.
            AppFix.INTERNET -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), R.string.device_fix_internet)
            AppFix.CLOUD_CONSENT -> open(Intent(context, tr.yasliasistan.app.privacy.PrivacyActivity::class.java), R.string.device_fix_consent)
        }
        Action.RequestContactsPermission -> {
            ContactsPermissionActivity.start(context)
            DeviceResult.Done(context.getString(R.string.device_permission_opened))
        }
        is Action.OpenApp -> DeviceResult.Failed(null) // handled by SessionPorts.launch
        is Action.SendPhoto -> DeviceResult.Failed(null) // multi-step: runAsync
        is Action.RunPlan -> DeviceResult.Failed(null) // multi-step: runAsync
    }

    override fun runAsync(action: Action, done: (DeviceResult) -> Unit) {
        when (action) {
            is Action.SendPhoto -> WhatsAppPhotoTask(context).run(action, ::phoneEntries, done)
            // G-38: the layer's closing sentence ("Bitti.", "Durdum.", why it stopped) is said as the result.
            is Action.RunPlan -> if (plans?.invoke(action, done) != true) done(DeviceResult.Failed(null))
            is Action.OpenSystemScreen -> when {
                action.guide -> done(run(action))
                action.screen == SystemScreen.TEXT_SIZE -> {
                    val raise = action.raise
                    if (raise == null || GuideTask.active) textSizeForUser(action, done)
                    else sliders.textSize(raise, SettingsRoutes.goalStep(RouteGoal.TEXT_SIZE).planner as SliderAdjust, NOTCH, textLine(raise, action.steps), done, onMissing = { textSizeForUser(action, done) }, notches = action.steps)
                }
                // B2: a direction or a level was said: the bar is moved; else the page is shown as before.
                action.raise != null || action.percent != null ->
                    sliders.brightness(action.percent, action.raise ?: true, done, onMissing = { done(run(action)) }, steps = action.steps)
                else -> done(run(action))
            }
            is DailyAction.Silence -> sound.silence(action)?.let(done) ?: SoundModeTask(context, sound).run(action, done)
            is DailyAction.CancelAlarm -> clock.cancelAlarm(action, done)
            DailyAction.CancelTimer -> clock.cancelTimer(done)
            is DailyAction.Ringing -> RingingTask(context, sound).run(action, done)
            is DailyAction.ExtendTimer -> clock.extendTimer(action, daily::run, done)
            is DailyAction.MoveAlarm -> clock.moveAlarm(action, daily::run, done)
            is DailyAction.ScrollPage -> if (action.toEnd) things.toEnd(action, done) else scroll(action, done)
            is DailyAction.OpenThing -> things.run(action, done)
            is DailyAction.OpenPage -> usage.run(action, run(action), done)
            is DailyAction.ShowPhotos -> run(action).let { if (action.latest && it is DeviceResult.Done) things.newestPhoto(it, done) else if (action.album != null && it is DeviceResult.Done) things.album(action.album!!, done) else done(it) }
            is DailyAction.ReadScreen -> things.readScreen(action, done)
            is DailyAction.LookUp -> LookUpTask(context, masking) { daily.run(it) }.run(action, done)
            is DailyAction.WithPerson -> withPerson(action, done)
            is DailyAction.PressMedia -> when (action.key) {
                tr.yasliasistan.core.decision.MediaKey.PAUSE -> sound.pause(done)
                tr.yasliasistan.core.decision.MediaKey.FORWARD -> PressTask().seek(action.seconds, action.key, done) { run(action) }
                tr.yasliasistan.core.decision.MediaKey.BACK -> PressTask().seek(-action.seconds, action.key, done) { run(action) }
                tr.yasliasistan.core.decision.MediaKey.RESTART -> PressTask().seek(null, action.key, done) { run(action) }
                else -> done(run(action))
            }
            is DailyAction.OpenNth -> PressTask().nth(action, done, onMissing = { done(DeviceResult.Failed(null)) })
            is DailyAction.SetPlayer -> PressTask().player(action, done, onMissing = { done(DeviceResult.Failed(null)) })
            is DailyAction.WriteComment -> CommentTask(context, findWay).run(action, done)
            is DailyAction.Play -> PlayTask(context).run(action, done, onMissing = { done(daily.run(action)) })
            is DailyAction.Press -> PressTask().run(action, done, onMissing = { done(if (action.deed == tr.yasliasistan.core.decision.ScreenDeed.COMMENTS) DeviceResult.Failed("Burada yorum göremedim. Yorumlar kapalı olabilir.", final = true) else DeviceResult.Failed("Bu sayfada öyle bir düğme göremedim.")) })
            is DailyAction.Move -> when (action.move) {
                tr.yasliasistan.core.decision.PhoneMove.CLOSE_APPS -> PressTask().closeApps(done)
                tr.yasliasistan.core.decision.PhoneMove.PREVIOUS_APP -> PressTask().previousApp(done)
                tr.yasliasistan.core.decision.PhoneMove.CLEAR_NOTIFICATIONS -> things.clearNotifications(done)
                else -> done(run(action))
            }
            is DailyAction.StoreJob -> store.run(action, done)
            is DailyAction.RemoveApp -> done(store.remove(action))
            is DailyAction.FindPharmacy -> PharmacyTask(context, daily::run).run(action, done)
            is DailyAction.Restore -> restore(action.what, done)
            is DailyAction.Teach -> lessons.run(action, done)
            is DailyAction.SetSwitch -> switches.run(action, done)
            is DailyAction.CallNumber -> press.call(action.number, done)
            is Action.CallContact -> {
                val number = PhoneNumbers.pick(phoneEntries(action.contact))
                if (number == null) done(DeviceResult.Failed(context.getString(R.string.device_no_number)))
                else action.app?.let { press.appCall(number, action.contact.displayName, it.packageName, action.video, done) } ?: press.call(number, action.speaker, done)
            }
            is Action.MessageContact -> {
                val text = action.text
                val number = PhoneNumbers.pick(phoneEntries(action.contact))
                when {
                    number == null -> done(DeviceResult.Failed(context.getString(R.string.device_no_number)))
                    text == null -> done(run(action))
                    else -> press.message(number, action.contact.displayName, action.channel, text, done)
                }
            }
            else -> done(run(action))
        }
    }

    private fun withPerson(a: DailyAction.WithPerson, done: (DeviceResult) -> Unit) {
        val name = a.contact.displayName
        fun numberOf(c: ContactName) = PhoneNumbers.pick(phoneEntries(c))
        val number = numberOf(a.contact) ?: return done(DeviceResult.Failed(context.getString(R.string.device_no_number)))
        when (a.deed) {
            PersonDeed.SAY_NUMBER -> done(DeviceResult.Done("$name: ${PhoneNumbers.spoken(number)}"))
            PersonDeed.SHOW_CARD -> done(open(Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_URI, a.contact.id)), R.string.device_card_opened))
            PersonDeed.OPEN_CHAT, PersonDeed.VOICE_MESSAGE -> {
                val opened = message(number, a.channel ?: MessageChannel.Sms)
                done(
                    when {
                        opened !is DeviceResult.Done -> opened
                        a.deed == PersonDeed.OPEN_CHAT -> DeviceResult.Done("$name ile yazışmanız ekranda.")
                        else -> DeviceResult.Done("Sağ alttaki mikrofona parmağınızı basılı tutup konuşun. Bırakınca gider.")
                    },
                )
            }
            PersonDeed.SEND_CONTACT -> {
                val other = a.other ?: return done(DeviceResult.Failed(null))
                val passed = numberOf(other) ?: return done(DeviceResult.Failed("${other.displayName} için kayıtlı numara bulamadım."))
                press.message(number, name, a.channel ?: MessageChannel.Sms, "${other.displayName}: ${PhoneNumbers.spoken(passed)}", done)
            }
            PersonDeed.SEND_LOCATION, PersonDeed.SEND_LIVE_LOCATION -> {
                val app = (a.channel as? MessageChannel.WhatsApp)?.app ?: return done(DeviceResult.Failed(null))
                press.location(number, name, app.packageName, a.deed == PersonDeed.SEND_LIVE_LOCATION, done)
            }
        }
    }

    /** The page in front moves by most of its height. */
    private fun scroll(a: DailyAction.ScrollPage, done: (DeviceResult) -> Unit) {
        val runner = tr.yasliasistan.app.accessibility.ScreenActions.runner ?: return done(DeviceResult.Failed("Önce asistanın erişilebilirlik iznini açmanız gerekiyor."))
        val move = tr.yasliasistan.core.action.ScreenAction.Scroll(
            null, if (a.down) tr.yasliasistan.core.action.ScrollDirection.DOWN else tr.yasliasistan.core.action.ScrollDirection.UP, tr.yasliasistan.core.action.ScrollLength.LONG,
        )
        val step = tr.yasliasistan.core.action.TaskStep(tr.yasliasistan.core.action.StepPlanner.fixed(move), explore = null, name = "kaydırma", verify = false, approved = true, told = false)
        runner.runTask(listOf(step)) { outcome ->
            done(
                when (outcome) {
                    is tr.yasliasistan.core.action.TaskOutcome.Completed -> DeviceResult.Done(if (a.down) "Aşağı indim." else "Yukarı çıktım.")
                    is tr.yasliasistan.core.action.TaskOutcome.Stopped -> DeviceResult.Failed("Durdum.", final = true)
                    else -> DeviceResult.Failed(if (a.down) "Sayfa daha aşağı inmiyor." else "Sayfa daha yukarı çıkmıyor.", final = true)
                },
            )
        }
    }

    /**
     * G-41 "Ben yapayım": the Settings recipe is shown step by step from wherever the user is; the
     * assistant opens nothing and touches nothing. Starts after the spoken result so they do not overlap.
     */
    private fun guide(screen: SystemScreen): DeviceResult {
        val finalLine = context.getString(
            if (screen == SystemScreen.TEXT_SIZE) R.string.guide_final_text_size else R.string.guide_final_brightness,
        )
        if (screen == SystemScreen.TEXT_SIZE) {
            main.postDelayed({ GuideTask.start(context, finalLine, ::textSizeGuide) }, GUIDE_START_DELAY_MS)
        } else {
            main.postDelayed(
                { GuideTask.start(context, GuideRecipes.settings(screen), finalLine, key = guideKey(screen), screen = screen) },
                GUIDE_START_DELAY_MS,
            )
        }
        return DeviceResult.Done(context.getString(R.string.guide_start))
    }

    /**
     * U-4 route sources for the text size: saved recipe, else one model question (device + goal, only
     * with cloud consent), else the offline A15 route. Recipes are saved only with the recipe consent.
     */
    private fun textSizeRoutes(asker: CloudRouteAsker) = SettingsRoutes(
        PhoneInfo.current(), asker, GuideMemory.routes,
    ) { AppConsents.isGranted(ConsentPurpose.RECIPE_MEMORY) }

    /** "Ben yapayım" text size (runs on the guide thread: the route question may go to the network). */
    private fun textSizeGuide(): GuideTask.Setup {
        val asker = CloudRouteAsker(AppCloud.client, masking)
        val routes = textSizeRoutes(asker)
        val route = routes.route(RouteGoal.TEXT_SIZE)
        SafeLog.event(TAG, "text size route ${route.source} steps=${route.steps.size}") // codes only
        SafeLog.content(TAG) { "route labels: ${route.labels}" }
        val goal = RouteGoal.TEXT_SIZE
        return GuideTask.Setup(
            route.steps,
            searchWords = if (route.source == RouteSource.OFFLINE) {
                GuideRecipes::searchWord
            } else {
                { step -> if (step.inPackage == GuideRecipes.SETTINGS_PACKAGE) goal.searchWord else null }
            },
            // Last fallback; asks nothing without cloud consent or proxy (CloudRouteAsker checks first).
            stepAsker = { screen -> asker.next(goal, screen) },
            onGoal = { taken -> if (taken != null) routes.saveSuccess(route, taken) },
            key = guideKey(SystemScreen.TEXT_SIZE),
            screen = SystemScreen.TEXT_SIZE,
        )
    }

    /**
     * U-4 "Sen yap" text size: the same route is run by the task runner (each label checked on the
     * live screen, risk gate, step checks) up to the page of the size bar; the user moves the bar.
     * If the route does not get there, the display settings are opened as before.
     */
    private fun textSizeForUser(action: Action.OpenSystemScreen, done: (DeviceResult) -> Unit) {
        val handed = GuideTask.takeHandover() // G-42 (FG-39): "sen yap" during the guide: only the steps left
        val runner = ScreenActions.runner ?: return done(run(action))
        Thread({
            val asker = CloudRouteAsker(AppCloud.client, masking)
            val routes = textSizeRoutes(asker)
            val route = try {
                routes.route(RouteGoal.TEXT_SIZE)
            } catch (e: RuntimeException) {
                null
            }
            if (route == null) {
                main.post { done(run(action)) }
                return@Thread
            }
            SafeLog.event(TAG, "text size task route ${route.source}")
            SafeLog.content(TAG) { "task route labels: ${route.labels}" }
            val goal = SettingsRoutes.goalStep(RouteGoal.TEXT_SIZE).planner as SliderAdjust
            val full = handed?.let { it + route.steps.filter { s -> s.planner is SliderAdjust } } ?: route.steps
            val steps = full.filter { it.planner !is SliderAdjust }
            runner.runTask(steps, switchable = true) { outcome ->
                if (runner.takeGuideSwitch()) {
                    // G-42 (FG-39): "ben yapayım": the guide shows the steps the assistant has not done yet.
                    val left = ModeSwitch.remaining(full, outcome.stepsDone)
                    val finalLine = context.getString(R.string.guide_final_text_size)
                    main.postDelayed({
                        GuideTask.start(context, left, finalLine, key = guideKey(SystemScreen.TEXT_SIZE), screen = SystemScreen.TEXT_SIZE)
                    }, GUIDE_START_DELAY_MS)
                    done(DeviceResult.Done(context.getString(R.string.guide_to_self)))
                    return@runTask
                }
                val reached = outcome is TaskOutcome.Completed && outcome.screen?.let(goal::find) != null
                when {
                    reached -> {
                        routes.saveSuccess(route, route.labels)
                        val atPage = { done(DeviceResult.Done(context.getString(R.string.device_text_size_reached))) }
                        val raise = action.raise
                        if (raise == null) {
                            atPage()
                        } else {
                            sliders.move(runner, goal, to = null, by = if (raise) NOTCH else -NOTCH, line = textLine(raise, action.steps), done = done, onMissing = atPage, times = action.steps, keep = tr.yasliasistan.core.decision.Restorable.TEXT_SIZE)
                        }
                    }
                    outcome is TaskOutcome.Stopped || outcome is TaskOutcome.Declined || outcome is TaskOutcome.Refused ||
                        outcome is TaskOutcome.HandedOver ->
                        done(outcome.message?.let { DeviceResult.Done(it) } ?: DeviceResult.Failed(null))
                    else -> done(open(Intent(Settings.ACTION_DISPLAY_SETTINGS), R.string.clarify_text_size))
                }
            }
        }, "assistant-route").start()
    }

    private fun textLine(raise: Boolean, steps: Int): String {
        val many = listOf("bir", "iki", "üç", "dört", "beş").getOrElse(steps - 1) { "$steps" }
        return if (raise) "Yazıları $many boy büyüttüm." else "Yazıları $many boy küçülttüm."
    }

    private fun restore(what: tr.yasliasistan.core.decision.Restorable, done: (DeviceResult) -> Unit) {
        if (what == tr.yasliasistan.core.decision.Restorable.SOUND) return done(sound.restore())
        val bright = what == tr.yasliasistan.core.decision.Restorable.BRIGHTNESS
        val level = BeforeChange.take(what)
            ?: return done(DeviceResult.Failed(if (bright) "Parlaklığın eski halini bilmiyorum. Yüzde kaç olsun?" else "Yazıların eski boyunu bilmiyorum. Büyüteyim mi, küçülteyim mi?", final = true))
        val missing = { done(DeviceResult.Failed(if (bright) "Parlaklığı eski haline getiremedim." else "Yazıları eski boyuna getiremedim.")) }
        if (bright) sliders.brightness(null, true, done, missing, back = level)
        else sliders.textSize(true, SettingsRoutes.goalStep(RouteGoal.TEXT_SIZE).planner as SliderAdjust, NOTCH, "Yazılar eski boyunda.", done, missing, back = level)
    }

    private fun message(number: String, channel: MessageChannel): DeviceResult = when (channel) {
        MessageChannel.Sms -> open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)), R.string.device_message_opened)
        is MessageChannel.WhatsApp -> {
            val digits = PhoneNumbers.forWhatsApp(number)
            if (digits == null) {
                DeviceResult.Failed(null)
            } else {
                val link = Uri.parse("https://api.whatsapp.com/send?phone=$digits")
                open(Intent(Intent.ACTION_VIEW, link).setPackage(channel.app.packageName), R.string.device_message_opened)
            }
        }
    }

    private inline fun withNumber(contact: ContactName, block: (String) -> DeviceResult): DeviceResult {
        val number = PhoneNumbers.pick(phoneEntries(contact)) ?: return DeviceResult.Failed(context.getString(R.string.device_no_number))
        return block(number)
    }

    private fun phoneEntries(contact: ContactName): List<PhoneEntry> {
        if (!hasContactsPermission(context)) return emptyList()
        val projection = arrayOf(Phone.NUMBER, Phone.TYPE, Phone.IS_SUPER_PRIMARY)
        return try {
            context.contentResolver.query(Phone.CONTENT_URI, projection, "${Phone.CONTACT_ID} = ?", arrayOf(contact.id), null)
                ?.use { c ->
                    val numberCol = c.getColumnIndexOrThrow(Phone.NUMBER)
                    val typeCol = c.getColumnIndexOrThrow(Phone.TYPE)
                    val primaryCol = c.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
                    buildList {
                        while (c.moveToNext()) {
                            val number = c.getString(numberCol) ?: continue
                            add(PhoneEntry(number, c.getInt(typeCol) == Phone.TYPE_MOBILE, c.getInt(primaryCol) != 0))
                        }
                    }
                } ?: emptyList()
        } catch (e: SecurityException) {
            SafeLog.event(TAG, "number read refused", SafeLog.Level.WARN)
            emptyList()
        }
    }

    private fun open(intent: Intent, doneText: Int): DeviceResult = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        DeviceResult.Done(context.getString(doneText))
    } catch (e: ActivityNotFoundException) {
        SafeLog.event(TAG, "no app for device action", SafeLog.Level.WARN)
        DeviceResult.Failed(null)
    } catch (e: SecurityException) {
        SafeLog.event(TAG, "device action not allowed", SafeLog.Level.WARN)
        DeviceResult.Failed(null)
    }

    /** G-42 (FG-35): built-in task name for the guide's detail level (no personal data). */
    private fun guideKey(screen: SystemScreen) = "settings_${screen.name.lowercase()}"

    private companion object {
        const val TAG = "DeviceAction"

        /** The first step waits for the start sentence by itself (AssistantVoice.sayStep). */
        const val GUIDE_START_DELAY_MS = 600L

        /** Smaller than one notch of any text-size bar: the bar then moves exactly one. */
        const val NOTCH = 0.01f
    }
}
