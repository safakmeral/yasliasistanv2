package tr.yasliasistan.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import tr.yasliasistan.app.R
import tr.yasliasistan.app.listen.MicAdvice
import tr.yasliasistan.app.privacy.ConsentCard
import tr.yasliasistan.app.setup.BatteryGuide
import tr.yasliasistan.app.setup.BatteryMenu
import tr.yasliasistan.app.setup.SetupWizard
import tr.yasliasistan.app.setup.WizardPage
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.core.consent.ConsentStatus

data class WizardState(
    val page: WizardPage,
    val mic: MicAdvice,
    val accessibilityOn: Boolean,
    val contactsGranted: Boolean,
    val cloudConsent: ConsentStatus,
    val voiceConsent: ConsentStatus,
    val voiceDecidedAt: Long?,
    val cloudDecidedAt: Long?,
    val cloudReady: Boolean,
    val batteryFree: Boolean,
    val wakeOn: Boolean,
    val memoryConsent: ConsentStatus,
    val memoryDecidedAt: Long?,
)

class WizardActions(
    val next: () -> Unit,
    val back: () -> Unit,
    val askMic: () -> Unit,
    val openAppSettings: () -> Unit,
    val openListenSetup: () -> Unit,
    val startAccessibility: () -> Unit,
    val askContacts: () -> Unit,
    val decideCloud: (Boolean) -> Unit,
    val decideVoice: (Boolean) -> Unit,
    val decideMemory: (Boolean) -> Unit,
    val askBattery: () -> Unit,
    val scanHome: () -> Unit,
    val openPrivacyDetails: () -> Unit,
    val openCloudSetup: () -> Unit,
    val speak: () -> Unit,
    val command: (String) -> Unit,
)

/** First setup (B6): one job on each page, with the page number, spoken on request. */
@Composable
fun WizardScreen(state: WizardState, actions: WizardActions) {
    // A new page starts at its top, not where the last one was scrolled to.
    key(state.page) {
        ScreenColumn {
            val number = SetupWizard.number(state.page)
            Text(
                stringResource(R.string.wizard_step, number, SetupWizard.total),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { number / SetupWizard.total.toFloat() },
                modifier = Modifier.fillMaxWidth().height(10.dp).clearAndSetSemantics {}, // the text above says it
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                drawStopIndicator = {},
            )
            when (state.page) {
                WizardPage.WELCOME -> Welcome(actions)
                WizardPage.MICROPHONE -> Microphone(state, actions)
                WizardPage.ACCESSIBILITY -> Accessibility(state, actions)
                WizardPage.BATTERY -> Battery(state, actions)
                WizardPage.WAKE -> Wake(state, actions)
                WizardPage.HOME_SCAN -> Scan(state, actions)
                WizardPage.VOICE -> Voice(actions)
                WizardPage.MEMORY -> Memory(state, actions)
                WizardPage.CONTACTS -> Contacts(state, actions)
                WizardPage.INTERNET -> Internet(state, actions)
                WizardPage.TRY -> Try(state, actions)
            }
            if (SetupWizard.back(state.page) != null) SecondaryButton(stringResource(R.string.wizard_back), onClick = actions.back)
        }
    }
}

@Composable
private fun Head(icon: Int, title: Int, vararg body: Int) {
    IconBadge(icon, size = 88)
    PageTitle(stringResource(title))
    body.forEach { BodyText(stringResource(it)) }
    ReadAloudButton(listOf(title) + body.toList())
}

/** The way on: a plain "Devam" when the job is done, otherwise a quieter "Şimdi değil". */
@Composable
private fun Onward(done: Boolean, next: () -> Unit) {
    if (done) PrimaryButton(stringResource(R.string.wizard_next), onClick = next)
    else SecondaryButton(stringResource(R.string.wizard_skip), onClick = next)
}

@Composable
private fun Welcome(actions: WizardActions) {
    Head(R.drawable.ic_mic, R.string.wizard_welcome_title, R.string.wizard_welcome_body, R.string.home_teach_body, R.string.wizard_welcome_more)
    PrimaryButton(stringResource(R.string.wizard_start), onClick = actions.next)
}

@Composable
private fun Microphone(state: WizardState, actions: WizardActions) {
    Head(R.drawable.ic_mic, R.string.wizard_mic_title, R.string.voice_mic_why, R.string.voice_setup_privacy)
    when (state.mic) {
        MicAdvice.GRANTED -> {
            NoticeCard(Notice.GOOD, stringResource(R.string.wizard_mic_ok))
            SecondaryButton(stringResource(R.string.wizard_mic_pack), onClick = actions.openListenSetup)
        }
        MicAdvice.ASK -> PrimaryButton(stringResource(R.string.voice_mic_ask), R.drawable.ic_mic, actions.askMic)
        MicAdvice.OPEN_APP_SETTINGS -> {
            BodyText(stringResource(R.string.voice_mic_denied))
            PrimaryButton(stringResource(R.string.voice_open_app_settings), onClick = actions.openAppSettings)
        }
    }
    Onward(state.mic == MicAdvice.GRANTED, actions.next)
}

@Composable
private fun Accessibility(state: WizardState, actions: WizardActions) {
    Head(R.drawable.ic_access, R.string.wizard_a11y_title, R.string.wizard_a11y_body)
    if (state.accessibilityOn) {
        NoticeCard(Notice.GOOD, stringResource(R.string.wizard_a11y_ok))
    } else {
        PrimaryButton(stringResource(R.string.wizard_a11y_button), onClick = actions.startAccessibility)
    }
    Onward(state.accessibilityOn, actions.next)
}

@Composable
private fun Battery(state: WizardState, actions: WizardActions) {
    val maker = BatteryMenu.of(android.os.Build.MANUFACTURER)
    Head(R.drawable.ic_battery, R.string.wizard_battery_title, R.string.wizard_battery_body)
    if (state.batteryFree) {
        NoticeCard(Notice.GOOD, stringResource(R.string.wizard_battery_ok))
    } else {
        PrimaryButton(stringResource(R.string.wizard_battery_button), onClick = actions.askBattery)
        // Xiaomi, Oppo and others have a second switch of their own.
        BodyText(stringResource(maker.steps))
    }
    if (maker == BatteryMenu.XIAOMI) {
        val context = LocalContext.current
        BodyText(stringResource(R.string.xiaomi_windows))
        SecondaryButton(stringResource(R.string.xiaomi_windows_open)) { BatteryGuide.openXiaomiPermissions(context) }
    }
    Onward(state.batteryFree, actions.next)
}

@Composable
private fun Wake(state: WizardState, actions: WizardActions) {
    IconBadge(R.drawable.ic_mic, size = 88)
    PageTitle(stringResource(R.string.wizard_wake_title))
    WakeSection()
    Onward(state.wakeOn, actions.next)
}

@Composable
private fun Scan(state: WizardState, actions: WizardActions) {
    Head(R.drawable.ic_apps, R.string.wizard_scan_title, R.string.wizard_scan_body)
    val scan by tr.yasliasistan.app.device.HomeScan.state.collectAsState()
    val known = (scan as? tr.yasliasistan.app.device.HomeScan.State.Finished)?.apps
    when {
        !state.accessibilityOn -> NoticeCard(Notice.ATTENTION, stringResource(R.string.home_service_off)) {
            PrimaryButton(stringResource(R.string.wizard_a11y_button), onClick = actions.startAccessibility)
        }
        known != null -> NoticeCard(Notice.GOOD, stringResource(R.string.wizard_scan_ok, known))
        else -> {
            if (scan == tr.yasliasistan.app.device.HomeScan.State.Failed) BodyText(stringResource(R.string.wizard_scan_failed))
            PrimaryButton(stringResource(R.string.wizard_scan_button), onClick = actions.scanHome)
        }
    }
    Onward(known != null, actions.next)
}

@Composable
private fun Memory(state: WizardState, actions: WizardActions) {
    IconBadge(R.drawable.ic_book, size = 88)
    PageTitle(stringResource(R.string.wizard_memory_title))
    ConsentCard(
        purpose = ConsentPurpose.RECIPE_MEMORY,
        status = state.memoryConsent,
        decidedAt = state.memoryDecidedAt,
        onAccept = { actions.decideMemory(true) },
        onRefuse = { actions.decideMemory(false) },
    )
    Onward(state.memoryConsent == ConsentStatus.GRANTED || state.memoryConsent == ConsentStatus.REFUSED, actions.next)
}

@Composable
private fun Voice(actions: WizardActions) {
    IconBadge(R.drawable.ic_speaker, size = 88)
    PageTitle(stringResource(R.string.wizard_voice_title))
    VoiceSection(showTitle = false)
    PrimaryButton(stringResource(R.string.wizard_next), onClick = actions.next)
}

@Composable
private fun Contacts(state: WizardState, actions: WizardActions) {
    Head(R.drawable.ic_person, R.string.wizard_contacts_title, R.string.contacts_permission_reason, R.string.contacts_permission_privacy, R.string.wizard_optional)
    if (state.contactsGranted) NoticeCard(Notice.GOOD, stringResource(R.string.wizard_contacts_ok))
    else PrimaryButton(stringResource(R.string.contacts_permission_allow), R.drawable.ic_person, actions.askContacts)
    Onward(state.contactsGranted, actions.next)
}

@Composable
private fun Internet(state: WizardState, actions: WizardActions) {
    IconBadge(R.drawable.ic_cloud, size = 88)
    PageTitle(stringResource(R.string.wizard_net_title))
    BodyText(stringResource(R.string.wizard_optional))
    // The same card as on the privacy page: equal buttons, nothing chosen beforehand (NFG-57).
    ConsentCard(
        purpose = ConsentPurpose.CLOUD_TRANSFER,
        status = state.cloudConsent,
        decidedAt = state.cloudDecidedAt,
        onAccept = { actions.decideCloud(true) },
        onRefuse = { actions.decideCloud(false) },
    )
    SecondaryButton(stringResource(R.string.privacy_details_button), onClick = actions.openPrivacyDetails)
    if (state.cloudConsent == ConsentStatus.GRANTED && !state.cloudReady) {
        BodyText(stringResource(R.string.wizard_net_setup_missing))
        SecondaryButton(stringResource(R.string.settings_cloud), onClick = actions.openCloudSetup)
    }
    ConsentCard(
        purpose = ConsentPurpose.VOICE_TRANSFER,
        status = state.voiceConsent,
        decidedAt = state.voiceDecidedAt,
        onAccept = { actions.decideVoice(true) },
        onRefuse = { actions.decideVoice(false) },
    )
    Onward(listOf(state.cloudConsent, state.voiceConsent).all { it == ConsentStatus.GRANTED || it == ConsentStatus.REFUSED }, actions.next)
}

@Composable
private fun Try(state: WizardState, actions: WizardActions) {
    PageTitle(stringResource(R.string.wizard_try_title))
    if (state.accessibilityOn) {
        BodyText(stringResource(R.string.wizard_try_body))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SpeakButton(actions.speak) }
        CommandGrid(HOME_EXAMPLES.take(4), actions.command)
    } else {
        NoticeCard(Notice.ATTENTION, stringResource(R.string.home_service_off)) {
            PrimaryButton(stringResource(R.string.wizard_a11y_button), onClick = actions.startAccessibility)
        }
    }
    PrimaryButton(stringResource(R.string.wizard_finish), onClick = actions.next)
}
