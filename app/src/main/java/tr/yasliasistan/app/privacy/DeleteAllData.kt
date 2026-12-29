package tr.yasliasistan.app.privacy

import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.metrics.AppMetrics
import tr.yasliasistan.core.log.SafeLog

/**
 * "Tüm verilerimi sil" (KVKK data subject right, FG/NFG data rights): removes everything the app
 * keeps about the user on this phone in one step:
 * - the measurement log (only numbers and codes, 30 days),
 * - the masked copies of cloud requests that earlier versions kept (7 days),
 * - all consent records (every consent is withdrawn; the app asks again),
 * - the saved proxy address and access code,
 * - the user's own list of allowed apps (back to the default one),
 * - the recordings of "Sesimi tanıt" and the sounds that opened the assistant,
 * - the remembered launcher folder of WhatsApp (U-2, layout only).
 * Memory-only data (contacts, screen, conversation context) is dropped when the session ends and
 * is never written to disk, so there is nothing else to delete. Safe to call from the main thread.
 */
object DeleteAllData {
    fun run(done: () -> Unit = {}) {
        AppCloud.clearOldCopies()
        AppCloud.forgetSetup()
        // A running guide or task must not keep working with data that was just deleted.
        tr.yasliasistan.app.device.PhotoGuideTask.stop()
        tr.yasliasistan.app.device.GuideTask.stop()
        tr.yasliasistan.app.device.FolderMemory.clearAll()
        tr.yasliasistan.app.device.GuideMemory.clearAll()
        tr.yasliasistan.app.apps.AllowedApps.reset()
        tr.yasliasistan.app.wake.WakeSettings.set(false)
        tr.yasliasistan.app.wake.VoiceSamples.clear()
        tr.yasliasistan.app.wake.WakeSounds.set(false)
        AppConsents.clearAll()
        AppMetrics.store.deleteAll {
            SafeLog.event(TAG, "all local data deleted")
            done()
        }
    }

    private const val TAG = "DeleteAllData"
}
