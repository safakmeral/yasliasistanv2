package tr.yasliasistan.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tr.yasliasistan.app.R
import tr.yasliasistan.app.setup.MissingPart

/** Example commands; the text on the card is the command itself. */
val HOME_EXAMPLES = listOf(
    CommandItem(R.drawable.ic_clock, R.string.example_time),
    CommandItem(R.drawable.ic_torch, R.string.example_torch),
    CommandItem(R.drawable.ic_question, R.string.example_weather),
    CommandItem(R.drawable.ic_text, R.string.example_text),
    CommandItem(R.drawable.ic_play, R.string.example_music),
    CommandItem(R.drawable.ic_bell, R.string.example_notifications),
)

/** Home (B6): one big "Konuş", what is missing, examples that run on a tap, lessons, settings. */
@Composable
fun HomeScreen(
    missing: List<MissingPart>,
    onSpeak: () -> Unit,
    onCommand: (String) -> Unit,
    onFix: (MissingPart) -> Unit,
    onTopics: () -> Unit,
    onTeach: () -> Unit,
    onSettings: () -> Unit,
    /** Null once the ringer may be switched directly. */
    onRinger: (() -> Unit)? = null,
    /** Null while the consent for the internet's help is decided (or no server is set up). */
    onCloud: (() -> Unit)? = null,
) {
    ScreenColumn {
        PageTitle(stringResource(R.string.home_question))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SpeakButton(onSpeak) }
        if (missing.isEmpty()) {
            NoticeCard(Notice.GOOD, stringResource(R.string.home_status_ready), stringResource(R.string.home_status_ready_hint))
        }
        missing.forEach { part ->
            NoticeCard(Notice.ATTENTION, stringResource(if (part == MissingPart.ACCESSIBILITY) R.string.home_missing_a11y else R.string.home_missing_mic)) {
                PrimaryButton(stringResource(R.string.home_fix)) { onFix(part) }
            }
        }
        if (missing.isEmpty() && onCloud != null) {
            NoticeCard(Notice.ATTENTION, stringResource(R.string.home_cloud_title), stringResource(R.string.home_cloud_body)) {
                PrimaryButton(stringResource(R.string.home_cloud_button), onClick = onCloud)
            }
        }
        if (missing.isEmpty() && onRinger != null) {
            NoticeCard(Notice.ATTENTION, stringResource(R.string.home_ringer_title), stringResource(R.string.home_ringer_body)) {
                SecondaryButton(stringResource(R.string.home_ringer_button), onClick = onRinger)
            }
        }
        SectionTitle(stringResource(R.string.home_examples_title))
        CommandGrid(HOME_EXAMPLES, onCommand)
        NavigationRow(R.drawable.ic_question, stringResource(R.string.home_topics_title), stringResource(R.string.home_topics_body), onTopics)
        NavigationRow(R.drawable.ic_book, stringResource(R.string.home_teach_title), stringResource(R.string.home_teach_body), onTeach)
        NavigationRow(R.drawable.ic_gear, stringResource(R.string.home_settings), onClick = onSettings)
    }
}

val LESSONS = listOf(
    CommandItem(R.drawable.ic_clock, R.string.lesson_alarm),
    CommandItem(R.drawable.ic_clock, R.string.lesson_timer),
    CommandItem(R.drawable.ic_torch, R.string.lesson_torch),
    CommandItem(R.drawable.ic_text, R.string.lesson_text),
    CommandItem(R.drawable.ic_speaker, R.string.lesson_volume),
    CommandItem(R.drawable.ic_gear, R.string.lesson_dark),
    CommandItem(R.drawable.ic_gear, R.string.lesson_wifi),
    CommandItem(R.drawable.ic_gear, R.string.lesson_bluetooth),
    CommandItem(R.drawable.ic_camera, R.string.lesson_photo),
    CommandItem(R.drawable.ic_person, R.string.lesson_call),
    CommandItem(R.drawable.ic_bell, R.string.lesson_message),
)

/** "Öğret": ready lessons; a tap says the same sentence the user could say. */
@Composable
fun TeachScreen(onCommand: (String) -> Unit, onBack: () -> Unit) {
    ScreenColumn(gap = Arrangement.spacedBy(LIST_GAP)) {
        PageTitle(stringResource(R.string.teach_title))
        BodyText(stringResource(R.string.teach_body))
        LESSONS.forEach { lesson ->
            val text = stringResource(lesson.text)
            NavigationRow(lesson.icon, text) { onCommand(text) }
        }
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}
