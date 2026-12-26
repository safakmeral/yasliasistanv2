package tr.yasliasistan.app.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import tr.yasliasistan.app.R
import tr.yasliasistan.app.ui.BodyText
import tr.yasliasistan.app.ui.PageTitle
import tr.yasliasistan.app.ui.ScreenColumn
import tr.yasliasistan.app.ui.theme.AssistantTheme
import tr.yasliasistan.app.voice.AssistantVoice
import tr.yasliasistan.core.log.SafeLog

/**
 * CALL_PHONE, asked for once, at the first call the user said "evet" to. Without it calls still work
 * through the phone app's own button. Main thread only.
 */
internal object CallPermission {
    private const val PREFS = "call_permission"
    private const val ASKED = "asked"
    private var waiting: ((Boolean) -> Unit)? = null

    fun granted(context: Context) = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun mayAsk(context: Context) = !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ASKED, false)

    fun ask(context: Context, then: (Boolean) -> Unit) {
        answered(false) // an older question that never got its answer
        waiting = then
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
        context.startActivity(Intent(context, CallPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    fun answered(granted: Boolean) {
        val then = waiting ?: return
        waiting = null
        then(granted)
    }
}

/** Says and shows why (NFG-06) under the system's own permission question; closes with the answer. */
class CallPermissionActivity : ComponentActivity() {
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        SafeLog.event("CallPermission", "granted=$granted")
        finish()
        CallPermission.answered(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AssistantTheme {
                ScreenColumn {
                    PageTitle(stringResource(R.string.call_permission_title))
                    BodyText(stringResource(R.string.call_permission_reason))
                }
            }
        }
        if (savedInstanceState != null) return
        AssistantVoice.sayNext(getString(R.string.call_permission_spoken))
        request.launch(Manifest.permission.CALL_PHONE)
    }

    override fun onDestroy() {
        if (isFinishing) CallPermission.answered(false)
        super.onDestroy()
    }
}
