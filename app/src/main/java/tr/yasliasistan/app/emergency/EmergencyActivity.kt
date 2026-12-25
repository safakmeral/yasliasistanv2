package tr.yasliasistan.app.emergency

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.yasliasistan.app.R
import tr.yasliasistan.app.device.ApprovedPressTask
import tr.yasliasistan.app.ui.theme.AssistantTheme

/**
 * "İmdat" (B2): one huge "112'yi ara" button. Opening this page calls nobody; only the user's own
 * press does. The press opens the phone app with 112 and presses its call button; if that button is
 * not found, the number is ready on the screen for the green button.
 */
class EmergencyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AssistantTheme {
                EmergencyScreen(
                    onCall = {
                        ApprovedPressTask(applicationContext, ownScreen = true).call(NUMBER) {}
                        finish()
                    },
                    onClose = ::finish,
                )
            }
        }
    }

    companion object {
        private const val NUMBER = "112"

        fun start(context: Context) = context.startActivity(
            Intent(context, EmergencyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }
}

@Composable
internal fun EmergencyScreen(onCall: () -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.emergency_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Button(
                onClick = onCall,
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                shape = RoundedCornerShape(36.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3141D), contentColor = Color.White),
            ) {
                Text(stringResource(R.string.emergency_call), fontSize = 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
            Text(stringResource(R.string.emergency_note), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
                Text(stringResource(R.string.emergency_close), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
