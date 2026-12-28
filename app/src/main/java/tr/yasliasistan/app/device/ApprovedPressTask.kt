package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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

    /**
     * The user said "evet" to this call, so it is placed. With the call permission (asked for once) the phone
     * calls directly; without it the dial pad's own button is pressed, and touched when the press did nothing.
     * "Arıyorum" is said only when a call has really begun.
     */
    fun call(number: String, done: (DeviceResult) -> Unit) = call(number, false, done)

    /** [speaker]: the phone itself starts the call with the loudspeaker on; the dial pad has no such wish. */
    fun call(number: String, speaker: Boolean, done: (DeviceResult) -> Unit) {
        when {
            ownScreen || isEmergency(number) -> dial(number, done)
            CallPermission.granted(context) -> callDirectly(number, speaker, done)
            CallPermission.mayAsk(context) -> CallPermission.ask(context) { granted -> if (granted) callDirectly(number, speaker, done) else dial(number, done) }
            else -> dial(number, done)
        }
    }

    private fun isEmergency(number: String) = try {
        context.getSystemService(android.telephony.TelephonyManager::class.java)?.isEmergencyNumber(number) == true
    } catch (e: RuntimeException) {
        false
    }

    private fun callDirectly(number: String, speaker: Boolean, done: (DeviceResult) -> Unit) {
        if (inCall()) return done(DeviceResult.Failed("Şu an bir görüşme var."))
        if (!open(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)).putExtra(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, speaker))) return dial(number, done)
        whenCalling(CALL_WAIT_MS) { began ->
            SafeLog.event("ApprovedPress", "direct call began=$began")
            if (began) done(DeviceResult.Done(CALLING)) else dial(number, done)
        }
    }

    private fun dial(number: String, done: (DeviceResult) -> Unit) {
        if (inCall()) return done(DeviceResult.Failed("Şu an bir görüşme var."))
        if (!open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))) return done(DeviceResult.Failed("Telefon uygulamasını açamadım."))
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val target = PressTarget.Call(number)
        press(target, dialer, CALLING, BY_HAND, "Aramadım.") { first ->
            val runner = ScreenActions.runner
            if (first != DeviceResult.Done(CALLING) || runner == null || dialer == null) return@press done(first)
            whenCalling(CALL_WAIT_MS) { began ->
                SafeLog.event("ApprovedPress", "call began=$began after the press")
                if (began) return@whenCalling done(first)
                val touched = { outcome: TaskOutcome ->
                    if (outcome is TaskOutcome.Stopped) done(DeviceResult.Failed("Aramadım."))
                    else whenCalling(CALL_WAIT_MS) { now -> done(if (now) first else DeviceResult.Done(BY_HAND)) }
                }
                val again = ApprovedPress.touchCall(target, dialer)
                if (ownScreen) runner.runPressTask(again, touched) else runner.runTask(again, touched)
            }
        }
    }

    /** The phone is ringing out or talking (no permission is needed to see this). */
    private fun inCall(): Boolean = when (context.getSystemService(AudioManager::class.java)?.mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> true
        else -> false
    }

    private fun whenCalling(left: Long, then: (Boolean) -> Unit) {
        if (inCall()) return then(true)
        if (left <= 0) return then(false)
        main.postDelayed({ whenCalling(left - CALL_POLL_MS, then) }, CALL_POLL_MS)
    }

    /** A voice or video call in WhatsApp: the person's chat is opened and its own call button is pressed. */
    fun appCall(number: String, name: String, pkg: String, video: Boolean, done: (DeviceResult) -> Unit) {
        val digits = PhoneNumbers.forWhatsApp(number) ?: return done(DeviceResult.Failed("Bu kişinin numarası WhatsApp için uygun değil."))
        val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$digits")).setPackage(pkg)
        if (!open(chat)) return done(DeviceResult.Failed("WhatsApp'ı açamadım."))
        press(
            PressTarget.AppCall(name, video), pkg, CALLING,
            "Arama düğmesini bulamadım. Bu kişi WhatsApp kullanmıyor olabilir.", "Aramadım.",
        ) { first ->
            if (first != DeviceResult.Done(CALLING)) done(first)
            else whenCalling(CALL_WAIT_MS) { began -> done(if (began) first else DeviceResult.Done("Arama başlamadı. Üstteki arama düğmesine basın.")) }
        }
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
        press(PressTarget.Send(text, key), pkg, "Gönderdim.", "Mesajınız yazılı duruyor. Göndermek için Gönder düğmesine basın.", "Göndermedim.", done)
    }

    /** The person's chat is opened and the user's place is sent from WhatsApp's own menu. */
    fun location(number: String, name: String, pkg: String, live: Boolean, done: (DeviceResult) -> Unit) {
        val digits = PhoneNumbers.forWhatsApp(number) ?: return done(DeviceResult.Failed("Bu kişinin numarası WhatsApp için uygun değil."))
        if (!open(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$digits")).setPackage(pkg))) return done(DeviceResult.Failed("WhatsApp'ı açamadım."))
        val runner = ScreenActions.runner ?: return done(DeviceResult.Done(PLACE_BY_HAND))
        main.postDelayed({
            runner.runTask(tr.yasliasistan.core.guide.LocationShare.steps(pkg, name.substringBefore(' '), live)) { outcome ->
                SafeLog.event("ApprovedPress", "location $outcome")
                done(
                    when (outcome) {
                        is TaskOutcome.Completed -> DeviceResult.Done(if (live) "Canlı konumunuzu gönderdim." else "Konumunuzu gönderdim.")
                        is TaskOutcome.Stopped, is TaskOutcome.Declined -> DeviceResult.Failed("Göndermedim.")
                        else -> DeviceResult.Done(PLACE_BY_HAND)
                    },
                )
            }
        }, OPEN_MS)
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
        const val CALL_WAIT_MS = 4_000L
        const val CALL_POLL_MS = 200L
        const val CALLING = "Arıyorum."
        const val PLACE_BY_HAND = "Konumu ben gönderemedim. Yazışmada ataç simgesine, sonra Konum'a dokunun."
        const val BY_HAND = "Numara hazır. Aramak için yeşil düğmeye basın."
    }
}
