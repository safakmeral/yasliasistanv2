package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhonePage
import tr.yasliasistan.core.decision.ScreenDeed
import tr.yasliasistan.core.decision.rules.AppNameMatcher

/**
 * The phone's own pages by name (28.12.2026): "zil sesini değiştir", "pil kullanımına bak", "parmak izi ekle". Android
 * opens each of them directly on every phone, so neither the internet nor a way through the menus is needed. Only the
 * page is opened: what is chosen there is the user's taste or secret.
 */
internal object PageIntents {
    private val pages: List<Pair<PhonePage, Regex>> = listOf(
        PhonePage.RINGTONE to Regex("\\b(zil|telefon|arama|bildirim|mesaj) (ses|melodi|tonu|muzi[kg])\\w*|\\bzil (ses|melodi)\\w*|\\bmelodi\\w*"),
        PhonePage.STORAGE to Regex("\\b(galeri|telefon)\\w* (hic )?yer (kalmadi|kalmamis|yok)|\\b(depolama|hafiza|bellek)( alan\\w*)?\\w*"),
        PhonePage.BATTERY_USE to Regex("\\b(en (cok|fazla) )?(pil|sarj|batarya)\\w* (en (cok|fazla) |cok )?(yiyen|bitiren|tuketen|harcayan|kullanan|somuren)( uygulama\\w*| program\\w*| sey\\w*)?( hangisi\\w*| hangileri| ne| neler| nedir)*|\\bhangi (uygulama|program)\\w* (en )?(cok |fazla )?(pil|sarj|batarya)\\w* (yiyor|bitiriyor|harciyor|tuketiyor|kullaniyor|gidiyor)|\\b(pil|sarj|batarya)\\w* (kullanim|tuket|harca|istatisti)\\w*|\\b(en cok )?(pil|sarj|batarya)\\w* (en cok )?(ne|hangi|kim|neler)( uygulama\\w*)? (yiyor|bitiriyor|harciyor|tuketiyor|kullaniyor)|\\b(sarjim|pilim|sarj|pil) neden (cabuk|hizli) bitiyor"),
        PhonePage.BATTERY_SAVER to Regex("\\b(pil|sarj|batarya|guc) (tasarruf|koruma)\\w*( mod\\w*)?"),
        PhonePage.UPDATE to Regex("\\b(telefon\\w* |sistem\\w* |yazilim\\w* |android )(yazilim\\w* )?(guncelle)\\w*|\\b(yazilim|sistem) guncelleme\\w*"),
        PhonePage.FONT to Regex("\\b(yazi tipi|yazi stili|font)\\w*( ayar\\w*| sayfa\\w*)|\\byazi (ayar|sayfa)\\w*"),
        PhonePage.LANGUAGE to Regex("^(telefon\\w* )?(dili\\w* )?(turkce|ingilizce|almanca)(ye)? (yap|cevir|olsun|al)\\w*$|^dili\\w* degistir\\w*$|\\b(telefon|sistem|cihaz)\\w* dil\\w*|\\bdil ayar\\w*"),
        PhonePage.KEYBOARD to Regex("\\bklavye\\w*( (dil|ayar|tur|boyut|yazi|tema)\\w*)?"),
        PhonePage.FINGERPRINT to Regex("\\bparmak iz\\w*|\\byuz (tanima|kilid)\\w*"),
        PhonePage.LOCK to Regex("\\b(ekran\\w* |telefon\\w* )?kili(t|d)\\w* (sifre|desen|pin|ekran|ayar|tur)\\w*|\\b(ekran|telefon)\\w* (kilid\\w*|sifre\\w*|desen\\w*|pin\\w*)"),
        PhonePage.PRIVACY to Regex("\\b(uygulama\\w* )?izin(ler|leri|lerini|lerine)\\b|\\bgizlilik\\w*( ayar\\w*)?"),
        PhonePage.APPS to Regex("\\b(yuklu|yukledigim|telefondaki|telefonumdaki|butun|tum) uygulama\\w*|\\buygulama (listesi|ayarlari|yoneticisi)\\w*"),
        PhonePage.NFC to Regex("\\bnfc\\w*|\\btemassiz (odeme|ozelli)\\w*"),
        PhonePage.HOTSPOT to Regex("\\b(mobil )?(erisim noktasi|hotspot)\\w*|\\b(internet|mobil veri)\\w* (paylas|dagit)\\w*"),
        PhonePage.WIFI_LIST to Regex("\\b(wi ?fi|kablosuz)\\w* (ag\\w*|liste\\w*|sifre\\w*|ayar\\w*)|\\bhangi (wi ?fi|kablosuz|aga|internet)\\w*|\\b(baska|yeni) (bir )?(wi ?fi|aga|kablosuz)\\w*|\\bcevredeki ag\\w*"),
        PhonePage.BLUETOOTH_LIST to Regex("\\b(bluetooth|blutut|kablosuz) (kulaklik|kulaklig|hoparlor|cihaz|ayar|liste|saat|araba)\\w*|\\b(kulaklig|akilli saat|bileklig)\\w*(?= (bagla|esle))|\\baraba\\w* (bluetooth|teyb)\\w*"),
        PhonePage.DATA_USAGE to Regex("\\b(bu ay |simdiye kadar |su ana kadar |toplam )*(ne kadar|kac (gb|giga\\w*|gigabayt|mb)) (internet|mobil veri|veri)\\w* (kullandim|harcadim|kullanmisim|harcamisim|yedim|bitirdim|gitti|kullanmis\\w*)|\\b(bu ay )?internet\\w* (ne kadar|kac (gb|giga\\w*)) (kullandim|harcadim|gitti|kaldi)|\\b(internet|mobil veri|veri|data) (kullanim|kota|paket|limit)\\w*|\\bne kadar internet\\w*( (kullandim|harcadim|kaldi|gitti))?|\\binternetim ne kadar kaldi"),
        PhonePage.NIGHT_LIGHT to Regex("\\b(mavi isik|goz (konfor|koruma|rahatlig)|gece isig|okuma mod)\\w*( filtre\\w*| kalkan\\w*| mod\\w*)?"),
        PhonePage.SCREEN_SAVER to Regex("\\bekran koruyucu\\w*"),
        PhonePage.DISPLAY to Regex("\\bekran\\w* ((hemen|cabuk|kendi kendine|kendiliginden|surekli|hic|sonmesin|birden) )*(kapaniyor|karariyor|sonuyor|kapanmasin|kararmasin|sonmesin)|\\bekran\\w* (sure|kapanma|zaman asimi|ayar|kararma|uyku)\\w*( sure\\w*)?|\\bekran\\w* (hemen|cabuk|cok cabuk|surekli) (kapaniyor|karariyor|sonuyor)|\\botomatik parlaklig\\w*|\\buyarlanabilir parlaklig\\w*"),
        PhonePage.DATE_TIME to Regex("^(telefon\\w* )?(saat|tarih)(i|in|im)? (yanlis|geri|ileri|hatali)( gorunuyor| gosteriyor| kalmis)?$|^(telefon\\w* )?(saati|tarihi) (duzelt|ayarla)\\w*$|\\b(telefon\\w* |tarih ve )(saat|tarih)\\w* (ayar|yanlis|duzelt|degistir)\\w*|\\b(tarih|saat) ayar\\w*"),
        PhonePage.ACCESSIBILITY to Regex("\\berisilebilirlik\\w*"),
        PhonePage.ACCOUNTS to Regex("\\b(google |telefon\\w* )?hesap(lar|larim|larimi|lari) \\w*|\\bhesap (ekle|ayar)\\w*|\\bgoogle hesab\\w*"),
        PhonePage.DEFAULT_APPS to Regex("\\bvarsayilan (uygulama|tarayici)\\w*"),
        PhonePage.CAST to Regex("\\b(ekran\\w* |goruntu\\w* |telefon\\w* )?(televizyon|tv)\\w* (yansit|aktar|bagla)\\w*|\\bekran\\w* yansit\\w*|\\bsmart view\\w*"),
        PhonePage.PRINT to Regex("\\byazici\\w*"),
        PhonePage.ABOUT to Regex("\\btelefon\\w* (hakkinda|bilgi)\\w*|\\btelefon numaram\\w* ne\\w*|\\bkendi numaram\\w*|\\b(imei|seri) (numara|no)\\w*"),
        PhonePage.NOTIFICATIONS to Regex("\\bbildirim ayar\\w*|\\bbutun bildirimleri kapat\\w*"),
        PhonePage.EMERGENCY_INFO to Regex("\\b(acil durum|saglik|tibbi) (bilgi|kisi)\\w*"),
        PhonePage.LOCATION to Regex("\\bkonum (ayar|izin|servis)\\w*"),
        PhonePage.SIM to Regex("\\b(sim|hat) (kart|ayar)\\w*|\\b(veri )?dolasim\\w*|\\broaming\\w*"),
    )

    private val verbs = Regex(
        "^(ac|acar|acsana|acabilir|goster|gosterir|bak|bakar|bakalim|gir|git|gotur|degistir|degistirir|degistirmek|degistirelim|ayarla|ayarlar|sec|secmek|secelim|koy|ekle|ekler|eklemek|kur|yap|yapar|uzat|uzatir|kisalt|bagla|baglar|esle|eslestir|yonet|duzenle|" +
            "duzelt|kontrol|et|edelim|ogren|ogrenmek|soyle|ver|paylas|dagit|yansit|aktar|kapat|kapatir|temizle|ara|bul|cok|kadar|kullandim|harcadim|nedir|neler|var|listele|gormek|istiyorum|nerede|nereden|nasil)$",
    )
    private val glue = setOf("ayarini", "ayarlarini", "ayari", "ayarlari", "ayarlar", "ayarlarina", "ayarina", "sayfasini", "sayfasi", "kismini", "bolumunu", "menusunu", "telefonun", "telefonumun", "telefonda", "telefonumda", "telefon", "telefonu", "ekranini", "ekrani", "ozelligini", "yeni", "baska", "otomatik", "neden", "hangi", "ne", "en", "olsun", "birini", "biriyle")

    private val yes = Regex("^(ac|acar|acsana|acabilir|calistir|baslat|etkinlestir)$")

    /** [t]: the folded words of the sentence. */
    fun page(t: List<String>): Decision? {
        if (t.size > 9 || t.any { it == "ogret" || it.startsWith("ogretir") }) return null
        val text = t.joinToString(" ")
        // "Ekran süremi söyle": how long the phone was used, not when the screen goes dark.
        if (Regex("\\bekran\\w* sure\\w*").containsMatchIn(text) && !Regex("\\b(uzat|kisalt|degistir|ayar|kapan|dakika|saniye|yap|ac)\\w*").containsMatchIn(text)) return null
        for ((page, name) in pages) {
            val m = name.find(text) ?: continue
            val rest = text.removeRange(m.range).split(' ').filter(String::isNotEmpty)
            if (rest.any { !Daily.isPolite(it) && !verbs.matches(it) && it !in glue && !Regex("^(ayar|sifre|ekran)\\w*$").matches(it) }) continue
            // A bare noun ("melodi") is no command.
            if (rest.none { verbs.matches(it) } && t.size < 2) continue
            return open(page)
        }
        return null
    }

    private fun open(page: PhonePage) = Daily.act(DailyAction.OpenPage(page), DailyTexts.openingPage(page), DailyTexts.confirmPage(page))

    // --- One app's own page ----------------------------------------------------------------------

    /** "WhatsApp bildirimlerini kapat", "Chrome'un önbelleğini temizle", "Kamera izinlerini göster". */
    fun appPage(command: Command, apps: InstalledAppsSource): Decision? {
        val t = command.tokens
        if (t.size !in 2..7) return null
        val i = t.indexOfFirst { it.startsWith("bildirim") || it.startsWith("onbelle") || it.startsWith("izin") || it == "verilerini" || it == "verisini" }
        if (i < 1) return null
        val rest = t.drop(i + 1)
        if (rest.isEmpty() || rest.any { !Daily.isPolite(it) && !verbs.matches(it) && it !in glue && !yes.matches(it) }) return null
        val key = AppNameMatcher.nameKey(t.take(i).filterNot { it == "uygulamasinin" || it == "uygulamasi" })
        val app = AppNameMatcher.match(key, apps.launchableApps()).takeIf { it.exact }?.apps?.singleOrNull() ?: return null
        val page = if (t[i].startsWith("bildirim")) PhonePage.APP_NOTIFICATIONS else PhonePage.APP_INFO
        return Daily.act(DailyAction.OpenPage(page, app), DailyTexts.openingAppPage(page, app), DailyTexts.confirmPage(page))
    }

    // --- Moves the phone itself offers -----------------------------------------------------------

    private val moves: List<Pair<PhoneMove, Regex>> = listOf(
        PhoneMove.CLOSE_APPS to Regex("^(arka ?plandaki |arkadaki |arkada )?(butun |tum |hepsini |acik( olan| kalan)? |calisan )*(uygulama(lar|lari|larin|larimi|larin hepsini|larin tumunu)|programlari) (hepsini |tumunu )?(kapat|temizle)\\w*$"),
        PhoneMove.RECENTS to Regex("^((en )?son |acik( olan)? |calisan )(kullandigim |kullanilan |acilan |actigim )?(uygulama|program)\\w*( (goster|ac|bak|gor|neler)\\w*)?$"),
        PhoneMove.LOCK to Regex("^(ekrani|telefonu|telefonun ekranini) (kilitle\\w*|kapat|sondur|karart)$|^ekran kilitlensin$"),
        PhoneMove.POWER_MENU to Regex("^(telefonu|cihazi) (yeniden baslat\\w*|tamamen kapat\\w*|kapat ac|resetle|restart et|kapatip ac\\w*|kapat tamamen)$|^(telefonu )?(guc|kapatma) menusu\\w*( ac| goster)?$|^telefon(u)? yeniden baslasin$"),
        PhoneMove.ANSWER to Regex("^(telefonu|aramayi|cagriyi|gelen aramayi) (ac|cevapla|yanitla|kabul et)\\w*$"),
        PhoneMove.HANG_UP to Regex("^(telefonu|aramayi|cagriyi|gelen aramayi|gorusmeyi) (kapat|reddet|mesgule at|mesgule ver|sonlandir|bitir|acma)\\w*$"),
        PhoneMove.PREVIOUS_APP to Regex("^(az |bir )?(onceki|demin(ki)?|biraz onceki) (uygulama)\\w*( (don|gec|git|ac)\\w*)?$"),
    )

    /** [inCall]: the words about "telefonu" mean the call, when there is one. */
    fun move(t: List<String>, inCall: Boolean?): Decision? {
        val text = t.filterNot { it in setOf("lutfen", "bana", "hemen", "simdi", "misin", "misiniz", "hadi") }.joinToString(" ")
        if (inCall != true && text == "telefonu kapat") return Daily.act(DailyAction.Move(PhoneMove.POWER_MENU), DailyTexts.move(PhoneMove.POWER_MENU), DailyTexts.confirmMove(PhoneMove.POWER_MENU))
        val move = moves.firstOrNull { (m, r) -> r.matches(text) && ((m != PhoneMove.ANSWER && m != PhoneMove.HANG_UP) || inCall == true) }?.first ?: return null
        return Daily.act(DailyAction.Move(move), DailyTexts.move(move), DailyTexts.confirmMove(move))
    }

    // --- The buttons of what is open in front ----------------------------------------------------

    private val deeds: List<Pair<ScreenDeed, Regex>> = listOf(
        ScreenDeed.COMMENTS to Regex("^(video\\w* |gonderi\\w* |bunun )?yorumlar\\w* (goster|ac|gor|bak)\\w*$|^yorumlara (bak|gir|git)\\w*$"),
        ScreenDeed.DISLIKE to Regex("^(bu )?(video|sarki)\\w* (begenme|begenmedim|dislike\\w*)( at| yap)?$"),
        ScreenDeed.CLOSE_POPUP to Regex("^(bu |su |acilan |cikan |ekrandaki )*(pencere|kutu|kutucug|mesaj kutusu|uyari|pop ?up|acilir pencere)\\w* kapat\\w*$|^(carpiya|carpi isaretine) (bas|dokun|tikla)\\w*$|^(yorumlari|yorumlar bolumunu|aciklamayi) kapat\\w*$"),
        ScreenDeed.REFUSE_COOKIES to Regex("^(tum )?(cerez|cookie)\\w* (reddet|kapat|kabul etme|istemiyorum)\\w*$"),
        ScreenDeed.LIKE to Regex("^(video|sarki|gonderi|fotograf|paylasim|bun|resm|klib)\\w* (begen|like|kalp)\\w*( at| et)?$|^begen$"),
        ScreenDeed.SUBSCRIBE to Regex("^((bu )?kanal\\w* |buna )?abone ol\\w*$"),
        ScreenDeed.SHARE to Regex("^(video|sarki|gonderi|fotograf|resm|sayfa|haber|link|bun|dosya|klib)\\w* paylas\\w*$|^paylas$"),
        ScreenDeed.FULL_SCREEN to Regex("^(video\\w* |ekran\\w* |bunu )?tam ekran\\w*( (yap|ac|gec|izle|olsun)\\w*)?$|^videoyu (buyut|yan cevir)\\w*$"),
        ScreenDeed.SKIP_AD to Regex("^(bu )?reklam\\w* (gec|atla|kapat)\\w*$"),
        ScreenDeed.CAPTIONS to Regex("^(video\\w* )?alt ?yazi\\w* (ac|kapat|goster)\\w*$"),
        ScreenDeed.WATCH_LATER to Regex("^(video\\w* |bunu )?daha sonra izle\\w*( (listeme|listesine|ye|ye ekle|ekle|kaydet)\\w*)*$"),
        ScreenDeed.FAVOURITE to Regex("^(bu )?(fotograf|resm|video|sayfa|sarki|bunu)\\w* (favori\\w*|yer imlerine|yer isaretlerine)( ekle| al)?\\w*$|^favorilere ekle$"),
        ScreenDeed.DELETE to Regex("^(bu )?(fotograf|resm|video|dosya)\\w* sil\\w*$"),
        ScreenDeed.REFRESH to Regex("^(bu )?sayfa\\w* (yenile|tazele)\\w*$"),
        ScreenDeed.NEW_TAB to Regex("^yeni (bir )?sekme( ac\\w*)?$"),
        ScreenDeed.SHUTTER to Regex("^(cek|simdi cek|cek hadi|deklansore bas|kaydi baslat|kaydi durdur|kaydi bitir)$"),
        ScreenDeed.SPEAKER to Regex("^(hoparlor\\w* (ac|ver|al|kapat)\\w*|(sesi|telefonu) (hoparlore|disari) (ver|al|cevir)\\w*)$"),
        ScreenDeed.FLIP_CAMERA to Regex("^(on|arka) kamera\\w*( (gec|ac|cevir)\\w*)?$|^kamerayi (cevir|dondur)\\w*$|^kamerayi (on|arka)\\w*( kamera\\w*)? (cevir|al|gec)\\w*$"),
    )

    fun deed(t: List<String>): Decision? {
        val text = t.filterNot { it in setOf("lutfen", "bana", "hemen", "simdi", "misin", "misiniz", "hadi", "sunu", "su") || (it == "bu" && t.size > 2) }.joinToString(" ")
        // "Fotoğraflarımı sil" is not the one picture in front.
        if (Regex("(lar|ler)(i|im|imi|in|ini)? sil").containsMatchIn(text)) return null
        val deed = deeds.firstOrNull { it.second.matches(text) }?.first ?: return null
        return Daily.act(DailyAction.Press(deed), DailyTexts.pressing(deed), DailyTexts.confirmPressing(deed))
    }

    // --- What the phone knows about itself -------------------------------------------------------

    fun fact(t: List<String>, facts: PhoneFacts): Decision.Say? {
        val text = t.joinToString(" ")
        if (t.size > 9) return null
        val asks = Regex("\\b(ne|nedir|kac|kadar|hangi|soyle|neymis|var mi|dolu mu|doldu mu|kaldi)\\b").containsMatchIn(text)
        if (Regex("\\b(bos|kalan|dolu) (yer|alan|hafiza|depolama)|\\b(yer|hafiza|depolama|bellek)\\w* (ne kadar |kac gb |az |dolu |doldu )?(kal(di|mis)\\w*|var|bos|dolu|doldu)|\\bhafiza\\w* (dolu|doldu)|\\bkac (gb|giga)\\w* (yer|bos|kaldi|kalmis)").containsMatchIn(text) && Regex("telefon|hafiza|depolama|bellek|yer|gb|giga").containsMatchIn(text) && t.none { it.startsWith("sarj") || it.startsWith("park") || it.startsWith("otopark") }) {
            facts.storage()?.let { return Decision.Say(DailyTexts.storage(it)) }
        }
        if (Regex("^(zamanlayici\\w* |sayac\\w* |sure\\w* )?(bitmesine |calmasina )?(ne kadar|kac dakika|kac saniye|ne kadar sure) (kaldi|var|kalmis)$|^sure\\w* bitti mi$").containsMatchIn(text)) facts.timerLeft()?.let { return Decision.Say(DailyTexts.timerLeft(it)) }
        if (Regex("\\btelefon\\w* (ne zamandir|ne zamandan beri|kac (saattir|gundur)|ne kadar(dir| zamandir)|kac saat(tir)? ?acik|kac gun(dur)? ?acik)( acik\\w*)?\\b|\\btelefon\\w* (en son )?ne zaman (kapandi|kapattim|acildi|actim|yeniden basla\\w*)").containsMatchIn(text)) facts.runningMinutes()?.let { return Decision.Say(DailyTexts.running(it)) }
        if (asks && Regex("\\btelefon\\w* (model|marka)\\w*|\\b(hangi|ne) telefon\\w* (kullan|var)\\w*|\\btelefon\\w* (ne|hangi) (model|marka)\\w*").containsMatchIn(text)) facts.model()?.let { return Decision.Say("Telefonunuz $it.") }
        if (asks && Regex("\\bandroid (surum|versiyon)\\w*|\\bhangi android\\w*").containsMatchIn(text)) facts.system()?.let { return Decision.Say("Telefonunuzda $it var.") }
        return null
    }
}
