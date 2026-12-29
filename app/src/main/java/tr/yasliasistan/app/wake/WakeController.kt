package tr.yasliasistan.app.wake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import tr.yasliasistan.app.listen.hasMicPermission
import tr.yasliasistan.core.wake.WakeConditions
import tr.yasliasistan.speech.whisper.WakeListener

/**
 * Opens and closes the "Liva" microphone by [WakeConditions]: only when the user turned it on,
 * with the screen on, enough battery, no call, and while the assistant itself is idle. Everything is
 * looked at again on each change and every few seconds (a call has no event without a permission).
 * Main thread only.
 */
class WakeController(private val context: Context, onStop: () -> Boolean = { false }, onWake: () -> Unit) {

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    /** The turn that runs was opened by "Liva", and whether anything was said in it. */
    private var called = false
    private var spoken = false
    private val listener = WakeListener(context, onStop) {
        called = true
        spoken = false
        onWake()
    }
    private val scope = MainScope()
    private var battery = 100
    private var charging = false
    private var closed = false
    private val mutableUsable = kotlinx.coroutines.flow.MutableStateFlow(true)

    /** "Liva" works on this phone now (a call, a dark screen or our own talking do not count against it). */
    val usable: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableUsable

    private val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
    private val mutableLocked = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** The lock screen is showing: nothing of the assistant is drawn over it. */
    val locked: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableLocked

    /** The assistant is listening, talking or working; its own microphone goes first. */
    var assistantBusy = false
        set(value) {
            if (field == value) return
            field = value
            // A little later when it becomes free, so the end of its own voice is not listened to.
            if (value) return update()
            if (called) listener.wasCall(spoken).also { WakeSounds.cameOf(spoken) }
            called = false
            main.postDelayed(::update, AFTER_SESSION_MS)
        }

    /** A live talk is over: its voice is silent at once, and its microphone goes on until ours is open. */
    fun talkOver() {
        assistantBusy = false
        main.post(::update)
    }

    /** Words came and are being worked on. */
    fun wordsHeard() {
        spoken = true
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) readBattery(intent)
            update()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            update()
            if (WakeSettings.on.value) main.postDelayed(this, TICK_MS)
        }
    }

    fun start() {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Protected system broadcasts only.
        context.registerReceiver(receiver, filter)?.let(::readBattery)
        scope.launch {
            combine(WakeSettings.on, WakeSettings.held) { on, held -> on to held }.collect {
                main.removeCallbacks(tick)
                tick.run()
            }
        }
    }

    fun release() {
        closed = true
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        runCatching { context.unregisterReceiver(receiver) }
        listener.release()
    }

    private fun readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) battery = level * 100 / scale
        charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    private fun update() {
        if (closed) return
        mutableLocked.value = keyguard?.isKeyguardLocked == true
        val now = WakeConditions(
            enabled = WakeSettings.on.value,
            micGranted = context.hasMicPermission(),
            modelReady = listener.modelReady,
            screenOn = power?.isInteractive ?: false,
            batteryPercent = battery,
            charging = charging,
            inCall = audio != null && audio.mode != AudioManager.MODE_NORMAL,
            assistantBusy = assistantBusy || WakeSettings.held.value,
        )
        mutableUsable.value = now.copy(screenOn = true, inCall = false, assistantBusy = false).mayListen
        if (now.mayListen) listener.start() else listener.stop()
    }

    private companion object {
        const val TICK_MS = 3_000L
        const val AFTER_SESSION_MS = 700L
    }
}
