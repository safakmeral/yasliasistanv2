package tr.yasliasistan.speech.ears

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import tr.yasliasistan.core.log.SafeLog

/**
 * The small Turkish recognizer inside the app (ufakzeka-kulak, 31.6 M parameters, Apache-2.0; run by
 * sherpa-onnx). It hears a whole piece at once and never uses the network. One worker thread; the model is
 * loaded on first use and let go when nobody needs it for a while or the phone is short of memory.
 */
object SmallEar {
    private const val TAG = "SmallEar"
    private const val RATE = 16_000
    private const val IDLE_MS = 180_000L

    /** Quieter than this there is no voice to make louder. */
    private const val MIN_PEAK = 0.004f
    private const val LEVEL = 0.8f

    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "small-ear") }
    private var recognizer: OfflineRecognizer? = null
    private var idle: ScheduledFuture<*>? = null

    @Volatile
    private var assets: AssetManager? = null

    @Volatile
    private var broken = false

    /** Somebody listens all the time ("Liva"): the model stays. */
    @Volatile
    var keep = false

    val available: Boolean get() = assets != null && !broken

    /** Called once with the application; nothing is loaded yet. */
    fun init(context: Context) {
        if (assets != null || "arm64-v8a" !in Build.SUPPORTED_ABIS) return
        assets = context.assets
        context.registerComponentCallbacks(object : ComponentCallbacks2 {
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) worker.execute(::letGo)
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Android", ReplaceWith("onTrimMemory"))
            override fun onLowMemory() = worker.execute(::letGo)
        })
    }

    /** Loads the model ahead of the first words. */
    fun warmUp() {
        if (available) worker.execute { model() }
    }

    /**
     * Recognizes [samples] (16 kHz) and wipes them. [then] comes on the worker thread, exactly once; null when
     * the model cannot run, "" when no words were heard. [wanted] is asked just before the work begins.
     */
    fun hear(samples: FloatArray, wanted: () -> Boolean = { true }, then: (String?) -> Unit) {
        if (!available) return then(null)
        worker.execute {
            val text = try {
                if (wanted()) decode(samples) else null
            } finally {
                samples.fill(0f)
            }
            then(text)
        }
    }

    /** The same, waiting for the answer; not on the main thread. */
    fun hearNow(samples: FloatArray): String? = worker.submit<String?> { decode(samples).also { samples.fill(0f) } }.get()

    private fun decode(samples: FloatArray): String? {
        val r = model() ?: return null
        val peak = samples.maxOfOrNull { abs(it) } ?: 0f
        if (peak < MIN_PEAK) return ""
        for (i in samples.indices) samples[i] = samples[i] * LEVEL / peak
        val began = SystemClock.elapsedRealtime()
        val stream = r.createStream()
        return try {
            stream.acceptWaveform(samples, RATE)
            r.decode(stream)
            r.getResult(stream).text.trim()
        } catch (e: RuntimeException) {
            SafeLog.event(TAG, "failed: ${e.javaClass.simpleName}", SafeLog.Level.WARN)
            null
        } finally {
            stream.release()
            SafeLog.event(TAG, "heard ${samples.size * 1000L / RATE} ms in ${SystemClock.elapsedRealtime() - began} ms")
        }
    }

    private fun model(): OfflineRecognizer? {
        idle?.cancel(false)
        idle = worker.schedule({ if (!keep) letGo() }, IDLE_MS, TimeUnit.MILLISECONDS)
        recognizer?.let { return it }
        if (broken) return null
        val began = SystemClock.elapsedRealtime()
        return try {
            OfflineRecognizer(
                assets,
                OfflineRecognizerConfig(
                    modelConfig = OfflineModelConfig(
                        transducer = OfflineTransducerModelConfig("kulak/encoder.int8.onnx", "kulak/decoder.int8.onnx", "kulak/joiner.int8.onnx"),
                        tokens = "kulak/tokens.txt",
                        numThreads = 2,
                        modelType = "nemo_transducer",
                    ),
                ),
            ).also {
                recognizer = it
                SafeLog.event(TAG, "model ready after ${SystemClock.elapsedRealtime() - began} ms")
            }
        } catch (e: Throwable) { // UnsatisfiedLinkError on a phone the library does not know
            broken = true
            SafeLog.event(TAG, "cannot run here: ${e.javaClass.simpleName}", SafeLog.Level.WARN)
            null
        }
    }

    private fun letGo() {
        recognizer?.release()
        recognizer = null
    }
}
