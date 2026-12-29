package tr.yasliasistan.app.ui

import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.yasliasistan.app.R
import tr.yasliasistan.app.listen.ModelDownloadUi
import tr.yasliasistan.app.wake.WakeSettings
import tr.yasliasistan.speech.ears.SmallEar
import tr.yasliasistan.speech.net.HttpGateway
import tr.yasliasistan.speech.whisper.DownloadResult
import tr.yasliasistan.speech.whisper.ModelDownloader
import tr.yasliasistan.speech.whisper.WakeListener
import tr.yasliasistan.speech.whisper.WhisperModelStore
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * "Liva" (B8, experimental): what it means for the microphone is said first, then the one-time
 * model download (its size on the button), then the switch. Off until the user turns it on.
 */
@Composable
fun WakeScreen(onTeach: () -> Unit, onBack: () -> Unit) {
    ScreenColumn {
        PageTitle(stringResource(R.string.wake_title))
        WakeSection()
        val samples by tr.yasliasistan.app.wake.VoiceSamples.state.collectAsState()
        NavigationRow(
            R.drawable.ic_mic, stringResource(R.string.samples_title),
            if (samples.count == 0) stringResource(R.string.samples_hint) else stringResource(R.string.samples_progress, samples.count, tr.yasliasistan.app.wake.VoiceSamples.ALL),
            onTeach,
        )
        val bubble by tr.yasliasistan.app.overlay.BubbleSettings.on.collectAsState()
        BodyText(stringResource(R.string.bubble_setting_hint))
        SecondaryButton(stringResource(if (bubble) R.string.bubble_setting_off else R.string.bubble_setting_on)) {
            tr.yasliasistan.app.overlay.BubbleSettings.set(!bubble)
        }
        val keeping by tr.yasliasistan.app.wake.WakeSounds.on.collectAsState()
        val kept by tr.yasliasistan.app.wake.WakeSounds.count.collectAsState()
        BodyText(stringResource(R.string.wake_sounds_hint))
        SecondaryButton(if (keeping) stringResource(R.string.wake_sounds_off, kept) else stringResource(R.string.wake_sounds_on)) {
            tr.yasliasistan.app.wake.WakeSounds.set(!keeping)
        }
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

/** The same choice in the first setup and in the settings. */
@Composable
fun WakeSection() {
    val context = LocalContext.current
    val on by WakeSettings.on.collectAsState()
    val scope = rememberCoroutineScope()
    val stop = remember { AtomicBoolean(false) }
    var ready by remember { mutableStateOf(SmallEar.available || WhisperModelStore.forContext(context).find(WakeListener.MODEL.fileName) != null) }
    var download by remember { mutableStateOf<ModelDownloadUi>(ModelDownloadUi.Idle) }
    DisposableEffect(Unit) { onDispose { stop.set(true) } }

    fun fetch() {
        stop.set(false)
        download = ModelDownloadUi.Running(0, WakeListener.MODEL.bytes)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ModelDownloader(HttpGateway(), File(context.filesDir, WhisperModelStore.FOLDER)).download(
                    WakeListener.MODEL,
                    onProgress = { done, total -> scope.launch { if (download is ModelDownloadUi.Running) download = ModelDownloadUi.Running(done, total) } },
                    cancelled = stop::get,
                )
            }
            download = ModelDownloadUi.Ended(result)
            ready = result == DownloadResult.DONE
        }
    }

    val texts = listOf(R.string.wake_title, R.string.wake_body, R.string.wake_mic, R.string.wake_limits)
    texts.drop(1).forEach { BodyText(stringResource(it)) }
    ReadAloudButton(texts)
    val state = download
    when {
        ready -> {
            if (on) {
                NoticeCard(Notice.GOOD, stringResource(R.string.wake_on))
                PrimaryButton(stringResource(R.string.wake_turn_off)) { WakeSettings.set(false) }
            } else {
                PrimaryButton(stringResource(R.string.wake_turn_on), R.drawable.ic_mic) { WakeSettings.set(true) }
            }
        }
        state is ModelDownloadUi.Running -> {
            BodyText(stringResource(R.string.voice_model_downloading, state.percent))
            SecondaryButton(stringResource(R.string.voice_model_cancel)) { stop.set(true) }
        }
        else -> {
            (state as? ModelDownloadUi.Ended)?.let { ended ->
                when (ended.result) {
                    DownloadResult.NETWORK -> R.string.voice_model_failed_network
                    DownloadResult.CHECKSUM -> R.string.voice_model_failed_checksum
                    DownloadResult.NO_SPACE -> R.string.voice_model_failed_space
                    DownloadResult.DONE, DownloadResult.CANCELLED -> null
                }?.let { BodyText(stringResource(it)) }
            }
            BodyText(stringResource(R.string.wake_model_needed))
            val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
            BodyText(stringResource(if (metered) R.string.voice_model_mobile_data else R.string.voice_model_wifi_advice))
            PrimaryButton(stringResource(R.string.voice_model_download, WakeListener.MODEL.megabytes), onClick = ::fetch)
        }
    }
}
