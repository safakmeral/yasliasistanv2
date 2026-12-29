package tr.yasliasistan.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import tr.yasliasistan.app.R
import tr.yasliasistan.app.wake.VoiceSamples
import tr.yasliasistan.app.wake.VoiceSamples.Part
import tr.yasliasistan.app.wake.WakeSettings
import tr.yasliasistan.speech.ears.SampleMic
import tr.yasliasistan.speech.ears.WordWindow

/**
 * "Sesimi tanıt": the user says "Liva" from near, from far and with a television on, then a few other sentences. After
 * "Başla" it goes from one to the next by itself. The page makes no sound: it would be on the next recording.
 */
@Composable
fun VoiceSamplesScreen(onBack: () -> Unit) {
    val state by VoiceSamples.state.collectAsState()
    var recording by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // The "Liva" microphone waits as long as this page is in front, and comes back however it is left.
    LifecycleResumeEffect(Unit) {
        WakeSettings.held.value = true
        onPauseOrDispose {
            recording = false
            WakeSettings.held.value = false
        }
    }
    ScreenColumn {
        if (recording) Recording(state) { micFailed -> recording = false; failed = micFailed } else Overview(state, failed, { failed = false; recording = true }, onBack)
    }
}

@Composable
private fun Overview(state: VoiceSamples.State, failed: Boolean, start: () -> Unit, onBack: () -> Unit) {
    val next = state.next
    var deleting by remember { mutableStateOf(false) }
    PageTitle(stringResource(R.string.samples_title))
    if (state.count == 0) BodyText(stringResource(R.string.samples_body)) else Progress(state.count)
    if (failed) NoticeCard(Notice.ATTENTION, stringResource(R.string.samples_mic_failed))
    when {
        deleting -> {
            SectionTitle(stringResource(R.string.samples_delete_sure))
            PrimaryButton(stringResource(R.string.samples_delete_yes)) { VoiceSamples.clear(); deleting = false }
            SecondaryButton(stringResource(R.string.samples_delete_no)) { deleting = false }
            return
        }
        next == null -> NoticeCard(Notice.GOOD, stringResource(R.string.samples_done))
        else -> {
            SectionTitle(stringResource(instruction(VoiceSamples.place(next).first)))
            BodyText(stringResource(R.string.samples_normal_voice))
            PrimaryButton(stringResource(R.string.samples_start), R.drawable.ic_mic, start)
        }
    }
    if (state.last != null) SecondaryButton(stringResource(R.string.samples_redo)) { VoiceSamples.removeLast(); start() }
    if (state.count > 0) SecondaryButton(stringResource(R.string.samples_delete)) { deleting = true }
    SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
}

private fun instruction(part: Part) = when (part) {
    Part.NEAR -> R.string.samples_near
    Part.FAR -> R.string.samples_far
    Part.NOISE -> R.string.samples_noise
    Part.OTHER -> R.string.samples_other
}

private enum class Now { READY, ASK, GOOD }

/** One part from its next word to its end; [over] with true when the microphone did not work. */
@Composable
private fun Recording(state: VoiceSamples.State, over: (Boolean) -> Unit) {
    val first = remember { state.next ?: 0 }
    val part = remember { VoiceSamples.place(first).first }
    val sentence = part == Part.OTHER
    var now by remember { mutableStateOf(Now.READY) }
    var tooLoud by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(first) }
    val mic = remember {
        SampleMic({ result ->
            when (result) {
                is WordWindow.Take -> {
                    tooLoud = false
                    if (VoiceSamples.add(result.sound)) now = Now.GOOD else over(true)
                }
                WordWindow.Again.TOO_LOUD -> { tooLoud = true; now = Now.READY }
                WordWindow.Again.NO_SOUND -> over(true)
            }
        }, { over(true) })
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        mic.start()
        onDispose {
            view.keepScreenOn = false
            mic.stop()
        }
    }
    LaunchedEffect(now) {
        when (now) {
            Now.READY -> {
                // Time to walk away from the phone.
                delay(if (part == Part.FAR && !tooLoud && shown == first) WALK_MS else READY_MS)
                now = Now.ASK
            }
            Now.ASK -> mic.ask(sentence)
            Now.GOOD -> {
                delay(GOOD_MS)
                val next = VoiceSamples.state.value.next
                if (next == null || VoiceSamples.place(next).first != part) return@LaunchedEffect over(false)
                shown = next
                now = Now.READY
            }
        }
    }
    Progress(state.count)
    val colors = MaterialTheme.colorScheme
    // The one moment to speak must be seen from four steps away: only then the card is dark and the word is on it.
    val (paper, ink) = when (now) {
        Now.READY -> colors.surfaceVariant to colors.onSurfaceVariant
        Now.ASK -> colors.primary to colors.onPrimary
        Now.GOOD -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val line = when (now) {
        Now.GOOD -> R.string.samples_good
        Now.READY -> if (tooLoud) R.string.samples_too_loud else R.string.samples_ready
        Now.ASK -> if (sentence) R.string.samples_read else R.string.samples_say
    }
    Surface(color = paper, contentColor = ink, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().heightIn(min = 340.dp)) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(stringResource(line), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            val size = if (sentence) 40.sp else 88.sp
            val words = if (sentence) stringArrayResource(R.array.samples_sentences)[VoiceSamples.place(shown).second] else stringResource(R.string.samples_word)
            // A sentence may be read beforehand.
            if (sentence || now == Now.ASK) Text(words, fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
    BodyText(stringResource(R.string.samples_normal_voice))
    SecondaryButton(stringResource(R.string.samples_pause)) { over(false) }
    if (state.last != null && now != Now.ASK) SecondaryButton(stringResource(R.string.samples_redo)) {
        VoiceSamples.removeLast()
        shown = VoiceSamples.state.value.next ?: shown
        now = Now.READY
    }
}

@Composable
private fun Progress(taken: Int) {
    Text(stringResource(R.string.samples_progress, taken, VoiceSamples.ALL), style = MaterialTheme.typography.headlineLarge)
    LinearProgressIndicator(progress = { taken / VoiceSamples.ALL.toFloat() }, modifier = Modifier.fillMaxWidth().height(14.dp))
}

private const val READY_MS = 1_300L
private const val GOOD_MS = 700L
private const val WALK_MS = 7_000L
