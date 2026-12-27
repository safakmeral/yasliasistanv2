package tr.yasliasistan.app.device

import android.os.SystemClock
import tr.yasliasistan.core.decision.Restorable

/**
 * How bright, large and loud it was before the assistant began to change it ("eski haline getir"). A row of changes
 * ("biraz daha", "biraz daha") goes back to where the first one began. Memory only.
 */
internal object BeforeChange {
    private class Value(val level: Float, var touchedAt: Long)

    private val values = HashMap<Restorable, Value>()

    /** Where the last moved bar stood, as a share of its length; set by the hand that moves it. */
    @Volatile var lastBar: Float? = null

    @Synchronized
    fun note(what: Restorable, level: Float?) {
        level ?: return
        val now = SystemClock.elapsedRealtime()
        val old = values[what]
        if (old != null && now - old.touchedAt < SERIES_MS) old.touchedAt = now else values[what] = Value(level, now)
    }

    @Synchronized
    fun take(what: Restorable): Float? = values.remove(what)?.level

    private const val SERIES_MS = 30 * 60_000L
}
