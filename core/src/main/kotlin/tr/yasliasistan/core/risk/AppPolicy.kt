package tr.yasliasistan.core.risk

import tr.yasliasistan.core.action.PackageGate
import tr.yasliasistan.core.action.RefusalReason
import tr.yasliasistan.core.text.TurkishText

/** What the assistant may do in one app (PLAN G-24; FG-60, FG-78, KD-02). */
enum class AppVerdict {
    /** An ordinary app: everything that is not a bank and was not turned off by the user. */
    ALLOWED,

    /** Turned off by the user, or a protected part of the phone (permission windows, password safes). */
    NOT_ALLOWED,

    /** Bank or payment app: blocked from the start, even if someone put it on the allowed list. */
    BANK_BLOCKED,
}

/**
 * Bank / payment block (FG-78, KD-02, V-07 "uygulama (banka engelli)"). An app is blocked when its
 * package is a known Turkish bank / payment app, or its package or launcher name contains a bank /
 * payment word ("Bank", "Banka", "Ödeme", "Cüzdan", "Wallet", "Pay" ...). The package list is a best
 * effort. Every other app is open to the assistant, so these lists are what keeps banks closed: they
 * also cover banks and payment apps whose names carry no bank word (Hayat Finans, Cepteteb, QNB ...),
 * and payment screens inside other apps are caught by the risk words ([RiskClassifier]).
 */
object BankBlock {
    /** Known Turkish bank and payment apps (package names as published on Google Play). */
    val PACKAGES: Set<String> = setOf(
        "com.ziraat.ziraatmobil",
        "com.pozitron.iscep",
        "com.garanti.cepsubesi",
        "com.ykb.android",
        "com.akbank.android.apps.akbank_direkt",
        "com.vakifbank.mobile",
        "com.tmobtech.halkbank",
        "com.finansbank.mobile.cepsube",
        "finansbank.enpara",
        "com.denizbank.mobildeniz",
        "com.teb",
        "com.ingbanktr.ingmobil",
        "com.kuveytturk.mobil",
        "com.albarakaapp",
        "com.mobillium.papara",
        "com.akode.tosla",
        "com.bkm.bexandroid",
        "com.ininal.wallet",
        "com.google.android.apps.walletnfcrel",
        "com.samsung.android.spay",
        "com.paypal.android.p2pmobile",
    )

    /** Word parts that mark a bank, anywhere in a word ("Akbank", "VakıfBank", "Bankası", "Fibabanka"). */
    private val BANK_PARTS = listOf("bank")

    /** Whole words (normalized, Turkish letters folded) that mark payment apps. */
    private val PAYMENT_WORDS = setOf(
        "odeme", "odemeler", "cuzdan", "cuzdanim", "wallet", "pay", "paypal", "papara", "param", "tosla",
        "ininal", "enpara", "iscep", "kredi", "bankacilik", "cepsube", "cepsubesi",
        // UD-3: banks and payment / investment apps whose names have no "bank" in them. Voice "aç" may
        // open apps outside the allowed list (launcher), so this name list is what keeps them closed.
        "finans", "katilim", "cepteteb", "fups", "qnb", "bbva", "kuveyt", "albaraka", "hepsipay", "paycell",
        "bkm", "bkmexpress", "iyzico", "sipay", "colendi", "papel", "midas", "kripto", "btcturk", "paribu",
        "binance", "borsa", "yatirim",
    )

    /** "Kart" marks a bank app ("Kart Mobil") unless it is a travel or city card ("İstanbul Kart", "Ankarakart"). */
    private val CARD_WORDS = setOf("kart", "kartim")
    private val CITY_CARD_WORDS = setOf(
        "istanbul", "ankara", "izmir", "izmirim", "bursa", "antalya", "adana", "konya", "kayseri", "eskisehir", "kocaeli", "gaziantep",
        "samsun", "mersin", "kent", "sehir", "ulasim", "otobus", "metro", "akilli", "ogrenci", "kimlik", "hafiza", "oyun", "oyunu",
    )

    fun isBlocked(packageName: String?, label: String? = null): Boolean {
        if (packageName != null && packageName.lowercase() in PACKAGES) return true
        return isBankText(words(packageName)) || isBankText(words(label))
    }

    private fun isBankText(words: List<String>) =
        words.any(::isBankWord) || (words.any { it in CARD_WORDS } && words.none { it in CITY_CARD_WORDS })

    private fun isBankWord(word: String) = word in PAYMENT_WORDS || BANK_PARTS.any { it in word }

    /** Words of a package name or a label: split on dots, underscores, spaces; Turkish letters folded. */
    private fun words(text: String?): List<String> =
        if (text.isNullOrBlank()) emptyList() else TurkishText.tokens(text.replace('.', ' ').replace('_', ' ').replace('-', ' '))
}

/**
 * Apps the assistant may act in (FG-60): every app of the phone except
 * - banks and payment apps ([BankBlock], FG-78, KD-02; always wins, checked on the package and on the
 *   app's own name, which [labelOf] gives),
 * - apps the user turned off on the "Uygulamalar" page ([removedNow], asked at every check),
 * - [isProtected] parts of the phone: permission and install windows, password safes, the launcher.
 *
 * Used as the executor's [PackageGate] before every screen action and by the decision layer before
 * opening an app (G-24). [onlyNow] narrows it to a fixed list (security measurement, tests).
 */
class AppPolicy(
    private val labelOf: (String) -> String? = { null },
    private val removedNow: () -> Set<String> = { emptySet() },
    private val onlyNow: (() -> Set<String>)? = null,
) : PackageGate {

    fun verdict(packageName: String?, label: String? = null): AppVerdict = when {
        packageName == null -> AppVerdict.NOT_ALLOWED
        BankBlock.isBlocked(packageName, label ?: labelOf(packageName)) -> AppVerdict.BANK_BLOCKED
        onlyNow != null -> if (packageName in onlyNow.invoke()) AppVerdict.ALLOWED else AppVerdict.NOT_ALLOWED
        isProtected(packageName) || packageName in removedNow() -> AppVerdict.NOT_ALLOWED
        else -> AppVerdict.ALLOWED
    }

    override fun allows(packageName: String): Boolean = verdict(packageName) == AppVerdict.ALLOWED

    override fun refusalFor(packageName: String?): RefusalReason =
        if (verdict(packageName) == AppVerdict.BANK_BLOCKED) RefusalReason.BANK_APP_BLOCKED else RefusalReason.PACKAGE_NOT_ALLOWED

    companion object {
        /** Only the apps in [allowed] (the bank block still wins). */
        fun only(allowed: Set<String>) = AppPolicy(onlyNow = { allowed })

        /**
         * Never touched by the assistant, whatever is asked: windows that grant permissions or install
         * apps, password safes and code generators, the assistant itself, the home screen and the
         * system's own panels (those have their own fixed recipes).
         */
        fun isProtected(packageName: String): Boolean {
            val p = packageName.lowercase()
            return p in PROTECTED || PROTECTED_PARTS.any { it in p } || p.endsWith(".home")
        }

        private val PROTECTED = setOf(
            "android", "com.android.systemui", "com.android.credentialmanager", "tr.yasliasistan.app",
            "com.samsung.android.samsungpass", "com.samsung.android.samsungpassautofill", "com.samsung.knox.securefolder",
            "com.x8bit.bitwarden", "com.agilebits.onepassword", "com.onepassword.android", "com.lastpass.lpandroid", "com.dashlane",
            "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy",
        )
        private val PROTECTED_PARTS = listOf("permissioncontroller", "packageinstaller", "launcher", "keepass", "authenticator", "biometrics")

        /**
         * Settings and the pages of it that Samsung ships as packages of their own (Cihaz bakımı,
         * Erişilebilirlik). Those have no launcher icon, so a list of installed apps never names them.
         */
        val SETTINGS_PARTS: Set<String> = setOf("com.android.settings", "com.samsung.android.lool", "com.samsung.accessibility")

        /** Everyday apps named by the plan (V-14, B5): used where a fixed list is needed (measurements, tests). */
        val DEFAULT_ALLOWED: Set<String> = setOf(
            // Ayarlar
            "com.android.settings",
            // Pages of Settings that Samsung ships as packages of their own (Cihaz bakımı, Erişilebilirlik)
            "com.samsung.android.lool",
            "com.samsung.accessibility",
            // WhatsApp
            "com.whatsapp",
            "com.whatsapp.w4b",
            // Galeri
            "com.sec.android.gallery3d",
            "com.google.android.apps.photos",
            // Kamera
            "com.sec.android.app.camera",
            "com.google.android.GoogleCamera",
            "com.android.camera2",
            // Telefon
            "com.samsung.android.dialer",
            "com.google.android.dialer",
            "com.android.dialer",
            // Mesajlar
            "com.samsung.android.messaging",
            "com.google.android.apps.messaging",
            "com.android.messaging",
            // Saat
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock",
            // Everyday apps of the final plan (B5); the bank block still wins over this list.
            // YouTube, Haritalar, Chrome
            "com.google.android.youtube",
            "com.google.android.apps.maps",
            "com.android.chrome",
            // Takvim
            "com.samsung.android.calendar",
            "com.google.android.calendar",
            "com.android.calendar",
            // Hesap Makinesi
            "com.sec.android.app.popupcalculator",
            "com.google.android.calculator",
            "com.miui.calculator",
            "com.coloros.calculator",
            // Notlar
            "com.samsung.android.app.notes",
            "com.google.android.keep",
            // Dosyalarım
            "com.sec.android.app.myfiles",
            "com.google.android.apps.nbu.files",
            // Hava durumu
            "com.sec.android.daemonapp",
        )
    }
}
