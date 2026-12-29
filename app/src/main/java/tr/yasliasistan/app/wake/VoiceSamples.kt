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

    /** [next]: the first one that is missing, also between others; null = all are there. [last]: taken just now. */
    data class State(val count: Int = 0, val next: Int? = 0, val last: Int? = null)

    val ALL = Part.entries.sumOf { it.count }

    private var folder: File? = null
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    fun init(context: Context) = open(File(context.applicationContext.noBackupFilesDir, "liva"))

    internal fun open(folder: File) {
        this.folder = folder
        look(last = null)
    }

    private fun look(last: Int?) {
        val there = (0 until ALL).filter { file(it)?.isFile == true }.toSet()
        mutableState.value = State(there.size, (0 until ALL).firstOrNull { it !in there }, last)
    }

    /** The part the [n]th recording belongs to, and its place in it. */
    fun place(n: Int): Pair<Part, Int> {
        var i = n
        for (p in Part.entries) if (i < p.count) return p to i else i -= p.count
        return Part.OTHER to Part.OTHER.count - 1
    }

    /** Keeps [sound] as the next one; false when the phone could not write it. */
    fun add(sound: ShortArray): Boolean {
        val at = state.value.next ?: return false
        val file = file(at) ?: return false
        val done = runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(WavAudio.toBytes(sound))
        }.isSuccess
        sound.fill(0)
        if (done) look(last = at) else file.delete()
        return done
    }

    /** The one taken just now is wanted again. */
    fun removeLast() {
        file(state.value.last ?: return)?.delete()
        look(last = null)
    }

    fun clear() {
        folder?.deleteRecursively()
        look(last = null)
    }

    private fun file(n: Int): File? = place(n).let { (part, i) -> folder?.resolve("%s-%02d.wav".format(java.util.Locale.ROOT, part.file, i + 1)) }
}
