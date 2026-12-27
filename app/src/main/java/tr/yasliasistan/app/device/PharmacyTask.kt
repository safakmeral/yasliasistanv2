package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.guide.DutyPharmacies
import tr.yasliasistan.core.guide.Pharmacy
import tr.yasliasistan.core.log.SafeLog

/** Where the user lives (a district, said by the user) and the pharmacies found last. */
internal object DutyMemory {
    private const val FILE = "assistant_place"
    private const val DISTRICT = "district"
    private const val FRESH_MS = 10 * 60_000L
    @Volatile private var found: List<String> = emptyList()
    @Volatile private var foundAt = 0L

    fun district(context: Context): String? = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(DISTRICT, null)
    fun remember(context: Context, place: String) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(DISTRICT, place).apply()

    fun keep(list: List<String>) {
        found = list
        foundAt = SystemClock.elapsedRealtime()
    }

    fun lately(): List<String> = if (SystemClock.elapsedRealtime() - foundAt < FRESH_MS) found else emptyList()
}

/**
 * Tonight's pharmacy on duty: the user's own browser opens the search for the district, the list it leads to is read
 * from the page, and the way there is opened on the map. The assistant itself asks no site for anything.
 */
internal class PharmacyTask(private val context: Context, private val map: (DailyAction.Search) -> DeviceResult) {
    private val main = Handler(Looper.getMainLooper())

    fun run(a: DailyAction.FindPharmacy, done: (DeviceResult) -> Unit) {
        if (a.remember) DutyMemory.remember(context, a.place)
        val url = "https://www.google.com/search?q=" + Uri.encode("${a.place} nöbetçi eczane")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            return done(DeviceResult.Failed("İnternet sayfasını açacak bir uygulama bulamadım.", final = true))
        }
        val runner = ScreenActions.runner ?: return done(DeviceResult.Done("Nöbetçi eczaneler ekranda."))
        main.postDelayed({ follow(a, runner, 1, done) }, OPEN_MS)
    }

    /** Opens the list a result leads to. A page still moving while it loads can swallow the tap: then once more. */
    private fun follow(a: DailyAction.FindPharmacy, runner: tr.yasliasistan.app.accessibility.ScreenActionRunner, round: Int, done: (DeviceResult) -> Unit) {
        runner.runTask(listOf(TaskStep(DutyPharmacies.ResultLink(touch = round > 1), explore = ScrollDirection.DOWN, name = "nöbetçi eczane listesi", verify = false, approved = true, told = false, patienceMs = 9_000))) { outcome ->
            SafeLog.event(TAG, "result link: $outcome round=$round")
            when (outcome) {
                is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                is TaskOutcome.Completed -> left(SystemClock.elapsedRealtime() + LEAVE_MS) { gone ->
                    when {
                        gone -> read(a, SystemClock.elapsedRealtime() + READ_MS, done)
                        round < MAX_TAPS -> follow(a, runner, round + 1, done)
                        else -> done(DeviceResult.Done(RESULTS))
                    }
                }
                else -> done(DeviceResult.Done(RESULTS))
            }
        }
    }

    /** Whether the browser has left the result page. */
    private fun left(until: Long, then: (Boolean) -> Unit) {
        val host = ScreenActions.pageHost?.invoke()
        when {
            host != null && !DutyPharmacies.isSearchPage(host) -> then(true)
            SystemClock.elapsedRealtime() > until -> then(false)
            else -> main.postDelayed({ left(until, then) }, POLL_MS)
        }
    }

    private fun read(a: DailyAction.FindPharmacy, until: Long, done: (DeviceResult) -> Unit) {
        val list = ScreenActions.pageTexts?.invoke()?.let(DutyPharmacies::read).orEmpty()
        when {
            list.isNotEmpty() -> found(a, list, done)
            SystemClock.elapsedRealtime() > until -> done(DeviceResult.Done("Nöbetçi eczane sayfası ekranda."))
            else -> main.postDelayed({ read(a, until, done) }, POLL_MS)
        }
    }

    private fun found(a: DailyAction.FindPharmacy, list: List<Pharmacy>, done: (DeviceResult) -> Unit) {
        SafeLog.event(TAG, "pharmacies on the page: ${list.size}")
        fun goal(p: Pharmacy) = listOfNotNull(p.name, p.address ?: a.place).joinToString(", ")
        DutyMemory.keep(list.map(::goal))
        val first = list.first()
        if (list.size > 1) {
            val names = list.take(MAX_SAID).joinToString(", ") { it.name }
            return done(DeviceResult.Done("${a.place} için ${list.size} nöbetçi eczane var: $names${if (list.size > MAX_SAID) " ve diğerleri" else ""}. Hangisine yol tarifi açayım?"))
        }
        val way = map(DailyAction.Search(SearchPlace.ROUTE, goal(first)))
        val where = first.address?.let { " Adresi: $it." }.orEmpty()
        done(DeviceResult.Done("${a.place} için nöbetçi: ${first.name}.$where" + if (way is DeviceResult.Done) " Yol tarifi ekranda." else ""))
    }

    private companion object {
        const val TAG = "PharmacyTask"
        const val OPEN_MS = 1_200L
        const val POLL_MS = 400L
        const val READ_MS = 10_000L
        const val LEAVE_MS = 3_500L
        const val MAX_TAPS = 3
        const val RESULTS = "Nöbetçi eczane sonuçları ekranda, üstteki bağlantıya dokunabilirsiniz."
        const val MAX_SAID = 3
    }
}
