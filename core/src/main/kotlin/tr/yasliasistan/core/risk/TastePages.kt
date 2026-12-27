package tr.yasliasistan.core.risk

import tr.yasliasistan.core.text.TurkishText

/**
 * Pages on which something is chosen by taste: wallpapers, themes, ringtones. "Duvar kâğıdını değiştir" does not
 * say which one, so the assistant's job ends when the page is open, and nothing there is applied without a
 * question (27.12.2026: the cloud's plan went on into the wallpaper editor by itself).
 */
object TastePages {
    private val PACKAGES = setOf(
        "com.samsung.android.app.dressroom", "com.samsung.android.themestore", "com.google.android.apps.wallpaper", "com.android.wallpaper", "com.android.wallpaper.livepicker",
        "com.samsung.android.app.soundpicker", "com.sec.android.app.soundpicker", "com.google.android.soundpicker", "com.android.soundpicker", "com.android.thememanager", "com.miui.home.launcher.wallpaper",
    )

    fun contains(packageName: String?): Boolean = packageName in PACKAGES

    /** The button that makes the choice final. */
    fun applies(packageName: String?, label: String?): Boolean {
        if (!contains(packageName)) return false
        val first = TurkishText.tokens(label.orEmpty()).firstOrNull() ?: return false
        return APPLY.any(first::startsWith)
    }

    private val APPLY = listOf("bitti", "uygula", "ayarla", "tamam", "kaydet", "indir", "done", "apply", "set")
}
