package tr.yasliasistan.app.device

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.context.NoteBook
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhoneThing
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.guide.DutyPharmacies
import tr.yasliasistan.core.guide.HelperApp
import tr.yasliasistan.core.guide.LabelTap
import tr.yasliasistan.core.guide.NewestPhoto
import tr.yasliasistan.core.guide.PageReading
import tr.yasliasistan.core.llm.PageAnswerAsker
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.text.TurkishText
import java.time.LocalDateTime
import kotlin.concurrent.thread

/** The user's own words, kept in this app's private storage: the home address, notes and the shopping list. */
internal object OwnWords : NoteBook.Store {
    private const val FILE = "assistant_own_words"
    private const val HOME = "home"
    private const val BETWEEN = "\u001E"
    @Volatile private var app: Context? = null

    fun with(context: Context): OwnWords = apply { app = context.applicationContext }
    private fun file() = app?.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun home(): String? = file()?.getString(HOME, null)
    fun rememberHome(address: String?) { file()?.edit()?.putString(HOME, address)?.apply() }

    override fun read(list: String): List<String> = file()?.getString("list_$list", null)?.split(BETWEEN)?.filter { it.isNotBlank() }.orEmpty()
    override fun write(list: String, items: List<String>) { file()?.edit()?.putString("list_$list", items.joinToString(BETWEEN))?.apply() }
}

/** Opens the phone's own app for a thing, whatever the maker calls it. */
internal class ThingTask(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val helpers = PhoneHelperApps(context)

    fun run(a: DailyAction.OpenThing, done: (DeviceResult) -> Unit) {
        val x = a.thing
        if (x == PhoneThing.SCREEN_RECORD) return screenRecord(done)
        val opened = intents(x).any(::open)
        if (!opened) return done(DeviceResult.Failed(null))
        val tab = when (x) {
            PhoneThing.STOPWATCH -> LabelTap(listOf("Kronometre", "Stopwatch"))
            PhoneThing.WORLD_CLOCK -> LabelTap(listOf("Dünya saati", "Saat", "World clock"))
            else -> return done(DeviceResult.Done(DailyTexts.thingOpen(x)))
        }
        val runner = ScreenActions.runner ?: return done(DeviceResult.Done("Saat uygulaması ekranda."))
        main.postDelayed({
            runner.runTask(listOf(TaskStep(tab, explore = null, name = "sekme", verify = false, approved = true, told = false, patienceMs = 2_500))) { outcome ->
                done(DeviceResult.Done(if (outcome is TaskOutcome.Completed) DailyTexts.thingOpen(x) else "Saat uygulaması ekranda."))
            }
        }, OPEN_MS)
    }

    private fun intents(x: PhoneThing): List<Intent> = when (x) {
        PhoneThing.RECORDER -> listOfNotNull(byLabel(Regex("ses (kayd|kayit)|kaydedici|recorder|voice memo")), Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION))
        PhoneThing.STOPWATCH, PhoneThing.WORLD_CLOCK -> listOfNotNull(helper(HelperApp.CLOCK), Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
        PhoneThing.CONTACTS -> listOfNotNull(helper(HelperApp.CONTACTS), Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
        PhoneThing.MESSAGES -> listOfNotNull(Telephony.Sms.getDefaultSmsPackage(context)?.let(::launch), helper(HelperApp.MESSAGES), byLabel(Regex("^mesaj|^messag")))
        PhoneThing.MAIL -> listOfNotNull(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL), byLabel(Regex("^gmail|outlook|e ?posta|^mail|^email")),
        )
        PhoneThing.FILES -> listOfNotNull(byLabel(Regex("^dosya|^files|my files|file manager")), Intent("android.intent.action.VIEW_DOWNLOADS"))
        PhoneThing.CALENDAR -> listOfNotNull(
            Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), byLabel(Regex("^takvim|calendar")),
        )
        PhoneThing.STORE_UPDATES -> listOfNotNull(Intent("com.google.android.finsky.VIEW_MY_DOWNLOADS").setPackage("com.android.vending"), launch("com.android.vending"), byLabel(Regex("store|market|appgallery")))
        PhoneThing.TRAFFIC -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/@?api=1&map_action=map&layer=traffic")))
        PhoneThing.MY_PLACE -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")), Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps")))
        PhoneThing.QR -> listOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        PhoneThing.SCREEN_RECORD -> listOfNotNull(byLabel(recorderName))
    }

    private val recorderName = Regex("^ekran\\w* kay\\w*|^screen record")

    /** Some phones have an app for it, the others a button in the quick panel; the recording itself is started by the user. */
    private fun screenRecord(done: (DeviceResult) -> Unit) {
        if (intents(PhoneThing.SCREEN_RECORD).any(::open)) return done(DeviceResult.Done(DailyTexts.thingOpen(PhoneThing.SCREEN_RECORD)))
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        val tile = StepPlanner { s -> s.elements.firstOrNull { it.clickable && recorderName.containsMatchIn(TurkishText.normalize(it.label.orEmpty())) }?.let { ScreenAction.Tap(tr.yasliasistan.core.action.ElementRef.of(it)) } }
        fun step(p: StepPlanner, look: ScrollDirection?, ms: Long) = TaskStep(p, explore = look, name = "Ekran kaydı", verify = false, approved = true, told = false, patienceMs = ms)
        val more = LabelTap(listOf("Genişlet", "Expand"))
        fun finish(outcome: TaskOutcome) {
            SafeLog.event("ThingTask", "screen record ${outcome::class.java.simpleName}")
            if (outcome is TaskOutcome.Completed) return done(DeviceResult.Done(DailyTexts.thingOpen(PhoneThing.SCREEN_RECORD)))
            ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_BACK)
            done(DeviceResult.Done("Bu telefonun hızlı ayarlarında ekran kaydı düğmesi yok. Oradaki Düzenle'den ekleyebilirsiniz."))
        }
        main.postDelayed({
            runner.runTask(listOf(step(tile, null, 800))) { first ->
                if (first is TaskOutcome.Completed) finish(first)
                else runner.runTask(listOf(step(more, null, 300), step(tile, ScrollDirection.RIGHT, 800))) { finish(it) }
            }
        }, OPEN_MS)
    }

    private fun helper(app: HelperApp): Intent? = helpers.find(app)?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(it.packageName, it.activityName) }
    private fun launch(pkg: String): Intent? = context.packageManager.getLaunchIntentForPackage(pkg)

    private fun byLabel(name: Regex): Intent? {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .firstOrNull { name.containsMatchIn(TurkishText.normalize(it.loadLabel(pm).toString())) }?.activityInfo
            ?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(it.packageName, it.name) }
    }

    private fun open(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /** The gallery is open; [opened] is said when its pictures cannot be told apart. */
    fun newestPhoto(opened: DeviceResult, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(opened)
        main.postDelayed({
            runner.runTask(listOf(TaskStep(NewestPhoto, explore = null, name = "Fotoğraf", verify = false, approved = true, told = false, patienceMs = 3_000))) { outcome ->
                SafeLog.event("ThingTask", "newest photo ${outcome::class.java.simpleName}")
                done(if (outcome is TaskOutcome.Completed) DeviceResult.Done("Son fotoğrafınız ekranda.") else opened)
            }
        }, OPEN_MS)
    }

    /** The gallery is open; one of its folders is looked for by the names galleries give it. */
    fun album(album: tr.yasliasistan.core.decision.PhotoAlbum, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val way = tr.yasliasistan.core.guide.AlbumWay(album)
        fun step(planner: StepPlanner, look: ScrollDirection?) = TaskStep(planner, explore = look, name = album.names.first(), verify = false, approved = true, told = false, patienceMs = 2_500)
        main.postDelayed({
            runner.runTask(listOf(step(way.page, null), step(way.folder, ScrollDirection.DOWN))) { outcome ->
                SafeLog.event("ThingTask", "album ${outcome::class.java.simpleName} steps=${outcome.stepsDone}")
                done(DeviceResult.Done(if (outcome is TaskOutcome.Completed) "${album.spoken} ekranda." else "Galeri açık ama o klasörü bulamadım. Albümlerden bakabilirsiniz."))
            }
        }, OPEN_MS)
    }

    /** All notifications the phone lets go at once. */
    fun clearNotifications(done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        val all = LabelTap(listOf("Tümünü temizle", "Hepsini temizle", "Tümünü sil", "Temizle", "Clear all", "Clear"))
        main.postDelayed({
            runner.runTask(listOf(TaskStep(all, explore = ScrollDirection.DOWN, name = "Temizle", verify = false, approved = true, told = false, patienceMs = 2_000))) { outcome ->
                if (outcome is TaskOutcome.Completed) return@runTask done(DeviceResult.Done("Bildirimleri temizledim."))
                ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_BACK)
                done(DeviceResult.Done("Temizlenecek bildirim yok."))
            }
        }, OPEN_MS)
    }

    /** Up to the top or down to the end of the page; a page without an end stops after some time. */
    fun toEnd(a: DailyAction.ScrollPage, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val move = ScreenAction.Scroll(null, if (a.down) ScrollDirection.DOWN else ScrollDirection.UP, ScrollLength.LONG)
        var before = 0
        var still = false
        // The same picture again: the end is reached (the phone also calls a swipe that moved nothing done).
        val planner = StepPlanner { s ->
            val now = s.elements.filter { it.packageName != "com.android.systemui" }.fold(1) { h, e -> 31 * h + (e.label.hashCode() xor e.bounds.top) }
            still = now == before
            before = now
            if (still) ScreenAction.Wait(1) else move
        }
        fun next(round: Int) {
            runner.runTask(listOf(TaskStep(planner, explore = null, name = "kaydırma", verify = false, approved = true, told = false))) { outcome ->
                when {
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    outcome is TaskOutcome.Completed && !still && round < MAX_SCROLLS -> next(round + 1)
                    else -> done(DeviceResult.Done(if (a.down) "Sayfanın altındasınız." else "Sayfanın başındasınız."))
                }
            }
        }
        next(1)
    }

    fun readScreen(a: DailyAction.ReadScreen, done: (DeviceResult) -> Unit) {
        fun say(text: String?, nothing: String) = done(text?.let { DeviceResult.Done(it) } ?: DeviceResult.Failed(nothing, final = true))
        if (a.more) return say(Reading.pages.more(), "Okuyacak başka bir şey kalmadı.")
        Reading.pages.close()
        if (a.notifications) {
            ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            main.postDelayed({ say(ScreenActions.readable?.invoke()?.map { it.text }?.let(PageReading::aloud), "Yeni bildiriminiz yok.") }, OPEN_MS)
            return
        }
        // A page asked for a moment ago is waited for; then it is read once it stands still.
        val until = SystemClock.elapsedRealtime() + Reading.toWait() + LOAD_MS
        var asked = false
        fun look(before: Int) {
            val pieces = ScreenActions.readable?.invoke().orEmpty()
            val lines = PageReading.worth(pieces)
            if (!asked && before >= 0 && PageReading.behindCookies(pieces, lines)) {
                asked = true
                SafeLog.event("ThingTask", "cookie question in the way")
                val go = { main.postDelayed({ look(0) }, OPEN_MS); Unit }
                return PressTask().run(DailyAction.Press(tr.yasliasistan.core.decision.ScreenDeed.REFUSE_COOKIES), { go() }, onMissing = go)
            }
            val size = lines.sumOf { it.length }
            if ((size == 0 || size != before) && SystemClock.elapsedRealtime() < until) main.postDelayed({ look(size) }, STILL_MS)
            else say(Reading.pages.begin(lines), "Bu ekranda okuyabileceğim bir yazı bulamadım.")
        }
        main.postDelayed({ look(-1) }, Reading.toWait())
    }

    private companion object {
        const val OPEN_MS = 900L
        const val MAX_SCROLLS = 14
        const val LOAD_MS = 5_000L
        const val STILL_MS = 300L
        const val NEEDS_SERVICE = "Önce asistanın erişilebilirlik iznini açmanız gerekiyor."
    }
}

/** What is being read aloud, and since when the page to be read is on its way. */
internal object Reading {
    val pages = tr.yasliasistan.core.guide.PageReader()

    @Volatile
    private var openedAt = 0L

    fun opened() {
        openedAt = SystemClock.elapsedRealtime()
        pages.close()
    }

    /** The page before it still stands there for a moment. */
    fun toWait(): Long = (openedAt + ARRIVES_MS - SystemClock.elapsedRealtime()).coerceIn(0, ARRIVES_MS)

    private const val ARRIVES_MS = 2_500L
}

/** "Dolar kaç lira": the browser shows the search, the answer is read from the page and said ([PageAnswerAsker]). */
internal class LookUpTask(private val context: Context, private val masking: () -> MaskingSession, private val search: (DailyAction.Search) -> DeviceResult) {
    private val main = Handler(Looper.getMainLooper())

    fun run(a: DailyAction.LookUp, done: (DeviceResult) -> Unit) {
        val opened = search(DailyAction.Search(SearchPlace.WEB, a.question))
        if (opened !is DeviceResult.Done || ScreenActions.pageTexts == null) return done(opened)
        main.postDelayed({ watch(a, SystemClock.elapsedRealtime() + READ_MS, 0, done) }, POLL_MS)
    }

    /** The page is read once it stands still: what is there grows while it loads. */
    private fun watch(a: DailyAction.LookUp, until: Long, before: Int, done: (DeviceResult) -> Unit) {
        val onResults = ScreenActions.pageHost?.invoke()?.let(DutyPharmacies::isSearchPage) == true
        val texts = if (onResults) ScreenActions.pageTexts?.invoke().orEmpty() else emptyList()
        val size = texts.sumOf { it.length }
        when {
            size > ENOUGH && size == before -> ask(a, texts, done)
            SystemClock.elapsedRealtime() > until -> if (size > ENOUGH) ask(a, texts, done) else done(DeviceResult.Done(ON_SCREEN))
            else -> main.postDelayed({ watch(a, until, size, done) }, POLL_MS)
        }
    }

    private fun ask(a: DailyAction.LookUp, texts: List<String>, done: (DeviceResult) -> Unit) {
        val began = SystemClock.elapsedRealtime()
        thread(name = "lookup") {
            val said = try {
                PageAnswerAsker(AppCloud.client, masking).answer(a.question, texts, LocalDateTime.now())
            } catch (e: RuntimeException) {
                SafeLog.event(TAG, "failed ${e.javaClass.simpleName}", SafeLog.Level.WARN)
                null
            }
            SafeLog.event(TAG, "answered=${said != null} in ${SystemClock.elapsedRealtime() - began} ms")
            main.post { done(DeviceResult.Done(said ?: ON_SCREEN)) }
        }
    }

    private companion object {
        const val TAG = "LookUp"
        const val POLL_MS = 450L
        const val READ_MS = 8_000L
        const val ENOUGH = 250
        const val ON_SCREEN = "Sonuçlar ekranda."
    }
}
