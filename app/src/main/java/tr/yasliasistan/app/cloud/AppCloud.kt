package tr.yasliasistan.app.cloud

import android.content.Context
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.speech.ears.LiveAccess
import tr.yasliasistan.speech.ears.LiveHearing
import java.io.File

/** The address and access code of our proxy, and whether the user's voice may go there. */
object AppCloud {

    lateinit var settings: CloudSettingsStore
        private set
    private lateinit var oldCopies: File

    fun init(context: Context) {
        if (::settings.isInitialized) return
        val app = context.applicationContext
        settings = CloudSettingsStore(app)
        oldCopies = File(app.noBackupFilesDir, AUDIT_DIR)
        // The user's voice goes out only with its own consent, asked before every turn; app names help the spelling.
        LiveHearing.access = {
            if (AppConsents.isGranted(ConsentPurpose.VOICE_TRANSFER)) settings.current()?.let { LiveAccess("https://${it.address.host}/v1/listen", it.accessCode.value) } else null
        }
        LiveHearing.words = { SPELLING }
        // Earlier versions kept masked copies of what they sent for seven days; the last ones go when their time is over.
        Thread({ oldCopies.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEPT_MS }?.forEach { it.delete() } }, "cloud-audit-prune").start()
    }

    fun clearOldCopies() {
        if (::oldCopies.isInitialized) oldCopies.deleteRecursively()
    }

    /** "Tüm verilerimi sil": the saved proxy address and access code are removed too. */
    fun forgetSetup() {
        if (::settings.isInitialized) settings.clear()
    }

    /** Words a recognizer likes to write in another way. */
    private val SPELLING = listOf(
        "Liva", "WhatsApp", "YouTube", "YouTube Music", "Spotify", "Netflix", "Instagram", "Facebook", "Telegram", "Wi-Fi", "Bluetooth", "Chrome", "Google", "Gmail",
        "e-Nabız", "e-Devlet", "Trendyol", "feneri aç", "sesi kıs", "alarm kur", "zamanlayıcı", "duvar kâğıdı", "parlaklık", "bir tık daha", "bi gıdım daha", "sesli mesaj", "görüntülü ara",
    )

    private const val AUDIT_DIR = "cloud-audit"
    private const val KEPT_MS = 7 * 24 * 60 * 60 * 1000L
}
