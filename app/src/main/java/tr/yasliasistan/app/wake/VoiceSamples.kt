package tr.yasliasistan.app.wake

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tr.yasliasistan.speech.whisper.WavAudio
import java.io.File

/**
 * The recordings of "Sesimi tanıt": the user's own "Liva" for training the model that waits for it (tools/liva/sesim.py).
 * Only in the app's own folder that is never backed up; nothing sends them anywhere.
 */
object VoiceSamples {
    /** What is asked for, in this order. The names are the beginnings of the file names. */
    enum class Part(val file: String, val count: Int) { NEAR("yakin", 8), FAR("uzak", 8), NOISE("tv", 8), OTHER("baska", 6) }

    val ALL = Part.entries.sumOf { it.count }

    private var folder: File? = null
    private val mutableTaken = MutableStateFlow(0)

    /** How many there are; the next one is the first that is missing. */
    val taken: StateFlow<Int> = mutableTaken.asStateFlow()

    fun init(context: Context) {
        folder = File(context.applicationContext.noBackupFilesDir, "liva")
        mutableTaken.value = (0 until ALL).firstOrNull { file(it)?.isFile != true } ?: ALL
    }

    /** The part the [n]th recording belongs to, and its place in it. */
    fun place(n: Int): Pair<Part, Int> {
        var i = n
        for (p in Part.entries) if (i < p.count) return p to i else i -= p.count
        return Part.OTHER to Part.OTHER.count - 1
    }

    /** Keeps [sound] as the next one; false when the phone could not write it. */
    fun add(sound: ShortArray): Boolean {
        val file = file(mutableTaken.value) ?: return false
        val done = runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(WavAudio.toBytes(sound))
        }.isSuccess
        sound.fill(0)
        if (done) mutableTaken.value++ else file.delete()
        return done
    }

    fun removeLast() {
        if (mutableTaken.value == 0) return
        mutableTaken.value--
        file(mutableTaken.value)?.delete()
    }

    fun clear() {
        folder?.deleteRecursively()
        mutableTaken.value = 0
    }

    private fun file(n: Int): File? = place(n).let { (part, i) -> folder?.resolve("%s-%02d.wav".format(java.util.Locale.ROOT, part.file, i + 1)) }
}
