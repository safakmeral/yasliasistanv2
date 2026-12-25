package tr.yasliasistan.app.setup

import android.content.Context

/** Pages of the first setup, one job on each (B6). */
enum class WizardPage { WELCOME, MICROPHONE, ACCESSIBILITY, VOICE, CONTACTS, INTERNET, TRY }

/** Page order. Pure logic. */
object SetupWizard {
    val total = WizardPage.entries.size

    fun number(page: WizardPage) = page.ordinal + 1

    /** Null after the last page: the setup is over. */
    fun next(page: WizardPage): WizardPage? = WizardPage.entries.getOrNull(page.ordinal + 1)

    /** Null before the first page: Back leaves the app. */
    fun back(page: WizardPage): WizardPage? = WizardPage.entries.getOrNull(page.ordinal - 1)

    fun fromName(name: String?): WizardPage = WizardPage.entries.firstOrNull { it.name == name } ?: WizardPage.WELCOME
}

/** What still keeps the assistant from working, in the order it is asked for. Pure logic. */
enum class MissingPart {
    ACCESSIBILITY, MICROPHONE;

    companion object {
        fun of(serviceConnected: Boolean, micGranted: Boolean): List<MissingPart> = buildList {
            if (!serviceConnected) add(ACCESSIBILITY)
            if (!micGranted) add(MICROPHONE)
        }
    }
}

/** Remembers whether the first setup is over and on which page it was left (app-private). */
class SetupStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var done: Boolean
        get() = prefs.getBoolean(KEY_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_DONE, value).apply()

    var page: WizardPage
        get() = SetupWizard.fromName(prefs.getString(KEY_PAGE, null))
        set(value) = prefs.edit().putString(KEY_PAGE, value.name).apply()

    private companion object {
        const val FILE = "setup"
        const val KEY_DONE = "done"
        const val KEY_PAGE = "page"
    }
}
