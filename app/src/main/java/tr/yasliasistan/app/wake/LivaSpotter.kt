package tr.yasliasistan.app.wake

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import android.content.Context
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.wake.LevelKeeper
import tr.yasliasistan.speech.whisper.CallSpotter
import java.io.IOException
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.ln

/**
 * "Liva" in the running sound (28.12.2026). Every 80 ms the last piece becomes a picture of its tones, Google's small
 * speech embedding model describes the last 0.8 s of it, and our own little models say whether it was the word. All of
 * it runs on the phone; the sound is only passed through. Used by one thread (the recorder's).
 */
internal class LivaSpotter private constructor(private val env: OrtEnvironment, private val mel: OrtSession, private val embed: OrtSession, private val heads: List<Head>) : CallSpotter {
    private class Head(val session: OrtSession, val steps: Int)

    private val level = LevelKeeper()
    private val frame = FloatArray(LevelKeeper.FRAME)
    private var inFrame = 0

    private val sound = FloatArray(PIECE + BEFORE)
    private var fresh = 0

    /** The last [TONES] tone rows, oldest first, and the loudest value of the last seconds. */
    private val tones = FloatArray(TONES * BANDS)
    private var rows = 0
    private val peaks = FloatArray(PEAK_PIECES) { FLOOR }
    private var peakAt = 0

    private val longest = heads.maxOf { it.steps }
    private val described = FloatArray(longest * SIZE)
    private var known = 0
    private val shown = FloatArray(TONES * BANDS)

    /**
     * It judges the last two seconds, so a new one would be deaf that long after the microphone opens. It is given
     * a moment of a quiet room first; that costs once, later ones begin from the copy.
     */
    private var quietRoom: Pair<FloatArray, FloatArray>? = null

    override fun reset() {
        clear()
        val (t, d) = quietRoom ?: run {
            val noise = java.util.Random(7)
            val piece = ShortArray(LevelKeeper.FRAME)
            repeat(QUIET_FRAMES) {
                for (i in piece.indices) piece[i] = (noise.nextGaussian() * QUIET_NOISE).toInt().toShort()
                hear(piece, piece.size)
            }
            (tones.copyOf() to described.copyOf()).also { quietRoom = it }
        }
        clear()
        t.copyInto(tones)
        d.copyInto(described)
        rows = TONES
        known = longest
    }

    private fun clear() {
        listOf(sound, tones, described, shown, frame).forEach { it.fill(0f) }
        peaks.fill(FLOOR)
        level.reset()
        inFrame = 0
        fresh = 0
        rows = 0
        known = 0
        peakAt = 0
    }

    override fun hear(frame: ShortArray, length: Int): Float {
        var said = -1f
        for (i in 0 until length) {
            this.frame[inFrame++] = frame[i] / 32768f
            if (inFrame == LevelKeeper.FRAME) {
                inFrame = 0
                level.level(this.frame)
                said = maxOf(said, take(this.frame))
            }
        }
        return said
    }

    private fun take(ready: FloatArray): Float {
        var said = -1f
        var from = 0
        while (from < ready.size) {
            val n = minOf(PIECE - fresh, ready.size - from)
            for (i in 0 until n) sound[BEFORE + fresh + i] = ready[from + i] * 32767f
            fresh += n
            from += n
            if (fresh == PIECE) {
                said = maxOf(said, step())
                sound.copyInto(sound, 0, PIECE, PIECE + BEFORE)
                fresh = 0
            }
        }
        return said
    }

    private fun step(): Float = try {
        val new = run(mel, sound, longArrayOf(1, sound.size.toLong()))
        val count = new.size / BANDS
        tones.copyInto(tones, 0, count * BANDS)
        var peak = FLOOR
        for (i in new.indices) {
            val v = new[i] / 10f + 2f
            tones[(TONES - count) * BANDS + i] = v
            if (v > peak) peak = v
        }
        rows = minOf(rows + count, TONES)
        peaks[peakAt++ % PEAK_PIECES] = peak
        if (rows < TONES) -1f else describe()
    } catch (e: OrtException) {
        SafeLog.event(TAG, "failed: ${e.code}", SafeLog.Level.WARN)
        -1f
    }

    private fun describe(): Float {
        // In training everything 80 dB below the loudest moment was cut off.
        val low = peaks.max() - RANGE
        for (i in tones.indices) shown[i] = maxOf(tones[i], low)
        val now = run(embed, shown, longArrayOf(1, TONES.toLong(), BANDS.toLong(), 1))
        described.copyInto(described, 0, SIZE)
        now.copyInto(described, (longest - 1) * SIZE, 0, SIZE)
        known = minOf(known + 1, longest)
        if (known < longest) return -1f
        var sum = 0.0
        for (h in heads) {
            val p = run(h.session, described.copyOfRange((longest - h.steps) * SIZE, longest * SIZE), longArrayOf(1, h.steps.toLong(), SIZE.toLong()))[0].coerceIn(1e-6f, 1 - 1e-6f)
            sum += ln(p / (1.0 - p))
        }
        return (1 / (1 + exp(-sum / heads.size))).toFloat()
    }

    private fun run(session: OrtSession, input: FloatArray, shape: LongArray): FloatArray =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { x ->
            session.run(mapOf(session.inputNames.first() to x)).use { r ->
                val out = (r.get(0) as OnnxTensor).floatBuffer
                FloatArray(out.remaining()).also(out::get)
            }
        }

    override fun close() {
        clear()
        (heads.map { it.session } + mel + embed).forEach { runCatching { it.close() } }
    }

    companion object {
        private const val TAG = "LivaSpotter"
        private const val DIR = "liva"

        /** 80 ms, and what the first tone rows of it need from before. */
        private const val PIECE = 1_280
        private const val BEFORE = 480
        private const val BANDS = 32
        private const val TONES = 76
        private const val SIZE = 96
        private const val RANGE = 8f
        private const val FLOOR = -20f
        private const val PEAK_PIECES = 62

        /** 2.4 s; about as loud as the microphone's own hiss. */
        private const val QUIET_FRAMES = 80
        private const val QUIET_NOISE = 20

        fun open(context: Context): LivaSpotter? = try {
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                addConfigEntry("session.intra_op.allow_spinning", "0")
            }
            fun load(name: String) = env.createSession(context.assets.open("$DIR/$name").use { it.readBytes() }, options)
            val heads = context.assets.list(DIR).orEmpty().filter { it.startsWith("bas") }.sorted().map { name ->
                val s = load(name)
                Head(s, (s.inputInfo.values.first().info as ai.onnxruntime.TensorInfo).shape[1].toInt())
            }
            if (heads.isEmpty()) null else LivaSpotter(env, load("ton.onnx"), load("tanim.onnx"), heads).also { it.reset() }
        } catch (e: IOException) {
            SafeLog.event(TAG, "models missing", SafeLog.Level.WARN)
            null
        } catch (e: OrtException) {
            SafeLog.event(TAG, "models not opened: ${e.code}", SafeLog.Level.WARN)
            null
        } catch (e: UnsatisfiedLinkError) {
            null
        }
    }
}
