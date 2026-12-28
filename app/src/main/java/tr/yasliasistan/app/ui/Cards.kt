package tr.yasliasistan.app.ui

import android.animation.ValueAnimator
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tr.yasliasistan.app.R

/** Decorative icon in a soft circle; the text next to it carries the meaning. */
@Composable
fun IconBadge(
    @DrawableRes icon: Int,
    background: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Int = 52,
) {
    Box(Modifier.size(size.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.56f).dp))
    }
}

/** How far the ring around "Konuş" goes. */
private val RING_ROOM = 22.dp

/** The one main action of the home screen. */
@Composable
fun SpeakButton(onClick: () -> Unit) {
    val description = stringResource(R.string.speak_button_description)
    // A calm ring that grows and fades: "touch me". It stands still where the phone's animations are off.
    val wave by rememberInfiniteTransition(label = "speak").animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearOutSlowInEasing)), label = "ring")
    val still = !ValueAnimator.areAnimatorsEnabled()
    val ring = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        border = BorderStroke(6.dp, MaterialTheme.colorScheme.secondary),
        shadowElevation = 6.dp,
        modifier = Modifier
            .padding(RING_ROOM)
            .drawBehind { if (!still) drawCircle(ring.copy(alpha = 0.28f * (1f - wave)), radius = size.minDimension / 2 + RING_ROOM.toPx() * wave) }
            .size(196.dp).semantics { contentDescription = description },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, modifier = Modifier.size(80.dp))
            Text(stringResource(R.string.speak_button), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
    }
}

/** A tappable card with an icon over (narrow) or beside (wide) its text. */
@Composable
private fun CommandCard(@DrawableRes icon: Int, text: String, beside: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = MinTouchHeight),
    ) {
        if (beside) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon)
                Spacer(Modifier.width(16.dp))
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Column(Modifier.padding(14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                IconBadge(icon)
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

data class CommandItem(@DrawableRes val icon: Int, val text: Int)

/** Command cards in as many columns as the text size leaves room for. */
@Composable
fun CommandGrid(items: List<CommandItem>, onCommand: (String) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth.value / (150f * fontScale)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { item ->
                        val text = stringResource(item.text)
                        CommandCard(item.icon, text, beside = columns == 1, Modifier.weight(1f).fillMaxHeight()) { onCommand(text) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One line of a list page: icon, name, short state, arrow. */
@Composable
fun NavigationRow(@DrawableRes icon: Int, title: String, hint: String? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchHeight),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // With very large text the words need the room more than the arrow does.
            if (LocalDensity.current.fontScale < 1.6f) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painterResource(R.drawable.ic_next), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

enum class Notice { GOOD, ATTENTION }

/** Coloured box with an icon; the colour is never the only sign (NFG-02). */
@Composable
fun NoticeCard(kind: Notice, text: String, hint: String? = null, action: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val (background, ink) = when (kind) {
        Notice.GOOD -> colors.tertiaryContainer to colors.onTertiaryContainer
        Notice.ATTENTION -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    Surface(shape = MaterialTheme.shapes.medium, color = background, contentColor = ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (kind == Notice.GOOD) R.drawable.ic_check else R.drawable.ic_alert),
                    contentDescription = null, modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(text, style = MaterialTheme.typography.titleMedium)
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium)
                }
            }
            action?.invoke()
        }
    }
}

@Composable
fun CenteredText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp))
}
