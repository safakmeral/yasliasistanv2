package tr.yasliasistan.app.session

import android.os.Handler
import android.os.Looper
import tr.yasliasistan.core.dialog.Scheduler
import tr.yasliasistan.core.log.SafeLog
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Dialog timers on the main thread (confirmation timeout, "Bakıyorum…"). */
class HandlerScheduler(private val handler: Handler = Handler(Looper.getMainLooper())) : Scheduler {
    override fun schedule(delayMs: Long, action: () -> Unit): Scheduler.Cancellable {
        val runnable = Runnable(action)
        handler.postDelayed(runnable, delayMs)
        return Scheduler.Cancellable { handler.removeCallbacks(runnable) }
    }
}

/**
 * B5: an unexpected exception on one of our worker threads does not close the app. It is logged by
 * its type only, the open job ends and the user hears one sentence ([listener], main thread).
 * Errors (out of memory) and the main thread keep the system's own handling.
 */
object WorkerFailures {
    @Volatile
    var listener: (() -> Unit)? = null

    fun install() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        val main = Handler(Looper.getMainLooper())
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            if (thread === Looper.getMainLooper().thread || e !is Exception) {
                system?.uncaughtException(thread, e)
            } else {
                SafeLog.event("Worker", "failed: ${e.javaClass.simpleName}", SafeLog.Level.ERROR)
                main.post { listener?.invoke() }
            }
        }
    }
}

/**
 * One worker thread for decision work (app list query, rules), so the main thread never waits.
 * A single thread keeps order: the app-list prefetch finishes before the first decision uses it.
 */
class WorkerThread : Background {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "assistant-decide") }
    private val looker: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "assistant-look") }
    private val main = Handler(Looper.getMainLooper())

    override fun <T> look(work: () -> T, deliver: (T) -> Unit) = looker.execute {
        val result = work()
        main.post { deliver(result) }
    }

    override fun <T> run(work: () -> T, deliver: (T) -> Unit) {
        executor.execute {
            val result = work()
            main.post { deliver(result) }
        }
    }

    fun execute(task: () -> Unit) = executor.execute(task)

    fun shutdown() {
        looker.shutdownNow()
        executor.shutdownNow()
    }
}
