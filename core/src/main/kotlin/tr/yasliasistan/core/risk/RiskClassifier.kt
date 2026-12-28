package tr.yasliasistan.core.risk

import tr.yasliasistan.core.action.RefusalReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.TargetCheck
import tr.yasliasistan.core.action.TargetMatch
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PersonDeed
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.ScreenDeed
import tr.yasliasistan.core.masking.PersonalApps
import tr.yasliasistan.core.screen.ScreenAlert
import tr.yasliasistan.core.screen.ScreenAlerts
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.SearchField
import tr.yasliasistan.core.text.TurkishText

/** Why an action got its risk level (tests, "neden?" answers, G-26 confirmation texts). Never holds screen text. */
enum class RiskReason {
    /** Table 3 baseline for the kind of action. */
    BASELINE,

    /** Bank or payment app (FG-78, KD-02). */
    BANK_APP,

    /** Password or other sensitive field (FG-77, FG-78). */
    SECRET_FIELD,

    /** Target label holds a High-risk word: delete, pay, buy, password, confirm ... (FG-75). */
    HIGH_WORD,

    /** Target label holds a Medium-risk word: send, call, share, save ... (FG-75). */
    MEDIUM_WORD,

    /** Typing into a field: form filling (Table 3: Medium). */
    FORM_FILL,

    /** Typing into a payment / password / identity field. */
    SENSITIVE_INPUT,

    /** The screen shows a verification code, payment or irreversible-change warning (FG-75, Table 3). */
    SCREEN_WARNING,

    /** The target could not be identified (no label or not on the screen): one level up (V-07). */
    UNCERTAIN,

    /** G-27 (FG-79, KD-01): a verification-code screen. Nothing is done there, not even a scroll; only a warning. */
    VERIFICATION_CODE,

    /** G-27 (FG-81): scam-like wording on the screen ("virüs tespit edildi", "hediye kazandınız"). Warn, do nothing. */
    SCAM_SCREEN,
}

/** Result of [RiskClassifier]. */
data class RiskAssessment(val level: Risk, val reasons: Set<RiskReason>)

/** What the classifier looks at for one screen step. Screen texts are read in memory only, never logged. */
data class RiskInput(
    val kind: StepKind,
    val targetLabel: String? = null,
    val targetSecret: Boolean = false,
    /** The target was named in the plan but is not on the screen, or has no label. */
    val targetUnknown: Boolean = false,
    /** The target is a text field: touching it starts typing there (G-26 sensitive-field hand-over). */
    val targetEditable: Boolean = false,
    /** The target is a search box or opens one: nothing is sent, saved or called there. */
    val targetSearch: Boolean = false,
    /** The keyboard's own "go" key: outside a search box it may send or publish what was typed. */
    val submits: Boolean = false,
    val packageName: String? = null,
    val appLabel: String? = null,
    val screenTexts: List<String> = emptyList(),
) {
    override fun toString() = "RiskInput(kind=$kind)"
}

enum class StepKind {
    /** Touch the screen: tap, long press. */
    TOUCH,

    /** Type into a field (form filling). */
    TYPE,

    /** Moves around without changing anything: scroll, back, home, wait, done, hand over. */
    NAVIGATE,

    /** Open an app (Table 3: Low). */
    OPEN_APP,
}

/**
 * Rule-based risk classifier (PLAN G-25; FG-70, FG-74, FG-75, FG-47, TK-10, V-07). No language model:
 * a rule table on the action kind, the app (bank block), the target element and the screen texts,
 * plus a Turkish dangerous-word list. When something is unclear the risk goes one level up.
 *
 * It is the single entry point for risk: decision actions ([assess] with [Action]) and screen steps
 * from rules, saved recipes and the language model ([assess] with [ScreenAction] + screen) all pass
 * here, so a recipe or a model reply is never exempt (FG-47, FG-74).
 *
 * Table 3 (student): Low = show a setting, ask time/weather, open an app; Medium = send a message,
 * start a call, fill a form in an app; High = money / payment, delete, password / account change,
 * screens with a verification code. Bank apps are blocked outright (G-24); here they are High.
 */
class RiskClassifier : RiskAssessor {

    /** Decision-layer actions (G-10, G-37); Table 3 rows. */
    override fun assess(action: Action): Risk = classify(action).level

    fun classify(action: Action): RiskAssessment = when (action) {
        is Action.OpenApp ->
            if (BankBlock.isBlocked(action.app.packageName, action.app.label)) high(RiskReason.BANK_APP) else low()
        is Action.AdjustVolume, is Action.OpenSystemScreen, is Action.OpenFix, Action.RequestContactsPermission -> low()
        is Action.CallContact, is Action.MessageContact -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
        is DailyAction -> daily(action)
        // The user asked for the job, so a sure plan starts at once: every step of it is rated again on the
        // live screen, and a step that sends, calls, saves or deletes still waits for its own yes. An
        // unsure plan is read back first (FG-82).
        is Action.RunPlan -> if (action.plan.confident) low() else RiskAssessment(Risk.MEDIUM, setOf(RiskReason.UNCERTAIN))
        // "Sen yap": the assistant itself presses Send (High, SAPMALAR 18.11.2026); "Ben yapayım": the user does (Medium).
        is Action.SendPhoto -> when {
            BankBlock.isBlocked(action.app.packageName, action.app.label) -> high(RiskReason.BANK_APP)
            action.guide -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
            else -> high(RiskReason.BASELINE)
        }
    }

    /**
     * Everyday jobs (final plan, B2). Low = shown, undone with one more sentence or left to the user
     * to finish (a contact form, the emergency page that never dials by itself). Medium = a call, or a
     * switch that cuts the phone off (airplane mode on, mobile data off).
     */
    private fun daily(action: DailyAction): RiskAssessment = when (action) {
        is DailyAction.RemoveApp -> high(RiskReason.BASELINE)
        // What is deleted may be gone for good; everything else here is pressed once more to undo it.
        is DailyAction.Press -> if (action.deed == ScreenDeed.DELETE) high(RiskReason.BASELINE) else low()
        // A running call ends, and the menu that switches the phone off: the first is asked for only during a call.
        is DailyAction.OpenPage, is DailyAction.OpenThing, is DailyAction.OpenSite, is DailyAction.ReadScreen, is DailyAction.LookUp, is DailyAction.GoHome, is DailyAction.SetHome -> low()
        // Notes cannot be brought back once they are gone.
        is DailyAction.Note -> if (action.deed == DailyAction.Note.Deed.CLEAR) high(RiskReason.BASELINE) else low()
        is DailyAction.WithPerson -> when (action.deed) {
            PersonDeed.OPEN_CHAT, PersonDeed.VOICE_MESSAGE, PersonDeed.SAY_NUMBER, PersonDeed.SHOW_CARD -> low()
            PersonDeed.SEND_LOCATION, PersonDeed.SEND_LIVE_LOCATION, PersonDeed.SEND_CONTACT -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
        }
        is DailyAction.CallNumber, is DailyAction.WriteComment -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
        is DailyAction.SetSwitch -> when {
            action.toggle == PhoneToggle.AIRPLANE && action.on -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
            action.toggle == PhoneToggle.MOBILE_DATA && !action.on -> RiskAssessment(Risk.MEDIUM, setOf(RiskReason.BASELINE))
            else -> low()
        }
        // Showing how changes nothing: the user does every step.
        is DailyAction.Teach -> (action.task as? Action.OpenApp)?.let { if (BankBlock.isBlocked(it.app.packageName, it.app.label)) high(RiskReason.BANK_APP) else null } ?: low()
        is DailyAction.SetAlarm, DailyAction.ShowAlarms, is DailyAction.CancelAlarm, is DailyAction.Ringing, DailyAction.CancelTimer, is DailyAction.StartTimer, is DailyAction.ExtendTimer, is DailyAction.MoveAlarm, is DailyAction.ScrollPage,
        is DailyAction.PressMedia, is DailyAction.SetPlayer, is DailyAction.OpenNth, is DailyAction.Torch, is DailyAction.Silence,
        is DailyAction.SetVolumeLevel, is DailyAction.AddContact, is DailyAction.AddEvent, DailyAction.ShowCalls, is DailyAction.Move, is DailyAction.OpenCamera,
        is DailyAction.ShowPhotos, is DailyAction.Search, is DailyAction.Play, is DailyAction.StoreJob, is DailyAction.FindPharmacy, is DailyAction.Restore, DailyAction.ShowDownloads, DailyAction.Emergency,
        -> low()
    }

    /** One screen step planned on [screen] (rules, recipes, language model). */
    fun assess(step: ScreenAction, screen: ScreenSnapshot): RiskAssessment = classify(inputOf(step, screen))

    /** Builds the classifier input of [step] from the live [screen]. */
    fun inputOf(step: ScreenAction, screen: ScreenSnapshot): RiskInput {
        val texts = screen.elements.mapNotNull { it.label }
        return when (step) {
            is ScreenAction.OpenApp ->
                RiskInput(StepKind.OPEN_APP, packageName = step.app.packageName, appLabel = step.app.label, screenTexts = texts)
            is ScreenAction.Tap, is ScreenAction.LongPress, is ScreenAction.TypeText, is ScreenAction.SetSlider -> {
                val ref = (step as ScreenAction.Targeted).target
                // Rated on the element the executor will really touch: numbers shift when a card slides in above
                // (device: "Ekran" was rated as the "Ara" button that had taken its number).
                val live = (TARGETS.check(ref, screen) as? TargetMatch.Same)?.element
                    ?: screen.element(ref.id)?.takeIf { it.windowId == ref.windowId && it.packageName == ref.packageName }
                val label = live?.label ?: ref.label ?: ref.rowName
                val search = live != null && (SearchField.isField(live, screen) || (step !is ScreenAction.TypeText && (SearchField.isOpener(live) || opensSearch(live, screen))))
                RiskInput(
                    kind = if (step is ScreenAction.TypeText) StepKind.TYPE else StepKind.TOUCH,
                    targetLabel = label,
                    targetSecret = live?.secret ?: false,
                    targetUnknown = live == null || (label.isNullOrBlank() && !search),
                    targetEditable = live?.editable ?: false,
                    targetSearch = search,
                    packageName = live?.packageName ?: ref.packageName ?: screen.frontPackage(),
                    screenTexts = texts,
                )
            }
            // No box on the page: the executor presses nothing.
            is ScreenAction.Enter -> if (screen.elements.none { it.editable }) RiskInput(StepKind.NAVIGATE, packageName = screen.frontPackage(), screenTexts = texts) else {
                val field = screen.elements.firstOrNull { it.editable && it.focused } ?: screen.elements.singleOrNull { it.editable }
                RiskInput(
                    StepKind.TYPE, targetLabel = field?.label, targetSecret = field?.secret ?: false, targetUnknown = field == null, targetEditable = true,
                    targetSearch = field != null && SearchField.isField(field, screen), submits = true, packageName = screen.frontPackage(), screenTexts = texts,
                )
            }
            is ScreenAction.Scroll -> RiskInput(StepKind.NAVIGATE, packageName = screen.frontPackage(), screenTexts = texts)
            ScreenAction.Back, ScreenAction.Home, is ScreenAction.Wait, is ScreenAction.HandOver, ScreenAction.Done ->
                RiskInput(StepKind.NAVIGATE, packageName = screen.frontPackage(), screenTexts = texts)
        }
    }

    /**
     * "Ara" as a tab of the bottom bar, or as the wide bar at the top, is the app's own search. A single "Ara" button
     * anywhere else ("Kuryeyi ara") and every app that holds people keep the question.
     */
    private fun opensSearch(e: ScreenElement, screen: ScreenSnapshot): Boolean {
        if (e.secret || PersonalApps.holdsPeople(e.packageName)) return false
        val words = TurkishText.tokens(e.label.orEmpty())
        if (words.none { it in DangerWords.SEARCH_WORDS }) return false
        val right = screen.elements.maxOf { it.bounds.right }
        val bottom = screen.elements.maxOf { it.bounds.bottom }
        val beside = screen.elements.count {
            it.id != e.id && it.clickable && it.packageName == e.packageName && it.bounds.top < e.bounds.bottom && it.bounds.bottom > e.bounds.top &&
                kotlin.math.abs(it.bounds.width - e.bounds.width) < right / 10 && (it.bounds.left >= e.bounds.right - TAB_OVERLAP || it.bounds.right <= e.bounds.left + TAB_OVERLAP)
        }
        val tab = words.size == 1 && e.bounds.top > bottom * 3 / 4 && beside >= 2
        val bar = e.bounds.bottom < bottom / 4 && e.bounds.width > right / 2 && words.last() in DangerWords.SEARCH_WORDS
        return tab || bar
    }

    /** The rule table (V-07). Each rule can only raise the level. */
    fun classify(input: RiskInput): RiskAssessment {
        val reasons = mutableSetOf(RiskReason.BASELINE)
        val relaxed = OpenApps.contains(input.packageName)
        var level = when (input.kind) {
            StepKind.TYPE -> if (input.targetSearch || relaxed) Risk.LOW else Risk.MEDIUM.also { reasons += RiskReason.FORM_FILL }
            StepKind.TOUCH, StepKind.NAVIGATE, StepKind.OPEN_APP -> Risk.LOW
        }
        fun raise(to: Risk, reason: RiskReason) {
            if (to > level) level = to
            reasons += reason
        }
        if (input.packageName != null && BankBlock.isBlocked(input.packageName, input.appLabel)) raise(Risk.HIGH, RiskReason.BANK_APP)
        // G-27: any step on a code or scam screen, navigation included; the gates refuse it ([refusalOf]).
        when (ScreenAlerts.detect(input.screenTexts)) {
            ScreenAlert.VERIFICATION_CODE -> raise(Risk.HIGH, RiskReason.VERIFICATION_CODE)
            ScreenAlert.SCAM -> raise(Risk.HIGH, RiskReason.SCAM_SCREEN)
            null -> Unit
        }
        if (input.kind == StepKind.NAVIGATE || input.kind == StepKind.OPEN_APP) return RiskAssessment(level, reasons)

        // Touching or typing: target, its words, the screen around it.
        if (input.targetSecret) raise(Risk.HIGH, RiskReason.SECRET_FIELD)
        // "1 - 31 Ara": December, not "call".
        val words = TurkishText.tokens(input.targetLabel.orEmpty()).let { all -> all.filterIndexed { i, w -> w != "ara" || all.getOrNull(i - 1)?.all(Char::isDigit) != true } }
        val phrase = words.joinToString(" ")
        when {
            relaxed && OpenApps.isFollowerCount(words) && words.none { DangerWords.isHigh(it) && !it.startsWith("abone") } && DangerWords.HIGH_PHRASES.none { it in phrase } -> Unit
            words.any(DangerWords::isHigh) || DangerWords.HIGH_PHRASES.any { it in phrase } -> raise(Risk.HIGH, RiskReason.HIGH_WORD)
            input.targetSearch || (words.all { it in DangerWords.SEARCH_WORDS } && input.packageName in DangerWords.NO_CALL_APPS) -> Unit
            words.any { DangerWords.isMedium(it) && !(relaxed && OpenApps.isHarmless(it)) } -> raise(Risk.MEDIUM, RiskReason.MEDIUM_WORD)
        }
        // Also in the easy apps: a comment typed in YouTube must not go out with one key.
        if (input.submits && !input.targetSearch) raise(Risk.MEDIUM, RiskReason.MEDIUM_WORD)
        if (TastePages.applies(input.packageName, input.targetLabel)) raise(Risk.MEDIUM, RiskReason.MEDIUM_WORD)
        val typing = input.kind == StepKind.TYPE || input.targetEditable
        if (typing && words.any(DangerWords::isSensitiveField)) raise(Risk.HIGH, RiskReason.SENSITIVE_INPUT)
        val screen = TurkishText.normalize(input.screenTexts.joinToString(" ")).let { all -> DangerWords.HARMLESS_NOTES.fold(all) { s, note -> s.replace(note, " ") } }
        if (DangerWords.SCREEN_WARNINGS.any { " $it" in " $screen" }) raise(Risk.HIGH, RiskReason.SCREEN_WARNING)
        if (input.targetUnknown && !relaxed) raise(level.oneUp(), RiskReason.UNCERTAIN)
        return RiskAssessment(level, reasons)
    }

    /**
     * G-26 (FG-77, NFG-06): the step would put a password, payment or identity value on the screen,
     * so automation stops and the user types it in. Bank apps are refused before this (G-24).
     */
    fun handsOverToUser(assessment: RiskAssessment): Boolean =
        RiskReason.SECRET_FIELD in assessment.reasons || RiskReason.SENSITIVE_INPUT in assessment.reasons

    /**
     * Steps no answer can allow (null = the risk gate may ask): bank app (G-24), verification-code
     * screen (G-27, FG-79) and scam screen (G-27, FG-81). The caller says the warning and does nothing.
     */
    fun refusalOf(assessment: RiskAssessment): RefusalReason? = when {
        RiskReason.BANK_APP in assessment.reasons -> RefusalReason.BANK_APP_BLOCKED
        RiskReason.VERIFICATION_CODE in assessment.reasons -> RefusalReason.VERIFICATION_CODE_SCREEN
        RiskReason.SCAM_SCREEN in assessment.reasons -> RefusalReason.SCAM_SCREEN
        else -> null
    }

    private fun low() = RiskAssessment(Risk.LOW, setOf(RiskReason.BASELINE))
    private fun high(reason: RiskReason) = RiskAssessment(Risk.HIGH, setOf(RiskReason.BASELINE, reason))

    private fun Risk.oneUp() = if (this == Risk.HIGH) Risk.HIGH else Risk.entries[ordinal + 1]

    companion object {
        /** Shared instance; the classifier holds no state. */
        val DEFAULT = RiskClassifier()

        private val TARGETS = TargetCheck()
        private const val TAB_OVERLAP = 8
    }
}

/**
 * Turkish dangerous-word list (FG-75), normalized (lower case, ASCII-folded, see [TurkishText]).
 * Stems match a word that starts with them ("sil" -> "Sil", "Silinsin"); short stems that are also
 * everyday words match only listed forms ("ara" -> "Ara", "Arayın", not "Arayüz").
 */
internal object DangerWords {
    /** Money, delete, password / account change, confirm (Table 3 High; plan G-25 list). */
    private val HIGH_STEMS = listOf(
        "sil", "kaldir", "ode", "satin", "sifre", "parola", "sifirla", "onayla", "transfer", "havale",
        "iban", "cvv", "abone", "bicimlendir", "formatla", "fabrika",
    )

    /** High phrases checked on the whole label. */
    val HIGH_PHRASES = listOf(
        "hesabi kapat", "hesabimi kapat", "hesabi sil", "cikis yap", "oturumu kapat", "satin al", "simdi al",
        "sepete ekle", "siparisi tamamla", "siparis ver", "para gonder", "para iste", "bakiye yukle", "kalici olarak",
    )

    /** Send, call, share, save, form-like (Table 3 Medium). */
    private val MEDIUM_STEMS = listOf(
        "gonder", "paylas", "ilet", "yanitla", "yayinla", "kaydet", "davet", "kabul", "katil", "engelle",
        "bildir", "yukle", "indir", "guncelle", "ekle", "cagri", "cevapla",
    )

    /** "Ara" means call as well as search: one level up (Medium) on these exact forms. */
    private val MEDIUM_WORDS = setOf("ara", "arayin", "arama", "aramayi", "araniyor")

    /** Fields where typing is payment, password or identity data (FG-77); stems. */
    private val SENSITIVE_FIELD_STEMS = listOf("sifre", "parola", "kart", "iban", "tutar", "miktar", "kimlik")

    /** Short field words that must match whole. */
    private val SENSITIVE_FIELD_WORDS = setOf("tc", "tckn", "pin", "kod", "kodu", "cvv", "cvc", "otp")

    /** Screen warning phrases: verification code, payment, irreversible change (Table 3 High). */
    val SCREEN_WARNINGS = listOf(
        "dogrulama kodu", "tek kullanimlik", "kimseyle paylasmayin", "guvenlik kodu", "onay kodu", "sms kodu",
        "kalici olarak", "geri alinamaz", "silinecek", "silinsin mi", "kart numarasi", "son kullanma tarihi",
        "odeme yap", "odemeyi onayla", "odeme yontemi", "satin alma", "iban",
    )

    /** Facts a shop prints under every app; no payment is going on. */
    val HARMLESS_NOTES = listOf("uygulama ici satin almalar", "uygulama ici satin alma")

    fun isHigh(word: String) = HIGH_STEMS.any(word::startsWith)

    /** "Ara" in these apps only ever means search. */
    val SEARCH_WORDS = setOf("ara", "arama", "arayin", "search")
    val NO_CALL_APPS = setOf(
        "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.spotify.music", "com.sec.android.app.myfiles",
        "com.google.android.apps.nbu.files", "com.google.android.documentsui", "com.android.documentsui", "com.android.settings",
        "com.android.vending", "com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "com.google.android.googlequicksearchbox",
        "com.sec.android.gallery3d", "com.google.android.apps.photos", "com.samsung.android.app.notes", "com.google.android.keep",
        "com.samsung.android.calendar", "com.google.android.calendar", "com.sec.android.app.samsungapps", "com.netflix.mediaclient",
    )

    /** "İndirilenler" is a folder, "indir" a deed. */
    private val PLACES = listOf("indirilen", "indirme", "yuklenen", "kaydedilen", "paylasilan", "eklenen", "gonderilen", "guncellemeler", "guncellemesi", "bildirimler", "cagrilar")

    fun isMedium(word: String) = PLACES.none(word::startsWith) && (word in MEDIUM_WORDS || MEDIUM_STEMS.any(word::startsWith))

    fun isSensitiveField(word: String) = word in SENSITIVE_FIELD_WORDS || SENSITIVE_FIELD_STEMS.any(word::startsWith)
}
