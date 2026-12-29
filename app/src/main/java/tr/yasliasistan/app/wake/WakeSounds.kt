package tr.yasliasistan.app.wake

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tr.yasliasistan.speech.whisper.CallSounds
import tr.yasliasistan.speech.whisper.WavAudio
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Why did it open by itself? With this on (off until the user turns it on) the two seconds that opened the assistant
 * stay on the phone: when, by which ear, how sure it was, and whether anybody then spoke. Only the last ones are
 * kept ([QUIET] after which nobody spoke, those are looked for, and [SPOKEN] others to compare; about 15 MB), in the folder that is never backed up; nothing sends them anywhere, and turning it off deletes them all.
 * tools/liva/acilis.py reads them over the cable.
 */
object WakeSounds {
    private const val QUIET = 200
    private const val SPOKEN = 40
    private const val KEY = "keep_sounds"

    private var prefs: SharedPreferences? = null
    private var folder: File? = null
    private var worker: Executor = Executors.newSingleThreadExecutor { Thread(it, "wake-sounds") }
    private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT)

    /** Waits for what comes of it; worker only. */
    private var last: File? = null

    private val mutableOn = MutableStateFlow(false)
    val on: StateFlow<Boolean> = mutableOn.asStateFlow()
    private val mutableCount = MutableStateFlow(0)
    val count: StateFlow<Int> = mutableCount.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("wake", Context.MODE_PRIVATE).also { prefs = it }
        open(File(context.applicationContext.noBackupFilesDir, "acilis"), worker, p.getBoolean(KEY, false))
    }

    internal fun open(folder: File, worker: Executor, on: Boolean) {
        this.folder = folder
        this.worker = worker
        listen(on)
        worker.execute(::tidy)
    }

    fun set(on: Boolean) {
        prefs?.edit()?.putBoolean(KEY, on)?.apply()
        listen(on)
        if (!on) worker.execute {
            last = null
            folder?.deleteRecursively()
            tidy()
        }
    }

    private fun listen(on: Boolean) {
        mutableOn.value = on
        CallSounds.keep = if (on) { way, score, sound -> write("${way}_$score.wav", WavAudio.toBytes(sound)).also { sound.fill(0) } } else null
    }

    /** Opened without a call: by a touch ([way]). There is no sound to it. */
    fun opened(way: String) {
        if (mutableOn.value) write("$way.txt", ByteArray(0))
    }

    /** The turn a call opened is over; [spoken]: somebody said something in it. */
    fun cameOf(spoken: Boolean) = worker.execute {
        last?.let { it.renameTo(File(it.parentFile, "${it.nameWithoutExtension}_${if (spoken) "konusuldu" else "bos"}.${it.extension}")) }
        last = null
    }

    private fun write(name: String, bytes: ByteArray) {
        val now = Date()
        worker.execute {
            val dir = folder ?: return@execute
            if (!mutableOn.value) return@execute
            val file = File(dir, "${stamp.format(now)}_$name")
            runCatching { dir.mkdirs(); file.writeBytes(bytes) }.onSuccess { last = file }
            tidy()
        }
    }

    private fun tidy() {
        val all = folder?.listFiles().orEmpty().sortedBy(File::getName)
        val (spoken, quiet) = all.partition { it.nameWithoutExtension.endsWith("_konusuldu") }
        val left = spoken.takeLast(SPOKEN) + quiet.takeLast(QUIET)
        (all - left.toSet()).forEach(File::delete)
        mutableCount.value = left.size
    }
}
