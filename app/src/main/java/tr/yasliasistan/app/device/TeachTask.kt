package tr.yasliasistan.app.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.guide.HelperApp
import tr.yasliasistan.core.guide.HelperApps
import tr.yasliasistan.core.guide.Lesson
import tr.yasliasistan.core.guide.TeachRecipes
import tr.yasliasistan.core.llm.CloudRouteAsker
import tr.yasliasistan.core.log.SafeLog

/** The phone's own clock, camera, dialer...: found by what they answer to, named as the launcher names them. */
internal class PhoneHelperApps(private val context: Context) : HelperApps {

    override fun find(app: HelperApp): InstalledApp? = intents(app).firstNotNullOfOrNull(::launchable)

    private fun intents(app: HelperApp): List<Intent> = when (app) {
        HelperApp.CLOCK -> listOf(Intent(AlarmClock.ACTION_SHOW_ALARMS), Intent(AlarmClock.ACTION_SET_ALARM))
        HelperApp.CAMERA -> listOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        HelperApp.GALLERY -> listOf(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
            Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
        )
        HelperApp.PHONE -> listOf(Intent(Intent.ACTION_DIAL))
        HelperApp.CONTACTS -> listOf(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS),
            Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
        )
        HelperApp.MESSAGES -> listOf(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        HelperApp.BROWSER -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
        HelperApp.YOUTUBE -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
        HelperApp.MAPS -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
        HelperApp.FILES -> listOf(Intent("android.intent.action.VIEW_DOWNLOADS"))
        HelperApp.WHATSAPP -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send")))
    }

    /** The answering app, only when it also has an icon the user can tap. */
    private fun launchable(intent: Intent): InstalledApp? {
        val pm = context.packageManager
        val best = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val others = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }
        return (listOfNotNull(best) + others).firstNotNullOfOrNull { pkg ->
            val launch = pm.getLaunchIntentForPackage(pkg)?.component ?: return@firstNotNullOfOrNull null
            // The icon's own name ("Kişiler" and "Telefon" may live in one package).
            val label = try {
                pm.getActivityInfo(launch, 0).loadLabel(pm).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                return@firstNotNullOfOrNull null
            }
            InstalledApp(label, pkg, launch.className)
        }
    }
}

/**
 * "Öğret" (B3): shows the lesson of a job with the generic guide; the assistant touches nothing. A
 * job without a ready lesson asks for the Settings way (only with cloud consent); else says so.
 */
internal class TeachTask(private val context: Context, private val asker: () -> CloudRouteAsker) {
    private val main = Handler(Looper.getMainLooper())
    private val recipes = TeachRecipes(PhoneHelperApps(context))

    fun run(teach: DailyAction.Teach, done: (DeviceResult) -> Unit) {
        val goal = teach.goal
        if (goal != null) return askRoute(goal, done)
        show(recipes.lesson(teach), teach, null, done)
    }

    private fun askRoute(goal: String, done: (DeviceResult) -> Unit) {
        Thread({
            val ask = asker()
            val labels = try {
                ask.route(goal, PhoneInfo.current())
            } catch (e: RuntimeException) {
                SafeLog.event(TAG, "lesson route failed: ${e.javaClass.simpleName}", SafeLog.Level.WARN)
                null
            }
            SafeLog.event(TAG, "lesson route labels=${labels?.size ?: -1}")
            main.post { show(labels?.let(recipes::route) ?: Lesson.Unknown, DailyAction.Teach(goal = goal), { ask.next(goal, it) }, done) }
        }, "assistant-lesson").start()
    }

    private fun show(
        lesson: Lesson,
        teach: DailyAction.Teach,
        stepAsker: ((tr.yasliasistan.core.screen.ScreenSnapshot) -> String?)?,
        done: (DeviceResult) -> Unit,
    ) = when (lesson) {
        is Lesson.Tell -> done(DeviceResult.Done(lesson.text))
        Lesson.Unknown -> done(DeviceResult.Failed(DailyTexts.cannotTeach()))
        is Lesson.Steps -> if (ScreenActions.reader == null) {
            done(DeviceResult.Failed(NEEDS_SERVICE))
        } else {
            main.postDelayed({
                GuideTask.start(context, lesson.finalLine) {
                    GuideTask.Setup(lesson.steps, stepAsker = stepAsker, already = lesson.already, action = teach.task)
                }
            }, START_DELAY_MS)
            done(DeviceResult.Done(DailyTexts.teachIntro(teach)))
        }
    }

    private companion object {
        const val TAG = "Teach"

        /** The first step waits for the start sentence by itself ([AssistantVoice.sayStep]). */
        const val START_DELAY_MS = 600L
    }
}
