package tr.yasliasistan.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.metrics.AppMetrics
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.app.voice.AssistantVoice
import tr.yasliasistan.core.log.SafeLog

class AssistantApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Content logging (may contain personal data) is allowed only in debug builds.
        SafeLog.install(sink = LogcatSink, allowContent = BuildConfig.DEBUG)
        // G-18: content-free metric log, kept on the device for 30 days.
        AppMetrics.init(this)
        // G-30: consent records (cloud gate for G-34); everything is "no" until the user decides.
        AppConsents.init(this)
        // G-34: cloud client (off until the proxy address/code are entered and consent is given).
        AppCloud.init(this)
        // The Turkish recognizer inside the app; loaded when somebody speaks for the first time.
        tr.yasliasistan.speech.ears.SmallEar.init(this)
        tr.yasliasistan.speech.whisper.CallSpotters.create = { tr.yasliasistan.app.wake.LivaSpotter.open(this) }
        // G-08: start the voice engine now so the first sentence is not delayed by engine start-up.
        AssistantVoice.init(this)
        tr.yasliasistan.app.session.WorkerFailures.install()
        // U-2: launcher folder of WhatsApp for the guide (layout only).
        tr.yasliasistan.app.device.FolderMemory.init(this)
        tr.yasliasistan.app.device.GuideMemory.init(this)
        tr.yasliasistan.app.apps.AllowedApps.init(this)
        tr.yasliasistan.app.overlay.BubbleSettings.init(this)
        tr.yasliasistan.app.wake.WakeSettings.init(this)
        tr.yasliasistan.app.wake.VoiceSamples.init(this)
        tr.yasliasistan.app.wake.WakeSounds.init(this)
        registerActivityLifecycleCallbacks(PageWatcher)
    }

    /** Looks for a Turkish voice again after the user returns from downloading it; tells the overlay about our pages. */
    private object PageWatcher : ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            AssistantVoice.recheckIfNotReady()
            tr.yasliasistan.app.ui.OwnPages.set(true)
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = tr.yasliasistan.app.ui.OwnPages.set(false)
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private object LogcatSink : SafeLog.Sink {
        override fun write(level: SafeLog.Level, tag: String, message: String) {
            when (level) {
                SafeLog.Level.DEBUG -> Log.d(tag, message)
                SafeLog.Level.INFO -> Log.i(tag, message)
                SafeLog.Level.WARN -> Log.w(tag, message)
                SafeLog.Level.ERROR -> Log.e(tag, message)
            }
        }
    }
}
