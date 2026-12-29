package tr.yasliasistan.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import tr.yasliasistan.app.accessibility.AccessibilityServiceStatus
import tr.yasliasistan.app.accessibility.AccessibilitySetupController
import tr.yasliasistan.app.accessibility.SetupEvent
import tr.yasliasistan.app.accessibility.SetupStep
import tr.yasliasistan.app.accessibility.SystemSettingsNavigator
import tr.yasliasistan.app.cloud.AppCloud
import tr.yasliasistan.app.cloud.CloudSetupActivity
import tr.yasliasistan.app.contacts.ContactsPermissionActivity
import tr.yasliasistan.app.contacts.hasContactsPermission
import tr.yasliasistan.app.listen.ListenSetupActivity
import tr.yasliasistan.app.listen.MicAdvice
import tr.yasliasistan.app.listen.hasMicPermission
import tr.yasliasistan.app.privacy.AppConsents
import tr.yasliasistan.app.privacy.PrivacyActivity
import tr.yasliasistan.app.privacy.PrivacyDetailsScreen
import tr.yasliasistan.app.setup.BatteryGuide
import tr.yasliasistan.app.setup.MissingPart
import tr.yasliasistan.app.setup.SetupStore
import tr.yasliasistan.app.setup.SetupWizard
import tr.yasliasistan.app.typing.TypedCommands
import tr.yasliasistan.app.ui.AccessibilityDisclosureScreen
import tr.yasliasistan.app.ui.AccessibilityWaitingScreen
import tr.yasliasistan.app.ui.AllowedAppsScreen
import tr.yasliasistan.app.ui.BatteryScreen
import tr.yasliasistan.app.ui.HomeScreen
import tr.yasliasistan.app.ui.SettingsScreen
import tr.yasliasistan.app.ui.SettingsState
import tr.yasliasistan.app.ui.SettingsTarget
import tr.yasliasistan.app.ui.TeachScreen
import tr.yasliasistan.app.ui.VoiceSettingsScreen
import tr.yasliasistan.app.ui.WizardActions
import tr.yasliasistan.app.ui.WizardScreen
import tr.yasliasistan.app.ui.WizardState
import tr.yasliasistan.app.ui.theme.AssistantTheme
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.core.consent.ConsentStatus

/** Setup wizard, home, lessons and settings (B6). */
class MainActivity : ComponentActivity() {

    private enum class Page { WIZARD, HOME, TOPICS, TEACH, SETTINGS, VOICE, WAKE, SAMPLES, APPS, BATTERY, NOTICE }

    /** What the system says about our permissions; read again on every return to the app. */
    private data class Granted(val mic: MicAdvice, val contacts: Boolean, val cloudReady: Boolean, val batteryFree: Boolean, val ringer: Boolean)

    private val navigator by lazy { SystemSettingsNavigator(this) }
    private val setup by lazy { SetupStore(this) }
    private lateinit var controller: AccessibilitySetupController
    private val step = mutableStateOf(SetupStep.INTRO)
    private val page = mutableStateOf(Page.HOME)
    private val wizardPage by lazy { mutableStateOf(setup.page) }
    private val granted by lazy { mutableStateOf(readGranted()) }
    private var askedForMic = false

    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        askedForMic = true
        granted.value = readGranted()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val restored = savedInstanceState?.getString(KEY_STEP)
            ?.let { name -> SetupStep.entries.firstOrNull { it.name == name } }
            ?: SetupStep.INTRO
        askedForMic = savedInstanceState?.getBoolean(KEY_ASKED_MIC) ?: false
        page.value = savedInstanceState?.getString(KEY_PAGE)?.let { name -> Page.entries.firstOrNull { it.name == name } }
            ?: if (setup.done) Page.HOME else Page.WIZARD
        controller = AccessibilitySetupController(navigator, restored)
        step.value = restored

        enableEdgeToEdge()
        setContent { AssistantTheme { Content() } }
    }

    override fun onResume() {
        super.onResume()
        granted.value = readGranted()
    }

    @Composable
    private fun Content() {
        val connected = steadyConnected()
        val current by step
        LaunchedEffect(connected, current) {
            // The permission was switched on: back to where the user came from.
            if (connected && current != SetupStep.INTRO) send(SetupEvent.DECLINE)
        }
        when {
            !connected && current == SetupStep.DISCLOSURE -> {
                BackHandler { send(SetupEvent.DECLINE) }
                AccessibilityDisclosureScreen(
                    onAccept = { send(SetupEvent.ACCEPT) },
                    onDecline = { send(SetupEvent.DECLINE) },
                )
            }
            !connected && current == SetupStep.WAITING_FOR_USER -> {
                BackHandler { send(SetupEvent.DECLINE) }
                AccessibilityWaitingScreen(
                    onOpenSettingsAgain = { send(SetupEvent.OPEN_SETTINGS_AGAIN) },
                    onOpenAppInfo = navigator::openAppInfo,
                    onCancel = { send(SetupEvent.DECLINE) },
                )
            }
            else -> CurrentPage(connected)
        }
    }

    /**
     * Android unbinds the service for a moment now and then; the page would jump under the user's
     * finger. "Off" is shown only when it lasts.
     */
    @Composable
    private fun steadyConnected(): Boolean {
        val now by AccessibilityServiceStatus.connected.collectAsState()
        var shown by remember { mutableStateOf(now) }
        LaunchedEffect(now) {
            if (!now) delay(OFF_AFTER_MS)
            shown = now
        }
        return shown || now
    }

    @Composable
    private fun CurrentPage(connected: Boolean) {
        val has by granted
        when (page.value) {
            Page.WIZARD -> Wizard(connected, has)
            Page.HOME -> {
                val consents by AppConsents.status.collectAsState()
                val cloud = consents[ConsentPurpose.CLOUD_TRANSFER] ?: ConsentStatus.NOT_ASKED
                HomeScreen(
                missing = MissingPart.of(connected, has.mic == MicAdvice.GRANTED),
                onSpeak = ::speak,
                onCommand = ::command,
                onFix = ::fix,
                onTopics = { page.value = Page.TOPICS },
                onTeach = { page.value = Page.TEACH },
                onSettings = { page.value = Page.SETTINGS },
                onRinger = if (has.ringer) null else ::askRinger,
                onCloud = if (has.cloudReady && (cloud == ConsentStatus.OUTDATED || cloud == ConsentStatus.NOT_ASKED)) ({ open(PrivacyActivity::class.java) }) else null,
                )
            }
            Page.TOPICS -> {
                BackHandler { page.value = Page.HOME }
                tr.yasliasistan.app.ui.TopicsScreen(onCommand = ::command, onBack = { page.value = Page.HOME })
            }
            Page.TEACH -> {
                BackHandler { page.value = Page.HOME }
                TeachScreen(onCommand = ::command, onBack = { page.value = Page.HOME })
            }
            Page.SETTINGS -> {
                BackHandler { page.value = Page.HOME }
                val wakeOn by tr.yasliasistan.app.wake.WakeSettings.on.collectAsState()
                SettingsScreen(SettingsState(has.contacts, has.cloudReady, has.batteryFree, wakeOn), ::openSetting) { page.value = Page.HOME }
            }
            Page.VOICE -> SubPage { back -> VoiceSettingsScreen(back) }
            Page.WAKE -> SubPage { back ->
                tr.yasliasistan.app.ui.WakeScreen(onTeach = { if (has.mic == MicAdvice.GRANTED) page.value = Page.SAMPLES else fix(MissingPart.MICROPHONE) }, back)
            }
            Page.SAMPLES -> {
                BackHandler { page.value = Page.WAKE }
                tr.yasliasistan.app.ui.VoiceSamplesScreen { page.value = Page.WAKE }
            }
            Page.APPS -> SubPage { back -> AllowedAppsScreen(back) }
            Page.BATTERY -> SubPage { back -> BatteryScreen(has.batteryFree, back) }
            Page.NOTICE -> {
                BackHandler { page.value = Page.WIZARD }
                PrivacyDetailsScreen(onBack = { page.value = Page.WIZARD })
            }
        }
    }

    @Composable
    private fun SubPage(content: @Composable (back: () -> Unit) -> Unit) {
        val back = { page.value = Page.SETTINGS }
        BackHandler(onBack = back)
        content(back)
    }

    @Composable
    private fun Wizard(connected: Boolean, has: Granted) {
        val current = wizardPage.value
        val consents by AppConsents.status.collectAsState()
        val wakeOn by tr.yasliasistan.app.wake.WakeSettings.on.collectAsState()
        val back = { SetupWizard.back(current)?.let(::showWizardPage) ?: Unit }
        BackHandler(enabled = SetupWizard.back(current) != null, onBack = back)
        WizardScreen(
            WizardState(
                page = current,
                mic = has.mic,
                accessibilityOn = connected,
                contactsGranted = has.contacts,
                cloudConsent = consents[ConsentPurpose.CLOUD_TRANSFER] ?: ConsentStatus.NOT_ASKED,
                cloudDecidedAt = AppConsents.decidedAt(ConsentPurpose.CLOUD_TRANSFER),
                voiceConsent = consents[ConsentPurpose.VOICE_TRANSFER] ?: ConsentStatus.NOT_ASKED,
                voiceDecidedAt = AppConsents.decidedAt(ConsentPurpose.VOICE_TRANSFER),
                cloudReady = has.cloudReady,
                batteryFree = has.batteryFree,
                wakeOn = wakeOn,
                memoryConsent = consents[ConsentPurpose.RECIPE_MEMORY] ?: ConsentStatus.NOT_ASKED,
                memoryDecidedAt = AppConsents.decidedAt(ConsentPurpose.RECIPE_MEMORY),
            ),
            WizardActions(
                next = { SetupWizard.next(current)?.let(::showWizardPage) ?: finishWizard() },
                back = back,
                askMic = { micRequest.launch(Manifest.permission.RECORD_AUDIO) },
                openAppSettings = navigator::openAppInfo,
                openListenSetup = { open(ListenSetupActivity::class.java) },
                startAccessibility = { send(SetupEvent.START_SETUP) },
                askContacts = { open(ContactsPermissionActivity::class.java) },
                decideCloud = { yes ->
                    if (yes) AppConsents.grant(ConsentPurpose.CLOUD_TRANSFER) else AppConsents.refuse(ConsentPurpose.CLOUD_TRANSFER)
                },
                decideVoice = { yes ->
                    if (yes) AppConsents.grant(ConsentPurpose.VOICE_TRANSFER) else AppConsents.refuse(ConsentPurpose.VOICE_TRANSFER)
                },
                decideMemory = { yes ->
                    if (yes) AppConsents.grant(ConsentPurpose.RECIPE_MEMORY) else AppConsents.refuse(ConsentPurpose.RECIPE_MEMORY)
                },
                askBattery = { if (!BatteryGuide.ask(this)) Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show() },
                scanHome = ::scanHome,
                openPrivacyDetails = { page.value = Page.NOTICE },
                openCloudSetup = { open(CloudSetupActivity::class.java) },
                speak = ::speak,
                command = ::command,
            ),
        )
    }

    private fun showWizardPage(new: tr.yasliasistan.app.setup.WizardPage) {
        wizardPage.value = new
        setup.page = new
    }

    /** The assistant looks through the home screen and comes back to this page. */
    private fun scanHome() {
        val app = applicationContext
        tr.yasliasistan.app.device.HomeScan.start(app) {
            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
    }

    private fun finishWizard() {
        setup.done = true
        setup.page = tr.yasliasistan.app.setup.WizardPage.WELCOME
        page.value = Page.HOME
    }

    private fun openSetting(target: SettingsTarget) {
        when (target) {
            SettingsTarget.VOICE -> page.value = Page.VOICE
            SettingsTarget.WAKE -> page.value = Page.WAKE
            SettingsTarget.APPS -> page.value = Page.APPS
            SettingsTarget.BATTERY -> page.value = Page.BATTERY
            SettingsTarget.LISTEN -> open(ListenSetupActivity::class.java)
            SettingsTarget.CONTACTS -> open(ContactsPermissionActivity::class.java)
            SettingsTarget.PRIVACY -> open(PrivacyActivity::class.java)
            SettingsTarget.CLOUD -> open(CloudSetupActivity::class.java)
            SettingsTarget.SETUP -> {
                showWizardPage(tr.yasliasistan.app.setup.WizardPage.WELCOME)
                page.value = Page.WIZARD
            }
        }
    }

    private fun speak() {
        when {
            granted.value.mic != MicAdvice.GRANTED -> fix(MissingPart.MICROPHONE)
            !TypedCommands.speak() -> fix(MissingPart.ACCESSIBILITY)
        }
    }

    private fun command(text: String) {
        if (AccessibilityServiceStatus.connected.value) {
            TypedCommands.submit(text)
        } else {
            Toast.makeText(this, R.string.home_service_off, Toast.LENGTH_LONG).show()
            fix(MissingPart.ACCESSIBILITY)
        }
    }

    private fun fix(part: MissingPart) {
        when (part) {
            MissingPart.ACCESSIBILITY -> send(SetupEvent.START_SETUP)
            MissingPart.MICROPHONE -> open(ListenSetupActivity::class.java)
        }
    }

    private fun askRinger() {
        if (!tr.yasliasistan.app.device.SoundControl.askRinger(this)) Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show()
    }

    private fun open(type: Class<*>) = startActivity(Intent(this, type))

    private fun readGranted() = Granted(
        mic = MicAdvice.from(
            granted = hasMicPermission(),
            askedBefore = askedForMic,
            rationaleAllowed = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO),
        ),
        contacts = hasContactsPermission(this),
        cloudReady = AppCloud.settings.savedAddress() != null,
        batteryFree = BatteryGuide.unrestricted(this),
        ringer = tr.yasliasistan.app.device.SoundControl.ringerAllowed(this),
    )

    private fun send(event: SetupEvent) {
        step.value = controller.onEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_STEP, controller.step.name)
        outState.putString(KEY_PAGE, page.value.name)
        outState.putBoolean(KEY_ASKED_MIC, askedForMic)
    }

    private companion object {
        const val KEY_STEP = "a11y_setup_step"
        const val KEY_PAGE = "page"
        const val KEY_ASKED_MIC = "asked_for_mic"
        const val OFF_AFTER_MS = 1_500L
    }
}
