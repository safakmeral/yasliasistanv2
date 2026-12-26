package tr.yasliasistan.app.ui

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.yasliasistan.app.BuildConfig
import tr.yasliasistan.app.R
import tr.yasliasistan.app.apps.AllowedApps
import tr.yasliasistan.app.session.PackageManagerAppsSource
import tr.yasliasistan.app.setup.BatteryGuide
import tr.yasliasistan.app.setup.BatteryMenu
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.risk.AllowedAppChoices
import tr.yasliasistan.core.risk.BankBlock

/** Pages and screens the settings list leads to. */
enum class SettingsTarget { VOICE, LISTEN, WAKE, CONTACTS, APPS, PRIVACY, CLOUD, BATTERY, SETUP }

data class SettingsState(val contactsGranted: Boolean, val cloudReady: Boolean, val batteryFree: Boolean, val wakeOn: Boolean)

/** Everything technical lives here, away from the home screen (B6). */
@Composable
fun SettingsScreen(state: SettingsState, open: (SettingsTarget) -> Unit, onBack: () -> Unit) {
    ScreenColumn(gap = Arrangement.spacedBy(LIST_GAP)) {
        PageTitle(stringResource(R.string.settings_title))
        SectionTitle(stringResource(R.string.settings_group_voice))
        Row(R.drawable.ic_speaker, R.string.settings_voice, R.string.settings_voice_hint) { open(SettingsTarget.VOICE) }
        Row(R.drawable.ic_mic, R.string.settings_listen, R.string.settings_listen_hint) { open(SettingsTarget.LISTEN) }
        Row(R.drawable.ic_mic, R.string.settings_wake, if (state.wakeOn) R.string.settings_state_on else R.string.settings_state_off) { open(SettingsTarget.WAKE) }
        SectionTitle(stringResource(R.string.settings_group_permissions))
        Row(R.drawable.ic_person, R.string.settings_contacts, if (state.contactsGranted) R.string.settings_state_on else R.string.settings_state_off) { open(SettingsTarget.CONTACTS) }
        Row(R.drawable.ic_apps, R.string.settings_apps, R.string.settings_apps_hint) { open(SettingsTarget.APPS) }
        Row(R.drawable.ic_lock, R.string.settings_privacy, R.string.settings_privacy_hint) { open(SettingsTarget.PRIVACY) }
        SectionTitle(stringResource(R.string.settings_group_other))
        Row(R.drawable.ic_cloud, R.string.settings_cloud, if (state.cloudReady) R.string.settings_state_ready else R.string.settings_state_missing) { open(SettingsTarget.CLOUD) }
        Row(R.drawable.ic_battery, R.string.settings_battery, if (state.batteryFree) R.string.settings_battery_free else R.string.settings_battery_limited) { open(SettingsTarget.BATTERY) }
        Row(R.drawable.ic_check, R.string.settings_setup, null) { open(SettingsTarget.SETUP) }
        BodyText(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

@Composable
private fun Row(icon: Int, title: Int, hint: Int?, onClick: () -> Unit) =
    NavigationRow(icon, stringResource(title), hint?.let { stringResource(it) }, onClick)

@Composable
fun VoiceSettingsScreen(onBack: () -> Unit) {
    ScreenColumn {
        PageTitle(stringResource(R.string.settings_voice))
        VoiceSection(showTitle = false)
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

@Composable
fun BatteryScreen(free: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val failed = stringResource(R.string.open_failed)
    ScreenColumn {
        PageTitle(stringResource(R.string.battery_title))
        BodyText(stringResource(R.string.battery_body))
        if (free) {
            NoticeCard(Notice.GOOD, stringResource(R.string.battery_ok))
        } else {
            NoticeCard(Notice.ATTENTION, stringResource(R.string.battery_limited))
            BodyText(stringResource(BatteryMenu.of(Build.MANUFACTURER).steps))
            PrimaryButton(stringResource(R.string.battery_open)) {
                if (!BatteryGuide.open(context)) Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
            }
        }
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

/** "İzinli uygulamalar": launcher apps with a switch; banks are listed but locked. */
@Composable
fun AllowedAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val removed by AllowedApps.removed.collectAsState()
    val apps by produceState(emptyList<InstalledApp>()) {
        value = withContext(Dispatchers.IO) {
            val order = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("tr"))
            PackageManagerAppsSource(context).launchableApps()
                .filter { it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .sortedWith { a, b -> order.compare(a.label, b.label) }
        }
    }
    // The order is fixed while the page is open: a row must not jump away from the finger.
    val firstOnes = remember(apps) { apps.filter { it.packageName !in removed && !BankBlock.isBlocked(it.packageName, it.label) } }
    ScreenColumn(gap = Arrangement.spacedBy(LIST_GAP)) {
        PageTitle(stringResource(R.string.apps_title))
        BodyText(stringResource(R.string.apps_body))
        SectionTitle(stringResource(R.string.apps_allowed))
        firstOnes.forEach { AppRow(it, it.packageName !in removed) }
        SectionTitle(stringResource(R.string.apps_others))
        (apps - firstOnes.toSet()).forEach { AppRow(it, it.packageName !in removed) }
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

@Composable
private fun AppRow(app: InstalledApp, on: Boolean) {
    val bank = BankBlock.isBlocked(app.packageName, app.label)
    val always = app.packageName == AllowedAppChoices.ALWAYS_ON
    val note = if (bank) stringResource(R.string.apps_bank) else if (always) stringResource(R.string.apps_always) else null
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = MinTouchHeight)
                .toggleable(value = on && !bank, enabled = !bank && !always, role = Role.Switch) { AllowedApps.set(app.packageName, it) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleMedium)
                if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            // A disabled switch looks switched off; a fixed row shows a sign instead.
            when {
                bank -> Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(32.dp))
                always -> Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(32.dp))
                else -> Switch(checked = on, onCheckedChange = null)
            }
        }
    }
}
