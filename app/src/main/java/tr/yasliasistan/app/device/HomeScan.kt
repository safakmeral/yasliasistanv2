package tr.yasliasistan.app.device

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.core.action.Point
import tr.yasliasistan.core.action.Swipe
import tr.yasliasistan.core.guide.LauncherSettle
import tr.yasliasistan.core.guide.LauncherTour
import tr.yasliasistan.core.guide.LauncherView
import tr.yasliasistan.core.log.SafeLog

/**
 * Learns where every app icon is: looks through the home pages, folders and the app list by itself
 * ([LauncherTour]) and keeps the places on the phone. Run in the first setup, and again when an icon is not
 * where it was, so the user never has to open folder after folder.
 */
internal object HomeScan {
    sealed interface State {
        data object Idle : State
        data object Running : State
        data class Finished(val apps: Int) : State
        data object Failed : State
    }

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable

    @Volatile
    var active = false
        private set

    @Volatile
    private var cancelled = false

    /** "Dur": the scan ends after the move it is in. */
    fun stop() {
        cancelled = true
    }

    private val main = Handler(Looper.getMainLooper())

    /** [onDone] on the main thread; true = the places are known now. */
    fun start(context: Context, onDone: (Boolean) -> Unit = {}): Boolean {
        val runner = ScreenActions.runner ?: return false
        if (active) return false
        active = true
        cancelled = false
        mutable.value = State.Running
        val metrics = context.applicationContext.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val started = SystemClock.elapsedRealtime()
        runner.runScan(
            work = work@{ hands, read ->
                try {
                    val tour = LauncherTour()
                    val settle = LauncherSettle(minStableMs = STILL_MS)
                    var moves = 0
                    var finished: Boolean? = null
                    while (finished == null && SystemClock.elapsedRealtime() - started < LIMIT_MS && !cancelled) {
                        val view = read()?.let { LauncherView.read(it) }
                        if (view == null || !settle.settled(view, SystemClock.elapsedRealtime())) {
                            Thread.sleep(READ_MS)
                            continue
                        }
                        val y = h * 45 / 100
                        moves++
                        val m = tour.next(view)
                        // Counts and kinds only, never a name: enough to see why a new launcher is not understood.
                        SafeLog.event(TAG, "move=${m.javaClass.simpleName} on=${view.surface} page=${view.page}/${view.pageCount} icons=${view.icons.size} folders=${view.folders.size}")
                        val ok = when (m) {
                            LauncherTour.Move.GoHome -> hands.home()
                            is LauncherTour.Move.SwipePage ->
                                hands.swipe(if (m.toRight) Swipe(Point(w * 88 / 100, y), Point(w * 12 / 100, y)) else Swipe(Point(w * 12 / 100, y), Point(w * 88 / 100, y)))
                            is LauncherTour.Move.OpenFolder -> hands.tapQuietly(m.folder)
                            LauncherTour.Move.CloseFolder -> hands.back()
                            LauncherTour.Move.OpenDrawer -> hands.swipe(Swipe(Point(w / 2, h * 72 / 100), Point(w / 2, h * 30 / 100)))
                            LauncherTour.Move.Hold -> true
                            is LauncherTour.Move.Done -> true.also { finished = true }
                            LauncherTour.Move.Abort -> true.also { finished = false }
                        }
                        if (!ok) SafeLog.event(TAG, "move refused", SafeLog.Level.WARN)
                        settle.reset()
                        if (finished == null) Thread.sleep(MOVE_MS)
                    }
                    val map = tour.result(System.currentTimeMillis())
                    SafeLog.event(TAG, "scan done=$finished apps=${map.entries.size} inFolders=${map.entries.values.count { it.inFolder }} moves=$moves ms=${SystemClock.elapsedRealtime() - started}")
                    // A scan cut short still knows more than nothing.
                    if (map.entries.isNotEmpty() && (finished == true || GuideMemory.mapIsEmpty())) GuideMemory.saveLauncherMap(map)
                    return@work if (finished == true) map.entries.size else -1
                } catch (_: InterruptedException) {
                    return@work -1 // the service is going away
                }
            },
            onDone = { count ->
                active = false
                mutable.value = if (count > 0) State.Finished(count) else State.Failed
                onDone(count > 0)
            },
        )
        return true
    }

    /** Waits for a scan on the guide's own thread. */
    fun runAndWait(context: Context): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        var ok = false
        main.post { if (!start(context) { ok = it; done.countDown() }) done.countDown() }
        done.await(LIMIT_MS + 2_000, java.util.concurrent.TimeUnit.MILLISECONDS)
        return ok
    }

    private const val TAG = "HomeScan"
    private const val READ_MS = 90L
    private const val STILL_MS = 120L
    private const val MOVE_MS = 260L
    private const val LIMIT_MS = 90_000L
}
