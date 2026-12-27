package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import tr.yasliasistan.app.accessibility.ScreenActionRunner
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Restorable
import tr.yasliasistan.core.guide.GuideRecipes
import tr.yasliasistan.core.guide.LabelTap
import tr.yasliasistan.core.guide.SettingsPage
import tr.yasliasistan.core.guide.SliderAdjust
import tr.yasliasistan.core.guide.SliderSet
import tr.yasliasistan.core.guide.SwitchFinder
import tr.yasliasistan.core.guide.SwitchRecipes
import tr.yasliasistan.core.log.SafeLog

internal const val NEEDS_SERVICE = "Önce asistanın erişilebilirlik iznini açmanız gerekiyor."

/** Opens a Settings page by its public intent; false when this phone has no such page. */
internal fun Context.openSettingsPage(page: SettingsPage): Boolean {
    val action = when (page) {
        SettingsPage.WIFI -> Settings.ACTION_WIFI_SETTINGS
        SettingsPage.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        SettingsPage.WIRELESS -> Settings.ACTION_WIRELESS_SETTINGS
        SettingsPage.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
        SettingsPage.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
        SettingsPage.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        SettingsPage.DATA -> Settings.ACTION_DATA_USAGE_SETTINGS
        SettingsPage.ROTATION -> "android.settings.AUTO_ROTATE_SETTINGS" // API 31+
        SettingsPage.DO_NOT_DISTURB -> "android.settings.ZEN_MODE_SETTINGS"
        SettingsPage.SOUND -> Settings.ACTION_SOUND_SETTINGS
        SettingsPage.MAIN -> Settings.ACTION_SETTINGS
    }
    return try {
        startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}

/**
 * Brings a phone switch to the wanted state (B2): opens its Settings page, finds the switch by name,
 * taps only when the state differs and looks again. A page without the switch leads to the next one;
 * when none has it, the user is told what to touch.
 */
internal class SwitchTask(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    fun run(s: DailyAction.SetSwitch, done: (DeviceResult) -> Unit) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        tryPage(s, SwitchFinder.PAGES.getValue(s.toggle), runner, done)
    }

    private fun tryPage(s: DailyAction.SetSwitch, pages: List<SettingsPage>, runner: ScreenActionRunner, done: (DeviceResult) -> Unit) {
        val page = pages.firstOrNull() ?: return done(DeviceResult.Failed("${cap(DailyTexts.plain(s.toggle))} düğmesini bulamadım. Ayarlar açık, isterseniz birlikte bakalım."))
        if (!context.openSettingsPage(page)) return tryPage(s, pages.drop(1), runner, done)
        main.postDelayed({
            val wait = TaskStep(StepPlanner.fixed(ScreenAction.Wait(OPEN_WAIT_MS)), explore = null)
            runner.runTask(listOf(wait) + SwitchRecipes.steps(s.toggle, s.on, page)) { outcome ->
                SafeLog.event(TAG, "switch ${s.toggle} page=$page $outcome")
                when {
                    outcome is TaskOutcome.Completed && SwitchRecipes.reached(s.toggle, s.on, page, outcome.screen) ->
                        done(DeviceResult.Done(DailyTexts.switched(s, already = outcome.stepsDone == 0), back = true))
                    outcome is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    // Tapped, but the phone asks something first (a "Kapat" dialog, a permission text).
                    outcome is TaskOutcome.Completed || outcome.stepsDone > 0 ->
                        done(DeviceResult.Failed("${cap(DailyTexts.plain(s.toggle))} düğmesine dokundum. Ekranda bir soru varsa onu siz yanıtlayın."))
                    outcome is TaskOutcome.Refused || outcome is TaskOutcome.Declined -> done(DeviceResult.Failed(outcome.message, final = true))
                    else -> tryPage(s, pages.drop(1), runner, done)
                }
            }
        }, START_MS)
    }

    private companion object {
        const val TAG = "SwitchTask"
        const val START_MS = 350L
        const val OPEN_WAIT_MS = 700L
    }
}

/**
 * Ringer mode through the phone's own sound page, for phones that do not let an app leave or enter
 * full silence (B2, seen on the A15): the "Ses / Titreşim / Sessiz" choice is tapped by name.
 */
internal class SoundModeTask(private val context: Context, private val sound: SoundControl) {
    private val main = Handler(Looper.getMainLooper())

    fun run(s: DailyAction.Silence, done: (DeviceResult) -> Unit) {
        val failed = DeviceResult.Failed(
            when {
                s.vibrate -> "Telefonu titreşime alamadım. Ses ayarları açık."
                s.on -> "Telefonu sessize alamadım. Ses ayarları açık."
                else -> "Telefonun sesini açamadım. Ses ayarları açık."
            },
        )
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        if (!context.openSettingsPage(SettingsPage.SOUND)) return done(failed)
        val names = when {
            s.vibrate -> listOf("Titreşim", "Titreşim modu", "Titreşime al", "Vibrate")
            s.on -> listOf("Sessiz", "Sessize al", "Silent", "Mute")
            else -> listOf("Ses", "Sesli", "Zil sesi açık", "Sound", "Ring")
        }
        val steps = listOf(
            TaskStep(StepPlanner.fixed(ScreenAction.Wait(900)), explore = null),
            TaskStep(LabelTap(names), explore = null, verify = false, told = false),
            TaskStep(StepPlanner.fixed(ScreenAction.Wait(500)), explore = null),
        )
        main.postDelayed({
            runner.runTask(steps) { outcome ->
                SafeLog.event("SoundModeTask", "sound mode $outcome")
                val reached = sound.reached(s)
                done(if (reached) DeviceResult.Done(DailyTexts.silenced(s, already = false), back = true) else failed)
            }
        }, 350)
    }
}

/** Moves the brightness or text-size bar with its own accessibility action (no WRITE_SETTINGS). */
internal class SliderTask(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    /** [percent] = exact level; else one step up or down ([raise]). [onMissing] when the bar is not on the page. */
    fun brightness(percent: Int?, raise: Boolean, done: (DeviceResult) -> Unit, onMissing: () -> Unit, steps: Int = 1, back: Float? = null) {
        val slider = GuideRecipes.settings(tr.yasliasistan.core.decision.SystemScreen.BRIGHTNESS).firstNotNullOf { it.planner as? SliderAdjust }
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        if (!context.openSettingsPage(SettingsPage.DISPLAY)) return onMissing()
        val line = when {
            back != null -> "Parlaklık eski halinde."
            percent != null -> "Parlaklık yüzde $percent."
            raise -> "Ekranı parlaklaştırdım."
            else -> "Ekranı kıstım."
        }
        main.postDelayed({ move(runner, slider, back ?: percent?.div(100f), (if (raise) STEP else -STEP) * steps, line, done, onMissing, keep = Restorable.BRIGHTNESS.takeIf { back == null }) }, START_MS)
    }

    /** The display page has an address of its own on every phone; from there one known name leads to the text-size bar. No internet. */
    fun textSize(raise: Boolean, slider: SliderAdjust, notch: Float, line: String, done: (DeviceResult) -> Unit, onMissing: () -> Unit, notches: Int = 1, back: Float? = null) {
        val runner = ScreenActions.runner ?: return done(DeviceResult.Failed(NEEDS_SERVICE))
        val row = GuideRecipes.settings(tr.yasliasistan.core.decision.SystemScreen.TEXT_SIZE).map { it.planner }.filterIsInstance<tr.yasliasistan.core.guide.LabelTap>().lastOrNull()
        if (row == null || !context.openSettingsPage(SettingsPage.DISPLAY)) return onMissing()
        val steps = listOf(
            TaskStep(StepPlanner.fixed(ScreenAction.Wait(OPEN_WAIT_MS)), explore = null),
            TaskStep(row, inPackage = GuideRecipes.SETTINGS_PACKAGE, explore = ScrollDirection.DOWN, told = false),
        )
        main.postDelayed({
            runner.runTask(steps) { outcome ->
                when (outcome) {
                    is TaskOutcome.Completed -> move(runner, slider, to = back, by = if (raise) notch else -notch, line = line, done = done, onMissing = onMissing, times = notches, keep = Restorable.TEXT_SIZE.takeIf { back == null })
                    is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                    else -> onMissing()
                }
            }
        }, START_MS)
    }

    /** The bar is on the screen already (the text-size page). */
    fun move(
        runner: ScreenActionRunner, slider: SliderAdjust, to: Float?, by: Float, line: String, done: (DeviceResult) -> Unit, onMissing: () -> Unit,
        times: Int = 1, keep: Restorable? = null,
    ) {
        BeforeChange.lastBar = null
        val steps = listOf(
            TaskStep(StepPlanner.fixed(ScreenAction.Wait(OPEN_WAIT_MS)), explore = null),
            TaskStep(SliderSet(slider, to, by), explore = ScrollDirection.DOWN, verify = false, told = false),
        )
        runner.runTask(steps) { outcome ->
            SafeLog.event("SliderTask", "slider $outcome")
            when (outcome) {
                is TaskOutcome.Completed -> {
                    if (keep != null) BeforeChange.note(keep, BeforeChange.lastBar)
                    if (times > 1) move(runner, slider, to, by, line, done, onMissing, times - 1, keep) else done(DeviceResult.Done(line, back = true))
                }
                is TaskOutcome.Stopped -> done(DeviceResult.Failed("Durdum.", final = true))
                else -> onMissing()
            }
        }
    }

    private companion object {
        const val STEP = 0.25f
        const val START_MS = 350L
        const val OPEN_WAIT_MS = 700L
    }
}

internal fun cap(s: String) = if (s.startsWith("i")) "İ" + s.drop(1) else s.replaceFirstChar { it.uppercaseChar() }
