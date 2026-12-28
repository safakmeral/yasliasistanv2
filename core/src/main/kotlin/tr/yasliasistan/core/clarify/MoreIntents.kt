package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhotoAlbum
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhonePage
import tr.yasliasistan.core.decision.PhoneThing
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.text.TurkishText
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The rest of what people ask of a phone every day (28.12.2026): the apps every phone has under some name, well-known
 * sites, reading the page aloud, questions whose answer changes by the day, the time elsewhere. Each pattern covers the
 * whole sentence, so a sentence with anything else in it goes on to the next layer.
 */
internal object MoreIntents {
    private const val SHOW = "(ac|acar|acsana|goster|gosterir|goster(se)?ne|bak|bakar|bakalim|bakayim|gir|git|getir|baslat|oku|okur|neler|ne var|var mi|kontrol et|gormek istiyorum|gorebilir miyim)"
    private val soft = setOf("lutfen", "bana", "hemen", "simdi", "misin", "misiniz", "musun", "musunuz", "hadi", "haydi", "bir", "acaba", "sana", "zahmet", "olmazsa")

    private val things: List<Pair<PhoneThing, Regex>> = listOf(
        PhoneThing.RECORDER to Regex("^(yeni )?ses (kayd\\w*|kaydet\\w*|kayit)( (cihazi\\w*|uygulamasi\\w*|al|yap|et|kaydet|$SHOW))*$|^sesimi kaydet\\w*$"),
        PhoneThing.STOPWATCH to Regex("^kronometre\\w*( ($SHOW|calistir|kur|tut))?$"),
        PhoneThing.WORLD_CLOCK to Regex("^dunya saat\\w*( $SHOW)?$"),
        PhoneThing.CONTACTS to Regex("^(telefon )?(rehber|kisiler)(i|im|imi|e|ime|imde|de|imdeki|deki)?( (kisiler\\w*|kayitli\\w*))?( $SHOW)$"),
        PhoneThing.MESSAGES to Regex("^(yeni |okunmamis |son )?((gelen|okunmamis|yeni) )?(sms|mesaj)(im|imi|lar|lari|larim|larimi|larima|i|ler|leri|lerim|lerimi)( (kutum\\w*|kutusu\\w*))?( $SHOW)?$|^(yeni |okunmamis )?mesaj(im)? (geldi mi|gelmis mi|var mi)$"),
        PhoneThing.MAIL to Regex("^(yeni |son |okunmamis )?((gelen|okunmamis|yeni) )?(e ?posta|eposta|mail|e ?mail)\\w*( kutum\\w*| kutusu\\w*)?( $SHOW)$|^(yeni )?(e ?posta|mail)\\w* (geldi mi|gelmis mi|var mi)$"),
        PhoneThing.FILES to Regex("^(belge|dosya|evrak|pdf)(ler|lar)(im|i|imi|ime|a|e)?( yoneticisi\\w*| uygulamasi\\w*)?( $SHOW)$|^dosya yonetici\\w* $SHOW$"),
        PhoneThing.CALENDAR to Regex("^(bugun |bugunku |yarin |yarinki |bu hafta |bu haftaki |haftalik )?(takvim(im|imi|imde|de|e|ime)|randevu(lar|larim|larimi|lari|m var mi|m ne zaman)|etkinlik(lerim|lerimi|ler)|program(im|imi|imda)|plan(larim|larimi))( (bugun|yarin|bu hafta|hafta sonu))?( $SHOW)?$|^(bugun|yarin) (randevum|programim|isim) (var mi|ne|nedir)$"),
        PhoneThing.STORE_UPDATES to Regex("^(butun |tum |hepsini )*uygulamalar(i|im|imi|in hepsini|in tumunu) (guncelle\\w*|yenile\\w*)( var mi)?$|^uygulama guncellemeler\\w*( $SHOW)?$"),
        PhoneThing.TRAFFIC to Regex("^(yollarda |yolda |su an(da|ki)? )?trafik( durumu\\w*)?( (nasil|var mi|yogun mu|ne durumda|$SHOW))?$|^yollar (acik mi|nasil|kapali mi)$"),
        PhoneThing.MY_PLACE to Regex("^(su an(da)? |ben )?(neredeyim|nerdeyim|konumum ne(resi)?|bulundugum yer\\w*( neresi)?|konumumu goster)( su an(da)?)?$|^burasi neresi$"),
        PhoneThing.QR to Regex("^(qr|kare|kare ?kod|qr ?kod)( kod\\w*)?( (okut\\w*|oku|tara\\w*|ac))$|^(qr|kare) ?kod\\w* (okut\\w*|oku|tara\\w*|ac)$"),
    )

    private val screenRecord = Regex("^(telefonun |telefonumun |benim )?ekran\\w* (video\\w* )?(kaydet\\w*|kayd\\w*|kayit)( (al|yap|ac|baslat|et))?\\w*( video olarak)?$|^ekran\\w* video\\w* (cek|al|kaydet)\\w*$|^ekran kaydedici\\w*( ac\\w*)?$")

    private val pages: List<Pair<PhonePage, Regex>> = listOf(
        PhonePage.UPDATE to Regex("^(yeni )?guncelleme (var mi|geldi mi|gelmis mi)( bak\\w*)?$"),
        PhonePage.LOCK to Regex("^(ekran |telefon |telefonun |kilit |pin )?sifre(m|mi|sini|yi) (degistir\\w*|yenile\\w*)$|^(ekrana|telefona|telefonuma) sifre koy\\w*$"),
        PhonePage.WIFI_LIST to Regex("^(su an(da)? )?hangi (wi ?fi\\w*|internet\\w*|aga|ag\\w*)( ye| e)? (bagliyim|bagliyiz|bagli)$"),
        PhonePage.STORAGE to Regex("^(telefonun |telefonumun )?(on ?bellegi|onbellegi|cop dosyalari\\w*|gereksiz dosyalar\\w*) (temizle|sil)\\w*$|^(telefonu|telefonumu) (temizle|hizlandir)\\w*$|^(telefonda |telefonumda )?yer ac\\w*$"),
    )

    /** Places looked for around the user; the map knows where they are. */
    private val nearMe = Regex("^(yakin|yakinda|yakinlarda|yakinimda|civarda|buralarda|yakindaki|yakinimdaki) ((?!bir$|kim|ne)\\w+( \\w+)?) (bul\\w*|nerede|nerde|var mi)$")
    private val near = Regex("^(bana |buraya |cevremdeki |yakinimdaki |yakindaki |etraftaki )?(en yakin )?(acik )?(hastane|eczane|market|bakkal|firin|benzinlik|benzin istasyonu|atm|bankamatik|banka|postane|ptt|karakol|cami|lokanta|restoran|kafe|otopark|durak|otobus duragi|taksi duragi|berber|kuafor|saglik ocagi|aile sagligi merkezi|dis hekimi|veteriner|park|otel|kargo|noter|nufus mudurlugu|belediye)\\w{0,3}( (nerede|nerde|neresi|hangisi|bul\\w*|goster\\w*|ara|var mi))?$")

    private val readAloud = Regex("^(burada|ekranda|bu ekranda|su(nda|rada)|sayfada|bu sayfada) ne(ler)? (yaziyor|yazar|yazili|yaziyo|diyor|var)$|^(ekrani|sayfayi|yaziyi|yazilari|buradakini|ekrandakini|ekrandakileri|ekrandaki yaziyi|ekrandaki yazilari|bunu|sunu|haberi|bu yaziyi) (sesli )?(oku|okur|okusana|okuyuver|bana oku)$|^(ekranda )?ne yaziyor$|^(bana |sesli |yazanlari |yazani |makaleyi |maddeyi |haberin tamamini |yaziyi bana )*(oku|okur|okusana|okuyuver)$")

    // --- Questions whose answer changes by the day -----------------------------------------------

    private val live = listOf(
        Regex("\\b(televizyon|tv)\\w* (de |da )?(ne|neler|hangi \\w+) (var|oynuyor)|\\byayin akisi\\b"),
        // Money and prices.
        Regex("\\b(dolar|euro|avro|sterlin|bitcoin|gram altin|ceyrek|ceyrek altin|altin|yarim altin|borsa|bist|benzin|mazot|motorin|lpg|doviz|kur|ekmek|emekli maasi|asgari ucret)\\w*( \\w+){0,3} (kac|ne kadar|ne oldu|nasil|kurus|kaca|kactan|dustu mu|artti mi|yukseldi mi|fiyat\\w*|kuru|ne durumda)\\b"),
        Regex("\\b(kac|ne kadar) (lira|tl|dolar|euro|para)( \\w+){0,3} (dolar|euro|sterlin|altin|benzin)\\w*"),
        Regex("\\b(altin|dolar|euro|doviz|benzin|motorin|mazot|akaryakit) (fiyat|kur)\\w*"),
        // The feasts move every year.
        Regex("\\b(bayram|ramazan|kurban|kandil|arife|oruc)\\w*( \\w+){0,2} (kac gun|ne zaman|ne kadar|hangi gun)\\b"),
        // Shops, offices, offers and the stars.
        Regex("\\b(kacta|kaca kadar|ne zaman) (acik|aciliyor|kapaniyor|acilir|kapanir|calisiyor)\\b|\\b(postane|ptt|banka|market|eczane|hastane|belediye|avm|noter|migros|bim|a101|sok|nufus mudurlugu)\\w* (bugun |yarin |simdi |pazar gunu )?(acik mi|kapali mi)\\b"),
        Regex("\\b(bim|a101|sok|migros|carrefour|lidl)\\w* (\\w+ )?(aktuel|katalog|kampanya|indirim|brosur)\\w*|\\b\\w+ burcu\\w*( bugun| yorumu\\w*)|\\bburcum\\w* (bugun|ne|yorum)\\w*"),
        Regex("\\b(maas|sinav|secim|tatil|kandil|ikramiye|zam)\\w* (ne zaman|kacta|hangi gun)\\b|\\bbugun (kandil|bayram|tatil|resmi tatil) mi\\b"),
        // Prayer times.
        Regex("\\b(ezan|iftar|sahur|imsak|namaz|cuma namazi|teravih)\\w*( \\w+){0,3} (kac|kacta|ne zaman|vakti|vakitleri|saati|saatleri|ne kadar var|okundu mu|okunuyor)\\b|\\b(ezan|namaz|iftar) (vakit|saat)\\w*|\\biftara (ne kadar|kac)"),
        // Matches.
        Regex("\\b(mac|derbi)\\w* (kac kac|kac|skor\\w*|sonuc\\w*|ne oldu|bitti mi|ne zaman|saat kacta|kacta|hangi kanalda|kim kazandi|nasil bitti)\\b|\\b(mac|lig) (skor|sonuc|puan)\\w*|\\bpuan durumu\\b|\\bkim (yendi|kazandi)\\b.*\\bmac"),
        // News.
        Regex("\\b(haber|gundem)\\w* (ne var|neler var|ne oldu)\\b|\\bson dakika\\b|\\b(bugun|dun) (dunyada|turkiyede|ulkede) (ne|neler) (oldu|oluyor)\\b|\\bdeprem (mi oldu|oldu mu|nerede oldu|kac siddetinde)\\b|\\bson deprem\\w*"),
        Regex("\\b(bugun|yarin|bu gece|bu aksam|gece|aksam|sabah|hafta sonu|haftaya)\\b.*\\bkac derece\\w*( ol\\w*)?$|^(simdi )?(kac derece|hava kac derece)( su an(da)?)?$"),
        // The day's own.
        Regex("\\b(cekilis|milli piyango|sayisal loto|super loto)\\w* (sonuc\\w*|cikti mi|ne cikti)|\\belektrik (kesintisi|ne zaman gelecek)|\\bsu kesintisi\\b"),
        Regex("\\b(bugun|bu aksam|bu gece) (televizyonda|tv de|kanal d de|atv de|trt de|show tv de|star tv de)? ?(hangi dizi|ne var televizyonda|hangi film)\\w*"),
    )
    private val sky = Regex("\\b(hava(si|lar)?( durumu)?|yagmur|kar|sicaklik|firtina|ruzgar|disarisi|disari)\\b")
    private val skyAsks = Regex("\\b(nasil|kac derece|kac|olacak|yagacak|yagiyor|yagar|var mi|soguk mu|sicak mi|semsiye|gosteriyor|ne diyor|bak|bakar|soyle|soyler|ogren|ogrenir)\\b")

    /** "internetten bak: …" (also the words the cloud uses to have the phone find an answer) and "… internetten öğren". */
    private val toldFirst = Regex("^(?:bana |bir |lütfen )*(?:internetten|internete|google'?dan|google'?a) (?:bir )?(?:bak|öğren|bul|araştır|sor)(?:ar mısın|ır mısın|sana|ıver|uver)?[:,]? (.{4,})$", RegexOption.IGNORE_CASE)
    private val toldLast = Regex("^(.{4,}?),? (?:internetten|google'?dan) (?:bir )?(?:bak|öğren|araştır)(?:ar mısın|ır mısın|sana|ıver)?$", RegexOption.IGNORE_CASE)

    private fun lookUp(t: List<String>, raw: String): Decision? {
        val told = raw.trim().trimEnd('.', '!', '?').let { r -> (toldFirst.find(r) ?: toldLast.find(r))?.groupValues?.get(1)?.trim() }
        if (told != null && t.none { it.startsWith("resim") || it.startsWith("resm") || it.startsWith("video") || it.startsWith("fotograf") }) return Daily.act(DailyAction.LookUp(told.take(MAX_QUESTION)), DailyTexts.lookingUp(), DailyTexts.lookingUp())
        if (t.size !in 2..12 || t.any { it.startsWith("alarm") || it.startsWith("hatirlat") || it.startsWith("uyandir") || CommandWords.isVerbOf(it, "ac", "ara", "goster") || it.startsWith("video") || it.startsWith("sarki") }) return null
        val text = t.joinToString(" ")
        val asks = live.any { it.containsMatchIn(text) } || (sky.containsMatchIn(text) && skyAsks.containsMatchIn(text) && t.none { it == "havasi" || it == "canim" } && t.size <= 9)
        if (!asks) return null
        val q = raw.trim().trimEnd('.', '!', '?').take(MAX_QUESTION)
        return Daily.act(DailyAction.LookUp(q), DailyTexts.lookingUp(), DailyTexts.lookingUp())
    }

    // --- Sites -----------------------------------------------------------------------------------

    private class Site(val name: String, val url: String, val words: Regex, /** Its own app, by the words of the label. */ val app: Regex? = null)

    private val sites = listOf(
        Site("e-Devlet", "https://www.turkiye.gov.tr", Regex("^e ?devlet\\w*( kapisi\\w*)?$"), Regex("^e ?devlet")),
        Site("e-Nabız", "https://enabiz.gov.tr", Regex("^e ?nabi[zs]\\w*$|^tahlil sonuc\\w*$"), Regex("^e ?nabiz")),
        Site("Hastane randevusu", "https://www.mhrs.gov.tr", Regex("^(mhrs\\w*|(hastane|doktor|hastaneden|doktordan) randevu\\w*|hastaneden randevu\\w*)$"), Regex("^mhrs|hastane randevu")),
        Site("Haberler", "https://news.google.com/home?hl=tr&gl=TR&ceid=TR:tr", Regex("^(gunun |bugunku |son )?haber(ler|leri|lere)$|^gundem(i|e)?$")),
        // The app opens these itself; its menus to them change with every version.
        Site("İzleme geçmişiniz", "https://www.youtube.com/feed/history", Regex("^(youtube\\w* )?(izleme gecmis\\w*|izledigim video\\w*|son izledi\\w*( video\\w*)?|izlediklerim\\w*)$|^youtube\\w* gecmis\\w*$")),
        Site("Daha sonra izle listeniz", "https://www.youtube.com/playlist?list=WL", Regex("^(youtube\\w* )?(daha )?sonra izle\\w*( liste\\w*| video\\w*| dedigim video\\w*)$")),
        Site("Abonelikleriniz", "https://www.youtube.com/feed/subscriptions", Regex("^(youtube\\w* )?(abonelik\\w*|abone oldugum kanal\\w*)$")),
        Site("Beğendiğiniz videolar", "https://www.youtube.com/playlist?list=LL", Regex("^(youtube\\w* )?begendigim (video|sarki)\\w*$")),
        Site("Çeviri", "https://translate.google.com/?hl=tr", Regex("^(ceviri|translate|google ceviri|google translate)(yi|ye|i|e)?( uygulamasi\\w*)?$"), Regex("ceviri|translate")),
    )
    private val address = Regex("(?<![\\p{L}\\d.@])((?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+(?:com|net|org|gov|edu|tr|tv|io|info|biz|co|app|me))(?![\\p{L}\\d@])")
    private val siteVerbs = Regex("^(ac\\w*|gir\\w*|git\\w*|goster\\w*|al|alalim|almak|bak\\w*|istiyorum|sitesi\\w*|sayfasi\\w*|web|internet|adresi\\w*|siteye|i|yi|ye|e|a|ya|na|ne|u|yu|a|na)$")

    private fun site(command: Command, apps: InstalledAppsSource): Decision? {
        val folded = command.raw.lowercase(java.util.Locale.forLanguageTag("tr")).replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ç', 'c').replace('ö', 'o').replace('ü', 'u')
            .let { s -> // "trt haber nokta com": a spoken address has no spaces in its name.
                val dot = s.indexOf(" nokta ")
                if (dot < 0) s else TurkishText.tokens(s.take(dot)).filterNot(Daily::isPolite).joinToString("") + s.drop(dot).replace(Regex("\\s+nokta\\s+"), ".")
            }
        address.find(folded)?.let { m ->
            val rest = TurkishText.tokens(folded.removeRange(m.range))
            if (rest.isEmpty() || (rest.size <= 5 && rest.all { siteVerbs.matches(it) || Daily.isPolite(it) })) return open(m.value, "https://${m.value}")
        }
        val rest = command.tokens.filterNot { Daily.isPolite(it) && it != "o" }
        if (rest.size < 2 || !siteVerbs.matches(rest.last())) return null
        val text = rest.dropLastWhile { siteVerbs.matches(it) }.joinToString(" ")
        val s = sites.firstOrNull { it.words.matches(text) } ?: return null
        s.app?.let { a -> apps.launchableApps().firstOrNull { a.containsMatchIn(TurkishText.normalize(it.label).replace('-', ' ')) } }
            ?.let { return Daily.act(tr.yasliasistan.core.decision.Action.OpenApp(it), "${it.label} açılıyor.", "${it.label} açılsın mı?") }
        return open(s.name, s.url)
    }

    private fun open(name: String, url: String) = Daily.act(DailyAction.OpenSite(name, url), "$name açılıyor.", "$name açılsın mı?")

    // --- An app that is not here ------------------------------------------------------------------

    private val wellKnown = listOf(
        "Facebook", "Instagram", "WhatsApp", "TikTok", "Telegram", "Twitter", "Snapchat", "Pinterest", "LinkedIn", "Spotify", "Netflix", "Messenger", "Skype", "Zoom", "BiP", "Trendyol", "Hepsiburada", "Sahibinden",
        "Getir", "Yemeksepeti", "Yandex", "Shazam", "Discord", "Duolingo", "Papara", "Exxen", "BluTV", "Gain", "TRT İzle", "TRT Dinle", "Candy Crush Saga", "101 Okey Plus", "Moovit", "Trafi", "Letgo", "Dolap", "Threads", "Signal",
    )

    /** "Facebook'a gir" on a phone without it: said at once, with the offer to get it. */
    fun missingApp(command: Command, apps: InstalledAppsSource): Decision? {
        val rest = command.tokens.filterNot { Daily.isPolite(it) || it.startsWith("uygulama") }
        if (rest.size !in 2..5 || !tr.yasliasistan.core.decision.rules.OpenAppRule.isOpenVerb(rest.last())) return null
        val key = tr.yasliasistan.core.decision.rules.AppNameMatcher.nameKey(rest.dropLast(1))
        val name = wellKnown.firstOrNull { TurkishText.isStemWithSuffix(key, TurkishText.tokens(it).joinToString("")) } ?: return null
        if (tr.yasliasistan.core.decision.rules.AppNameMatcher.match(key, apps.launchableApps()).apps.isNotEmpty()) return null
        val get = Daily.act(DailyAction.StoreJob(tr.yasliasistan.core.decision.StoreDeed.INSTALL, name), "$name uygulamasını indiriyorum.", "$name uygulamasını indireyim mi?")
        // Opening was asked for, not getting: a new app comes to the phone only after a yes.
        return Decision.Ask("$name telefonunuzda yüklü değil. İndireyim mi?", { a ->
            when (tr.yasliasistan.core.dialog.ConfirmationParser.parse(a.raw)) {
                tr.yasliasistan.core.dialog.ConfirmationParser.Answer.YES -> get
                tr.yasliasistan.core.dialog.ConfirmationParser.Answer.NO -> Daily.CANCELLED
                else -> if (a.tokens.size <= 2 && a.tokens.any { CommandWords.isVerbOf(it, "indir", "yukle", "kur") }) get else null
            }
        }, 0)
    }

    // --- The way home ----------------------------------------------------------------------------

    private val home = Regex("^(eve|evime|evimize)( (nasil|en kisa|hangi yoldan))?( (gid\\w*|don\\w*|git|gitmek|yol\\w*|donecegim|gotur\\w*))( (tarif\\w*|goster\\w*|ver\\w*|ac|istiyorum|bana|cikar))*$|^ev(im)?(in|e)? yol\\w* (tarif\\w*|goster\\w*|bul)( \\w+)?$")

    private val forgetHome = Regex("^(benim )?(kayitli )?ev(im|imin|in)? adres\\w* (unut|sil|kaldir|temizle)\\w*$")
    private val newHome = Regex("^(benim )?(kayitli )?ev(im|imin|in)? adres\\w* (degistir|guncelle|duzelt|yanlis|degisti|kaydet|yeniden kaydet|ekle)\\w*$|^(evim|evimiz)? ?tasindi\\w*$|^evimin adresi degisti$")
    private val tellHome = Regex("^(benim )?ev(im|imin|in)? adres\\w* (ne|nedir|neydi|neresi|soyle|kayitli mi|var mi)$|^evim nerede$")

    private fun homeAddress(text: String, facts: PhoneFacts): Decision? = when {
        forgetHome.matches(text) -> Daily.act(DailyAction.SetHome(null), "Ev adresinizi siliyorum.", "Ev adresinizi sileyim mi?")
        newHome.matches(text) -> Decision.Ask(DailyTexts.askNewHome(), { a -> addressIn(a)?.let { Daily.act(DailyAction.SetHome(it), "Adresinizi yazıyorum.", "Adresiniz yazılsın mı?") } ?: if (Daily.rejected(a)) Daily.CANCELLED else null }, 0)
        tellHome.matches(text) -> facts.home()?.let { Decision.Say("Bildiğim ev adresiniz: $it.") } ?: Decision.Say("Ev adresinizi bilmiyorum. \"Ev adresimi kaydet\" derseniz yazarım.")
        else -> null
    }

    /** An address, not a question or an order that was said instead of one. */
    private fun addressIn(a: Command): String? {
        val at = a.raw.trim().trimEnd('.', '!', '?')
        val other = at.length < 4 || a.tokens.size > MAX_ADDRESS_WORDS || Daily.rejected(a) || a.tokens.any { NO_ADDRESS.matches(it) || CommandWords.isVerbOf(it, "ac", "ara", "goster", "kapat", "soyle", "bul", "kur", "cal", "yap", "anlat", "oku") }
        return at.take(MAX_QUESTION).takeUnless { other }
    }

    private val NO_ADDRESS = Regex("^(kac\\w*|ne|nedir|neden|niye|nasil\\w*|nerede|nereye|kim|kimdir|hangi\\w*|mi|mu|midir|liva)$")
    private const val MAX_ADDRESS_WORDS = 16

    private fun goHome(text: String, facts: PhoneFacts): Decision? {
        homeAddress(text, facts)?.let { return it }
        if (!home.matches(text)) return null
        val at = facts.home() ?: return Decision.Ask(DailyTexts.askHome(), ::homeAnswer, 0)
        return Daily.act(DailyAction.GoHome(at), "Eve giden yolu açıyorum.", "Eve giden yol açılsın mı?")
    }

    private fun homeAnswer(a: Command): Decision? {
        if (Daily.rejected(a)) return Daily.CANCELLED
        val at = addressIn(a)
        return if (at == null) null else Daily.act(DailyAction.GoHome(at, remember = true), "Eve giden yolu açıyorum.", "Eve giden yol açılsın mı?")
    }

    // --- The time elsewhere ----------------------------------------------------------------------

    private val zones: List<Pair<Regex, String>> = listOf(
        "londra|ingiltere" to "Europe/London", "berlin|almanya|munih|frankfurt|koln|hamburg" to "Europe/Berlin", "paris|fransa" to "Europe/Paris",
        "amsterdam|hollanda" to "Europe/Amsterdam", "bruksel|belcika" to "Europe/Brussels", "viyana|avusturya" to "Europe/Vienna", "zurih|isvicre" to "Europe/Zurich",
        "roma|italya|milano" to "Europe/Rome", "madrid|ispanya|barselona" to "Europe/Madrid", "atina|yunanistan" to "Europe/Athens", "sofya|bulgaristan" to "Europe/Sofia",
        "stockholm|isvec" to "Europe/Stockholm", "oslo|norvec" to "Europe/Oslo", "kopenhag|danimarka" to "Europe/Copenhagen", "moskova|rusya" to "Europe/Moscow",
        "kiev|ukrayna" to "Europe/Kiev", "baku|azerbaycan" to "Asia/Baku", "tahran|iran" to "Asia/Tehran", "dubai" to "Asia/Dubai", "mekke|medine|arabistan|riyad" to "Asia/Riyadh",
        "kahire|misir" to "Africa/Cairo", "delhi|hindistan" to "Asia/Kolkata", "pekin|cin|sanghay" to "Asia/Shanghai", "tokyo|japonya" to "Asia/Tokyo", "seul|kore" to "Asia/Seoul",
        "sidney|avustralya" to "Australia/Sydney", "new york|nevyork|amerika" to "America/New_York", "los angeles" to "America/Los_Angeles", "sikago|chicago" to "America/Chicago",
        "istanbul|ankara|izmir|turkiye|antalya|bursa|adana|trabzon|konya|edirne" to "Europe/Istanbul", "toronto|kanada" to "America/Toronto", "brezilya|sao paulo" to "America/Sao_Paulo", "kibris|lefkosa" to "Asia/Nicosia",
    ).map { (w, z) -> Regex("\\b($w)(da|de|ta|te|nda|nde)?\\b") to z }

    private fun timeThere(text: String, raw: String, now: LocalDateTime): Decision? {
        if (!Regex("\\bsaat(ler)? (su an(da)? )?kac\\b").containsMatchIn(text)) return null
        val m = zones.firstNotNullOfOrNull { (r, z) -> r.find(text)?.let { it to z } } ?: return null
        val rest = text.removeRange(m.first.range).split(' ').filter { it.isNotEmpty() && !Daily.isPolite(it) && it !in setOf("saat", "saatler", "kac", "su", "an", "anda", "da", "de", "ta", "te") }
        if (rest.isNotEmpty()) return null
        val there = now.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of(m.second))
        val said = raw.trim().split(Regex("\\s+")).first { w -> m.first.value.split(' ').any { TurkishText.normalize(w).startsWith(it.take(3)) } }.trim('?', ',')
        val day = there.toLocalDate().compareTo(now.toLocalDate()).let { if (it > 0) " Orada yarın oldu." else if (it < 0) " Orada daha dün." else "" }
        return Decision.Say("${said.replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("tr")) }} saat ${DailyTexts.time(there.hour, there.minute)}.$day")
    }

    // --- All together ----------------------------------------------------------------------------

    fun decide(command: Command, apps: InstalledAppsSource, facts: PhoneFacts): Decision? {
        val t = command.tokens
        if (t.isEmpty() || t.size > 12) return null
        val text = t.filterNot { it in soft }.joinToString(" ")
        NoteIntents.decide(command)?.let { return it }
        if (screenRecord.matches(text) && t.none { it.startsWith("durdur") || it.startsWith("bitir") || it.startsWith("fotograf") }) return thing(PhoneThing.SCREEN_RECORD)
        things.firstOrNull { it.second.matches(text) }?.first?.let { return thing(it) }
        pages.firstOrNull { it.second.matches(text) }?.first?.let { return Daily.act(DailyAction.OpenPage(it), DailyTexts.openingPage(it), DailyTexts.confirmPage(it)) }
        if (Regex("^(yeni |gelen |son )?bildirim(ler|leri|lerim|lerimi|i|im|imi)? (sesli )?(oku\\w*|ne diyor|ne yaziyor)$").matches(text)) return Daily.act(DailyAction.ReadScreen(notifications = true), "Bildirimlerinize bakıyorum.", "Bildirimlerinizi okuyayım mı?")
        if (readAloud.matches(text)) return Daily.act(DailyAction.ReadScreen(), DailyTexts.readingScreen(), DailyTexts.readingScreen())
        goHome(text, facts)?.let { return it }
        timeThere(text, command.raw, facts.now())?.let { return it }
        if (Regex("^(bu |su )?(uygulama|program|oyun|sayfa)(dan|yi|i|ni)? (cik\\w*|kapat\\w*)$|^bundan cik$|^cik( buradan)?$|^buradan cik\\w*$").matches(text)) return move(PhoneMove.HOME)
        if (Regex("^(hizli (ayar|erisim)\\w*|(ust |ustteki |yukaridaki )(panel|menu|perde)\\w*|(ust |ekranin )perde\\w*) $SHOW$").matches(text)) return move(PhoneMove.QUICK_SETTINGS)
        if (Regex("^(butun |tum )?bildirim(ler|leri|lerim|lerimi) (temizle|sil|kaldir|yok et)\\w*$").matches(text)) return move(PhoneMove.CLEAR_NOTIFICATIONS)
        if (Regex("^ekrani (dondur|yan cevir|yatay yap|cevir)\\w*$").matches(text)) return DailyAction.SetSwitch(PhoneToggle.ROTATION, true).let { Daily.act(it, DailyTexts.switching(it), DailyTexts.confirmSwitch(it)) }
        if (Regex("^(sayfanin |listenin )?en (uste|ustune|basa|basina|yukari|yukariya) (cik|git|don|gel|kaydir)\\w*$|^(sayfanin |listenin )?en (alta|altina|asagi|asagiya|asagisina|sona|sonuna) (in|git|gel|kaydir)\\w*$").matches(text)) {
            return DailyAction.ScrollPage(down = Regex("\\b(alt\\w*|asagi\\w*|son\\w*)\\b").containsMatchIn(text), toEnd = true).let { Daily.act(it, DailyTexts.scrolling(it), DailyTexts.scrolling(it)) }
        }
        if (Regex("^(galeri\\w* |galeriden )?(en )?son (cektigim |cekilen )?(video|fotograf|resim|resm)\\w*( $SHOW)?$").matches(text)) return photos(true)
        albumOf(text)?.let { a -> return Daily.act(DailyAction.ShowPhotos(false, a), "${a.spoken} açılıyor.", DailyTexts.confirmPhotos()) }
        if (Regex("^(fotograf )?album(ler|leri|lerim|lerimi)( $SHOW)$").matches(text)) return photos(false)
        if (Regex("^(son|en son) (arayani|arayan kisiyi|arayan numarayi) (ara|geri ara)\\w*$").matches(text)) return Daily.act(DailyAction.ShowCalls, DailyTexts.calls(), DailyTexts.confirmCalls())
        if (Regex("^(bana )?(bir )?taksi (cagir\\w*|bul\\w*|lazim|ara|istiyorum)$").matches(text)) return map("taksi durağı")
        nearMe.matchEntire(text)?.let { m -> placeName(command, m.groupValues[2]).let { if (it.length > 2) return map("en yakın $it") } }
        near.matchEntire(text)?.takeIf { Regex("\\bkargom").find(text) == null }?.let { if (it.groupValues[2].isNotEmpty() || it.groupValues[1].isNotEmpty() || it.groupValues[5].isNotEmpty()) return map((if (it.groupValues[2].isEmpty()) "" else "en yakın ") + placeName(command, it.groupValues[4])) }
        SiteSearch.find(command)?.takeIf { tr.yasliasistan.core.llm.InAppSearch.parse(SiteSearch.plain(command.raw), apps.launchableApps()) == null }?.let {
            return Daily.act(DailyAction.OpenSite(it.name, it.url), "${it.name} içinde arıyorum: ${it.query}.", "${it.name} içinde ${it.query} arayayım mı?")
        }
        site(command, apps)?.let { return it }
        SiteSearch.named(command)?.let { (name, url) -> return open(name, url) }
        missingApp(command, apps)?.let { return it }
        return lookUp(t, command.raw)
    }

    /** A letter by e-mail has no number to go to: the mail app is where it is written. */
    fun mail(t: List<String>): Decision? =
        if (t.size <= 6 && Regex("\\b(e ?posta|e ?mail|mail)\\w*\\b").containsMatchIn(t.joinToString(" ")) && t.any { CommandWords.isVerbOf(it, "gonder", "yaz", "at", "yolla") }) thing(PhoneThing.MAIL) else null

    private fun albumOf(text: String): PhotoAlbum? {
        val pic = "(foto|fotograf|resim|resm)\\w*"
        return when {
            Regex("^(galeri\\w* )?ekran (goruntu|resim|resm|foto)(ler|lar)\\w*( klasoru\\w*)? $SHOW$").matches(text) -> PhotoAlbum.SCREENSHOTS
            Regex("^(galeri\\w* |son |yeni )?(sildigim|silinen|silinmis) $pic( (geri getir|geri al|kurtar|bul|$SHOW))\\w*$|^(galeri\\w* |fotograf\\w* )(cop kutu|geri donusum)\\w*( $SHOW)?$").matches(text) -> PhotoAlbum.TRASH
            Regex("^(galeri\\w* )?(indirdigim|indirilen|internetten indirdigim) $pic $SHOW$").matches(text) -> PhotoAlbum.DOWNLOADS
            Regex("^(galeri\\w* )?whatsapp\\w*( gelen)? $pic( klasoru\\w*)? $SHOW$").matches(text) -> PhotoAlbum.WHATSAPP
            Regex("^(galeri\\w* )?kamera (klasor|album)\\w* $SHOW$").matches(text) -> PhotoAlbum.CAMERA
            else -> null
        }
    }

    private fun placeName(command: Command, found: String): String =
        SpokenWords.of(command.raw).words.filter { w -> found.split(' ').any { w.norm.startsWith(it) } }.joinToString(" ") { w -> w.stem.take(found.split(' ').filter { w.norm.startsWith(it) }.maxOf { it.length }.coerceAtMost(w.stem.length)) }.ifEmpty { found }

    private fun thing(x: PhoneThing) = Daily.act(DailyAction.OpenThing(x), DailyTexts.openingThing(x), DailyTexts.openingThing(x))
    private fun move(m: PhoneMove) = Daily.act(DailyAction.Move(m), DailyTexts.move(m), DailyTexts.confirmMove(m))
    private fun photos(latest: Boolean) = Daily.act(DailyAction.ShowPhotos(latest), DailyTexts.photos(latest), DailyTexts.confirmPhotos())
    private fun map(q: String) = DailyAction.Search(SearchPlace.MAP, q).let { Daily.act(it, DailyTexts.search(it), DailyTexts.confirmSearch(it)) }

    private const val MAX_QUESTION = 160
}

/**
 * "Not al: yarın kargo gelecek", "alışveriş listesine süt ve ekmek ekle", "listemde ne var". Kept by the assistant itself
 * on the phone, so it works the same with or without a notes app and never goes to the internet.
 */
internal object NoteIntents {
    private val takeNote = Regex("^(lütfen |bana |şunu |bir |bunu )*(not (al|et|yaz|düş|tut)\\w*|not defteri\\w* yaz|notlar(ım)?a (ekle|yaz))( bakalım| lütfen| misin| mısın)?\\s*[:,.]?\\s*(şunu |bunu )?(.*)$", RegexOption.IGNORE_CASE)
    private val noteLast = Regex("^(.+?)( diye)? (not (al|et|yaz|düş|tut)|notlar(ım)?a (ekle|yaz))( lütfen| misin| mısın)?$", RegexOption.IGNORE_CASE)
    private val show = Regex("(oku|okur|goster|gosterir|ac|acar|bak|bakar|neler var|ne var|ne vardi|neler|soyle|ne yaziyor|var mi|nedir)")
    private val list = "((alisveris|market|pazar) (liste|not)|listem)"

    fun decide(command: Command): Decision? {
        val t = command.tokens
        val text = t.filterNot { it in setOf("lutfen", "bana", "misin", "misiniz", "simdi", "hemen", "bir", "sesli") }.joinToString(" ")
        val shopping = Regex("\\b$list\\w*|\\blisteden\\b|\\blisteye\\b").containsMatchIn(text)
        // Reading, emptying.
        if (Regex("^(benim )?(notlar(im|imi|imda|i)|(son |aldigim )+not(lar|um|umu|u)?(im|imi|i)?|($list)\\w*) $show$|^(($list)\\w*)$|^($list)\\w* $show$").matches(text)) return note(DailyAction.Note.Deed.READ, shopping)
        if (Regex("^(butun |tum )?(notlar(im|imi|i)|($list)\\w*) (hepsini |tamamen |tumunu )?(sil|temizle|bosalt)\\w*$").matches(text)) return note(DailyAction.Note.Deed.CLEAR, shopping)
        if (shopping) return shoppingList(command, text)
        if (Regex("^(yeni not( (olustur|ac|yaz|al|ekle))?|not (al|yaz|tut|ekle|olustur)|not almak istiyorum|not alir)$").matches(text)) return ask(false)
        val raw = command.raw.trim().trimEnd('.', '!')
        val said = takeNote.matchEntire(raw)?.groupValues?.last()?.trim()?.takeIf { it.isNotEmpty() }
            ?: noteLast.matchEntire(raw)?.groupValues?.get(1)?.replace(Regex("^(şunu|bunu|lütfen|bana) ", RegexOption.IGNORE_CASE), "")?.trim()
        return said?.let { note(DailyAction.Note.Deed.ADD, false, listOf(it.take(MAX_TEXT))) }
    }

    private fun shoppingList(command: Command, text: String): Decision? {
        val add = Regex("\\b(ekle|yaz|koy|al)\\w{0,4}$").containsMatchIn(text)
        val take = Regex("\\b(cikar|sil|kaldir|cikart)\\w{0,4}$").containsMatchIn(text)
        if (Regex("^(yeni )?($list)\\w* (yap|hazirla|olustur|yapalim|ekle|yaz|baslat|cikar|tut)\\w*$").matches(text)) return ask(true)
        if (!add && !take) return null
        val words = SpokenWords.of(command.raw).words
        val from = words.indexOfFirst { Regex("^(alisveris|market|pazar|liste)\\w*").containsMatchIn(it.norm) }
        val left = words.filterIndexed { i, w -> i != from && !(i == from + 1 && !words[from].norm.startsWith("liste")) && i != words.lastIndex && w.norm !in setOf("lutfen", "bana", "bir", "sunlari", "bunlari", "sunu", "bunu", "misin", "da", "de") }
        // The commas are lost in single words, so they are read again from the sentence itself.
        val items = split(left.joinToString(" ") { w -> if (Regex(Regex.escape(w.raw) + "\\s*,").containsMatchIn(command.raw)) w.raw + "," else w.raw })
        if (items.isEmpty()) return ask(true)
        return note(if (add) DailyAction.Note.Deed.ADD else DailyAction.Note.Deed.REMOVE, true, items)
    }

    fun split(text: String): List<String> = text.split(Regex("\\s*,\\s*|\\s+ve\\s+|\\s+bir de\\s+|\\s+ile\\s+", RegexOption.IGNORE_CASE)).map { it.trim().trim('.', ',', '!', '?').take(MAX_ITEM) }.filter { it.isNotEmpty() }

    private fun ask(shopping: Boolean) = Decision.Ask(if (shopping) "Listeye ne yazayım?" else "Ne not edeyim?", { a ->
        val said = a.raw.trim().trimEnd('.', '!')
        when {
            Daily.rejected(a) && a.tokens.size <= 3 -> Daily.CANCELLED
            said.isEmpty() -> null
            shopping -> note(DailyAction.Note.Deed.ADD, true, split(said.replace(Regex("\\s+(ekle|yaz|al)$", RegexOption.IGNORE_CASE), "")))
            else -> note(DailyAction.Note.Deed.ADD, false, listOf(said.take(MAX_TEXT)))
        }
    }, 0)

    private fun note(deed: DailyAction.Note.Deed, shopping: Boolean, items: List<String> = emptyList()) =
        DailyAction.Note(deed, shopping, items).let { Daily.act(it, DailyTexts.noting(it), DailyTexts.confirmNote(it)) }

    private const val MAX_TEXT = 500
    private const val MAX_ITEM = 60
}
