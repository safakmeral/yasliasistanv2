package tr.yasliasistan.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import tr.yasliasistan.app.R
import tr.yasliasistan.core.clarify.Topics

@DrawableRes
private fun pictureOf(sign: Topics.Sign): Int = when (sign) {
    Topics.Sign.ASK -> R.drawable.ic_question
    Topics.Sign.PHONE -> R.drawable.ic_apps
    Topics.Sign.WATCH -> R.drawable.ic_play
    Topics.Sign.PERSON -> R.drawable.ic_person
    Topics.Sign.CLOCK -> R.drawable.ic_bell
    Topics.Sign.PICTURE -> R.drawable.ic_camera
    Topics.Sign.SCREEN -> R.drawable.ic_text
    Topics.Sign.MAP -> R.drawable.ic_place
    Topics.Sign.CARE -> R.drawable.ic_battery
    Topics.Sign.BOOK -> R.drawable.ic_book
}

/** "Neler söyleyebilirim?": the subjects; one opens at a time, a sentence runs when it is tapped. */
@Composable
fun TopicsScreen(onCommand: (String) -> Unit, onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenColumn(gap = Arrangement.spacedBy(LIST_GAP)) {
        PageTitle(stringResource(R.string.topics_title))
        BodyText(stringResource(R.string.topics_body))
        Topics.all.forEach { topic -> TopicCard(topic, open == topic.title, { open = if (open == topic.title) null else topic.title }, onCommand) }
        SecondaryButton(stringResource(R.string.page_back), onClick = onBack)
    }
}

@Composable
private fun TopicCard(topic: Topics.Topic, open: Boolean, onToggle: () -> Unit, onCommand: (String) -> Unit) {
    val state = stringResource(if (open) R.string.topic_open else R.string.topic_closed)
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "arrow")
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(if (open) 2.dp else 1.dp, if (open) colors.primary else colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Surface(onClick = onToggle, color = colors.surface, modifier = Modifier.fillMaxWidth().semantics { stateDescription = state }) {
                Row(Modifier.heightIn(min = MinTouchHeight).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(pictureOf(topic.sign))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(topic.title, style = MaterialTheme.typography.titleMedium)
                        Text(topic.hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(26.dp).rotate(turn))
                }
            }
            AnimatedVisibility(open) {
                Column {
                    topic.says.forEach { sentence ->
                        HorizontalDivider(color = colors.outlineVariant)
                        Surface(onClick = { onCommand(sentence) }, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(sentence, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (topic.withName.isNotEmpty()) {
                        Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.topic_say_like), style = MaterialTheme.typography.titleMedium)
                                topic.withName.forEach { Text("\u201C$it\u201D", style = MaterialTheme.typography.bodyLarge) }
                            }
                        }
                    }
                }
            }
        }
    }
}
