package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telecom.TelecomManager
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.clarify.PhoneNumbers
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.guide.ApprovedPress
import tr.yasliasistan.core.guide.PressTarget
import tr.yasliasistan.core.log.SafeLog

/**
 * The last press of a call or a dictated message (final plan, B2). The user heard the person and the
 * text (or the number) and said "evet"; the phone or messaging app is opened with everything filled
 * in and its own call / send button is pressed, but only while the screen shows exactly that number
 * or that text ([ApprovedPress]). Anything else on the screen: nothing is pressed and the user is
 * told which button to press. Numbers and texts are never logged.
 */
internal class ApprovedPressTask(
    private val context: Context,
    /** The press comes from our own screen, not from a spoken command (emergency page). */
    private val ownScreen: Boolean = false,
) {
    private val main = Handler(Looper.getMainLooper())

    fun call(number: String, done: (DeviceResult) -> Unit) {
        if (!open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))) return done(DeviceResult.Failed("Telefon uygulamasını açamadım."))
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        press(PressTarget.Call(number), dialer, "Arıyorum.", "Numara hazır. Aramak için yeşil düğmeye basın.", "Aramadım.", done)
    }

    fun message(number: String, name: String, channel: MessageChannel, text: String, done: (DeviceResult) -> Unit) {
        val (intent, pkg) = when (channel) {
            MessageChannel.Sms -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", text) to
                Telephony.Sms.getDefaultSmsPackage(context)
            is MessageChannel.WhatsApp -> {
                val digits = PhoneNumbers.forWhatsApp(number) ?: return done(DeviceResult.Failed("Bu kişinin numarası WhatsApp için uygun değil."))
                Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(text)}"))
                    .setPackage(channel.app.packageName) to channel.app.packageName
            }
        }
        if (!open(intent)) return done(DeviceResult.Failed("Mesaj uygulamasını açamadım."))
        val key = name.takeIf { channel is MessageChannel.WhatsApp }
        press(PressTarget.Send(text, key), pkg, "Mesajı gönderdim.", "Mesajınız yazılı duruyor. Göndermek için Gönder düğmesine basın.", "Göndermedim.", done)
    }

    private fun press(target: PressTarget, pkg: String?, ok: String, byHand: String, stopped: String, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner
        if (runner == null || pkg == null) return done(DeviceResult.Done(byHand))
        main.postDelayed({
            val steps = ApprovedPress.steps(target, pkg)
            val finished = { outcome: TaskOutcome ->
                SafeLog.event("ApprovedPress", "${target::class.simpleName} $outcome")
                done(
                    when (outcome) {
                        is TaskOutcome.Completed -> DeviceResult.Done(ok)
                        is TaskOutcome.Stopped, is TaskOutcome.Declined -> DeviceResult.Failed(stopped)
                        else -> DeviceResult.Done(byHand)
                    },
                )
            }
            if (ownScreen) runner.runPressTask(steps, finished) else runner.runTask(steps, finished)
        }, OPEN_MS)
    }

    private fun open(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val OPEN_MS = 1_000L
    }
}
