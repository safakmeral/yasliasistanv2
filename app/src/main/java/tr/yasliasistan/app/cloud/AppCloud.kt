package tr.yasliasistan.app.cloud

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.core.cloud.AuditCopyStore
import tr.yasliasistan.core.cloud.CloudClient
import tr.yasliasistan.core.cloud.CloudIndicator
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.speech.ears.LiveAccess
import tr.yasliasistan.speech.ears.LiveHearing
import tr.yasliasistan.speech.net.HttpGateway
import java.io.File

/**
 * The app's single cloud client (G-34), initialised in [tr.yasliasistan.app.AssistantApp.onCreate].
 * - [client]: consent gate = [AppConsents.cloudGate]; address/code from [settings]; transport over
 *   `HttpGateway`; masked audit copies in `noBackupFilesDir/cloud-audit` (7 days, V-15).
 * - [busy]: true while a request travels; the session shows it on the bubble (NFG-58).
 * Wiring the language-model layer into the decision engine is G-38's job
 * (see [tr.yasliasistan.core.llm.LanguageModelLayer], phrases: [CloudResourceTexts]).
 */
object AppCloud {

    lateinit var settings: CloudSettingsStore
        private set
    lateinit var auditCopies: AuditCopyStore
        private set
    lateinit var client: CloudClient
        private set

    private val mutableBusy = MutableStateFlow(false)
    private val main = Handler(Looper.getMainLooper())

    /** Cloud request in flight, updated on the main thread. */
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    private var giveUp: () -> Unit = {}

    /** The user said something else: whoever waits for an answer now stops waiting. */
    fun giveUp() = giveUp.invoke()

    fun init(context: Context) {
        if (::client.isInitialized) return
        val app = context.applicationContext
        settings = CloudSettingsStore(app)
        auditCopies = AuditCopyStore(File(app.noBackupFilesDir, AUDIT_DIR))
        val transport = tr.yasliasistan.core.cloud.HedgedTransport(GatewayCloudTransport(HttpGateway())).also { giveUp = it::giveUp }
        client = CloudClient(
            gate = AppConsents.cloudGate,
            config = settings,
            transport = transport,
            audit = auditCopies,
            indicator = CloudIndicator { on -> main.post { mutableBusy.value = on } },
        )
        // The user's voice goes out only with its own consent, asked before every turn; app names help the spelling.
        LiveHearing.access = {
            if (AppConsents.isGranted(ConsentPurpose.VOICE_TRANSFER)) settings.current()?.let { LiveAccess("https://${it.address.host}/v1/listen", it.accessCode.value) } else null
        }
        LiveHearing.words = { SPELLING }
        // Old copies go even if no new request is ever made (V-15).
        Thread({ auditCopies.prune() }, "cloud-audit-prune").start()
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
}
