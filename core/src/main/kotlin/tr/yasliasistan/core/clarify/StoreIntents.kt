package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.StoreDeed
import tr.yasliasistan.core.decision.rules.AppNameMatcher
import tr.yasliasistan.core.text.TurkishText

/**
 * "Subway Surf indir", "Play Store'dan WhatsApp yükle", "e-Devlet uygulamasını güncelle", "Candy Crush'ı sil":
 * getting, renewing and removing apps. Getting a free app is done at once; removing one is always asked first.
 */
internal object StoreIntents {
    private fun isStore(w: String) = w in setOf("play", "pley", "playstore", "pleystore") || w.startsWith("store") || w.startsWith("market") || w.startsWith("magaza") || w == "stor" || w == "stordan" || w == "storedan"
    private fun isAppNoun(w: String) = w.startsWith("uygulama") || w.startsWith("oyun") || w.startsWith("program") || w == "app"
    private fun isGet(w: String) = CommandWords.isVerbOf(w, "indir", "yukle", "kur") || w in setOf("indirir", "yukler", "kurar", "indirmek", "yuklemek", "indirelim", "indirsene", "yuklesene", "indirebilir", "yukleyebilir")
    private fun isRenew(w: String) = CommandWords.isVerbOf(w, "guncelle") || w == "guncellemesini" || w == "gunceller"
    private fun isRemove(w: String) = CommandWords.isVerbOf(w, "sil", "kaldir") || w in setOf("siler", "kaldirir", "silmek", "kaldirmak")

    private val glue = setOf("telefona", "telefonuma", "telefondan", "telefonumdan", "yeni", "adli", "isimli", "diye", "varsa", "bul", "ve", "ac", "var")

    /** "Sesi indir", "fotoğrafı yükle", "alarmı kur": the same verbs about other things. */
    private val otherThings = Regex(
        "^(ses|parlak|isig|ekran|alarm|saat|zaman|sayac|hatirlat|foto|resim|resm|video|sarki|muzi|dosya|belge|muzik|film|dizi|yazi|punto|mesaj|numara|kisi|rehber|konusma|sohbet|mail|posta|gecmis|yazilim|" +
            "sistem|telefon|android|surum|not|bildirim|internet|wifi|bluetooth|perde|cop|onbellek|widget|tema|takvim|etkinlik|randevu|dakika|saniye|yorum|zil|melodi|duvar|wallpaper|kitap|pdf|fatura|harita|bunu|sunu|onu|hepsi|tum|butun)\\w*$",
    )

    fun decide(command: Command, apps: InstalledAppsSource): Decision? {
        val t = command.tokens
        val get = t.any(::isGet)
        val renew = t.any(::isRenew)
        val remove = t.any(::isRemove)
        if (listOf(get, renew, remove).count { it } != 1 || t.size > MAX_WORDS) return null
        val store = t.any(::isStore)
        val noun = t.any(::isAppNoun)
        // "Kur" alone belongs to alarms and to a hundred other things.
        if (get && t.none { CommandWords.isVerbOf(it, "indir", "yukle") || it.startsWith("indir") || it.startsWith("yukle") } && !store && !noun) return null
        val words = SpokenWords.of(command.raw).words.filterNot { w ->
            w.norm.split(' ').all { isStore(it) || isGet(it) || isRenew(it) || isRemove(it) || Daily.isPolite(it) || it in glue || it == "google" && store }
        }
        val named = words.filterNot { w -> w.norm.split(' ').all(::isAppNoun) }
        if (named.isEmpty()) {
            return if (get && (store || noun)) Decision.Ask(DailyTexts.askApp(), { a -> answer(a, apps) }, 0) else null
        }
        if (!store && !noun && named.any { w -> w.norm.split(' ').any(otherThings::matches) }) return null
        if (named.size > MAX_NAME_WORDS) return null
        val name = (named.dropLast(1).map { it.raw } + named.last().stem).joinToString(" ").trim('.', ',', '!', '?').take(MAX_NAME)
        val mine = installed(name, apps)
        return when {
            remove -> mine?.let { DailyAction.RemoveApp(it).let { a -> Daily.act(a, DailyTexts.removing(a), DailyTexts.confirmRemoving(a)) } }
            renew -> store(StoreDeed.UPDATE, mine?.label ?: name)
            mine != null -> Daily.act(Action.OpenApp(mine), "${mine.label} zaten yüklü. Açıyorum.", "${mine.label} zaten yüklü. Açayım mı?")
            else -> store(StoreDeed.INSTALL, name)
        }
    }

    private fun answer(a: Command, apps: InstalledAppsSource): Decision? {
        if (Daily.rejected(a)) return Daily.CANCELLED
        if (a.tokens.size > MAX_NAME_WORDS + 1) return null
        return decide(a, apps) ?: decide(Command(a.raw.trim().trimEnd('.', '!', '?') + " uygulamasını indir"), apps)
    }

    /** Only an app of this very name; one that merely sounds alike is another app. */
    private fun installed(name: String, apps: InstalledAppsSource): InstalledApp? {
        val key = TurkishText.tokens(name).joinToString("")
        return AppNameMatcher.match(key, apps.launchableApps()).apps.firstOrNull { TurkishText.tokens(it.label).joinToString("") == key }
    }

    private fun store(deed: StoreDeed, name: String): Decision = DailyAction.StoreJob(deed, name).let { Daily.act(it, DailyTexts.store(it), DailyTexts.confirmStore(it)) }

    private const val MAX_WORDS = 12
    private const val MAX_NAME_WORDS = 5
    private const val MAX_NAME = 60
}
