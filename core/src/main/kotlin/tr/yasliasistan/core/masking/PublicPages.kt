package tr.yasliasistan.core.masking

import tr.yasliasistan.core.guide.PageReading
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/**
 * Pages in a browser that everybody sees the same: search results, encyclopedias, news, weather, recipes (user's
 * wish, 28.12.2026). Hidden rows there protect nobody and leave the model blind. The page must say itself what it is,
 * by its address or as Google's result page; every other page (mail, shops, banks, forms) stays hidden. Saved names,
 * numbers, addresses and special terms are masked here too, and lines about the user's own account or place are not opened.
 */
internal object PublicPages {
    private val BROWSERS = setOf(
        "com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "com.microsoft.emmx", "com.opera.browser", "com.brave.browser",
        "com.mi.globalbrowser", "com.huawei.browser", "com.heytap.browser", "com.vivo.browser",
    )
    private val HOSTS = listOf(
        "wikipedia.org", "tdk.gov.tr", "mgm.gov.tr", "trthaber.com", "aa.com.tr", "ntv.com.tr", "hurriyet.com.tr", "milliyet.com.tr", "sabah.com.tr",
        "sozcu.com.tr", "haberturk.com", "cnnturk.com", "haberler.com", "ensonhaber.com", "bbc.com", "dw.com", "cumhuriyet.com.tr", "yenisafak.com",
        "nefisyemektarifleri.com", "yemek.com", "doviz.com", "bigpara.hurriyet.com.tr", "mackolik.com", "fanatik.com.tr", "fotomac.com.tr", "tff.org",
        "youtube.com", "eczaneler.gen.tr",
    )
    private val address = Regex("url_bar|location_bar|toolbar_url|url_view|address_bar")
    private val googleBox = Regex("^(google search|google'da ara|google araması?|ara - google|search - google)$")

    fun shows(screen: ScreenSnapshot): Boolean {
        val mine = screen.elements.filter { it.packageName in BROWSERS }
        if (mine.isEmpty()) return false
        // Beside the address stands a lock with a name of its own ("Bağlantı güvenli").
        val bar = mine.firstOrNull { e -> e.viewId?.let(address::containsMatchIn) == true && e.label?.trim()?.let { '.' in it && ' ' !in it.substringBefore('/') } == true }?.label
        if (bar != null) return isPublic(bar)
        // The address is scrolled away: Google's own search button beside its box tells the page.
        return mine.any { it.editable } && mine.any { e -> e.label?.let { googleBox.matches(TurkishFold.lower(it.trim())) } == true }
    }

    /** A line of such a page that may stay readable. */
    fun opens(e: ScreenElement): Boolean = e.packageName in BROWSERS && !e.editable && e.label?.let(PageReading::isOwn) == false

    private fun isPublic(shown: String): Boolean {
        val url = shown.trim().lowercase(java.util.Locale.ROOT).removePrefix("https://").removePrefix("http://")
        val host = url.substringBefore('/').substringBefore('?').removePrefix("www.").removePrefix("m.")
        if (' ' in host) return false
        if (host == "google.com" || host == "google.com.tr") return url.substringAfter('/', "").let { it.isEmpty() || it.startsWith("search") }
        return HOSTS.any { host == it || host.endsWith(".$it") }
    }
}
