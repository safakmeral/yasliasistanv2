package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Command

/**
 * The same wish in other words (28.12.2026): what people say from need ("toplantıdayım", "çok kısık", "bir şey gelmiş
 * mi") turned into the plain sentence the rules already know. Each pattern covers the whole sentence, so nothing said
 * besides it is lost; the plain sentence is then decided, asked and spoken like any other.
 */
internal object OtherWords {
    private const val SHOW = "(ac|goster|bak|bul|getir|gormek istiyorum)\\w*"
    private val soft = setOf("lutfen", "bana", "hemen", "simdi", "misin", "misiniz", "musun", "musunuz", "hadi", "haydi", "bir", "acaba", "ya", "canim", "liva", "levi")

    private val said: List<Pair<Regex, String>> = listOf(
        // Sound.
        Regex("^((cok|biraz) )?(kisik|az geliyor|ses gelmiyor)( (geliyor|cikiyor))?( (hic )?(duyamiyorum|duyulmuyor|duymuyorum))?$") to "sesi aç",
        Regex("^(senin |telefonun |bu )?ses(i|in|iniz)? (cok|fazla|asiri) (yuksek|fazla|acik|cikiyor|geliyor)$") to "sesi kıs",
        Regex("^(yazilari |ekrani )?buyuk (yazi|harf)\\w* (yap|olsun|istiyorum|goster)\\w*$") to "yazıları büyüt",
        Regex("^(evimin|evin) yolunu (bulamiyorum|kaybettim|unuttum|goster)$|^eve donemiyorum$|^evimi bulamiyorum$") to "eve götür",
        Regex("^(kayboldum|yolumu kaybettim|yolumu sasirdim)$") to "neredeyim",
        Regex("^(telefonumda |telefonda |bende )?hangi uygulamalar (var|yuklu)$") to "yüklü uygulamaları göster",
        Regex("^(cok bagiriyor(sun)?|(cok )?bagirma|kulagim agridi( kis)?|(cok )?gurultulu)$") to "sesi kıs",
        Regex("^(toplantidayim|camideyim|dersteyim|sinemadayim|hastanedeyim|bebek uyuyor|uyuyacagim|namazdayim|namaz kilacagim)( (telefonu |telefonumu )?(sessize al|sustur|sessiz yap)\\w*)$") to "telefonu sessize al",
        Regex("^(zil|zilin|telefon|telefonun) ses(i|im|imiz) (cok |biraz )?(az|kisik|dusuk|alcak|cikmiyor)$") to "zil sesini aç",
        Regex("^(ekran\\w* )?(cok |fazla )?parlak (goz\\w* (agriyor|agridi|yaniyor|yoruluyor|kamasiyor))$|^(ekranin )?isigi(ni)? (biraz )?(kis|azalt|dusur)\\w*$") to "parlaklığı azalt",
        Regex("^harita(yi)? (ac|goster)\\w*$") to "haritaları aç",
        Regex("^ekrani (biraz )?(parlat|aydinlat|isikli yap|aydinlik yap|parlak yap|ac biraz)\\w*$|^ekran\\w* (cok |biraz )?(karanlik|los|sonuk|kararmis)$") to "parlaklığı artır",
        Regex("^(ekranin )?isigi(ni)? (biraz )?(artir|arttir|yukselt)\\w*$") to "parlaklığı artır",
        Regex("^gozler(im|imiz) (iyi |pek |cok )?(gormuyor|az goruyor|secemiyor|bozuk)$") to "yazıları büyüt",
        Regex("^(kurdugum|kurulu|acik|butun|tum) (olan )?alarmlar\\w* $SHOW$") to "alarmlarımı göster",
        Regex("^(butun )?bildirim(ler|leri|lerimi) (kapat|sustur|gelmesin|istemiyorum)\\w*$") to "bildirim ayarlarını aç",
        // Pictures of one's own.
        Regex("^(kendi |bizim |benim )?(\\w+(umun|imin|mizin|muzun)|(anne|baba|dede|nine|anneanne|babaanne|hala|teyze|abla|yenge|aile)min) (fotograf|foto|resim|resm)(lar|ler)?\\w* $SHOW$") to "fotoğraflarımı göster",
        Regex("^(dun|bugun|gecen hafta|gecen gun|gecen yil|gecen ay|gecen yaz|bu sabah|az once|demin) (cektigim|cektigimiz|cekilen) (fotograf|foto|resim|resm|video)\\w* $SHOW$") to "fotoğraflarımı göster",
        Regex("^(beni|bizi|kendimi) (cek|cekiver|cekmek istiyorum)$") to "selfie çek",
        // Calls and what came in.
        Regex("^(en )?son kim (aradi|aramis)$|^(son |en son )?(aradigim|arayan) (numara|kisi)\\w* (tekrar |yeniden |geri )?(ara|arar)$|^(tekrar|geri|yeniden) ara$|^(kacirdigim|cevapsiz) (cagri|arama)\\w* (var mi|geri ara)$") to "son aramaları göster",
        Regex("^(kimden|kim) (mesaj|bir sey) (gelmis|geldi|atmis|yazmis|var)$|^(yeni )?(bir )?(sey|mesaj) (gelmis|geldi|var) (mi|mu)$|^(telefona |telefonuma )?(ne|neler) (gelmis|geldi)$|^bana (kim|ne) (yazmis|gelmis)$|^kim (yazmis|yazdi|mesaj atti|mesaj atmis)$") to "bildirimlerimi oku",
        Regex("^(benim |kendi |telefon )+(numaram|numarami)( (kac|ne|nedir|neydi|soyle|goster|kacti))$|^numarami (soyle|goster)$") to "telefon numaram ne",
        // The phone.
        Regex("^(wi ?fi|internet|kablosuz)\\w* (baglanmiyor|baglanamiyorum|cekmiyor|gitti|koptu|kopuyor)$|^(wi ?fi|internet)\\w* (bir turlu )?bagla(n|na|nmak istiyorum)?$") to "wifi ayarlarını aç",
        Regex("^(yeni )?(kulaklik|kulakligimi|kulakligi|hoparloru|akilli saati|akilli saatimi) (bagla|esle|eslestir|baglar)\\w*$|^kulaklik baglanmiyor$") to "bluetooth ayarlarını aç",
        Regex("^(telefonun |telefonumun )?(hafizam?|hafizasi|depolama|bellek)\\w* (dolmus|doldu|dolu|yetmiyor|bitti|bitmis)$|^yer kalma(di|mis)$") to "telefonda ne kadar yer var",
        Regex("^(yazi|yazilar|yazilari|yazi boyutunu) (normal|normale|normal boyuta|eski boyuta)( (yap|olsun|dondur|getir|cevir))\\w*$") to "yazıları eski haline getir",
        Regex("^(telefonun )?yazi (tipi|stili|font)\\w* (degistir|ayarla)\\w*$") to "yazı tipi ayarlarını aç",
        Regex("^(telefonun )?saat(i|ini) (degistir|duzelt|ayarla)\\w*$|^(telefonun )?saat(i)? (yanlis|geri kalmis|ileri gitmis)$") to "saat ayarlarını aç",
        Regex("^(telefon|sistem)\\w* dil\\w* \\w+ (yap|cevir)\\w*$") to "telefonun dilini değiştir",
        Regex("^dil(i|ini) (degistir|ayarla)\\w*$") to "telefonun dilini değiştir",
        Regex("^takvim(i|im|imi)? $SHOW$") to "takvimimi göster",
        Regex("^(bugun |bu aksam |yarin )?(mac var mi|kimin maci var|hangi mac(lar)? var)( (bugun|bu aksam))?$") to "bugün maç saat kaçta",
        Regex("^ekran kilidi(ni)? (kaldir|istemiyorum|iptal et|kapat)\\w*$") to "ekran kilidi ayarlarını aç",
        Regex("^(ceviri|tercume) (yap|yapmak istiyorum|yapar)$") to "google çeviri aç",
        Regex("^beni eve (gotur|ulastir|birak)\\w*$") to "eve götür",
        Regex("^(en )?son kiminle (konustum|gorustum)$|^(en )?son kimi aradim$") to "son aramaları göster",
        Regex("^ilac(larimin)? saatler(im|imi|ini) (goster|soyle|ne|neler|ne zaman)$") to "alarmlarımı göster",
        Regex("^(bu )?ekran\\w* (resm|resim|goruntu|foto)\\w* (al|cek)\\w* (ve |da )?goster\\w*$") to "ekran görüntüsü al",
        Regex("^(video\\w* )?tam ekran(dan|i)? (cik|kapat|kucult)\\w*$") to "geri dön",
        Regex("^(bu )?(sayfa|liste)\\w* (en )?(basina|ustune|tepesine) (git|cik|don)\\w*$") to "en yukarı çık",
        Regex("^(bu )?(sayfa|liste)\\w* (en )?(sonuna|altina|dibine) (git|in|kaydir)\\w*$") to "en alta in",
        Regex("^bildirim (panel|cubug|perde|menu)\\w* (ac|indir|goster)\\w*$") to "bildirimleri göster",
        Regex("^(bana )?(burada|burda|surada)(ki)? (yazan\\w*|yazi\\w*|yaziyi) oku\\w*$|^(bana )?burada ne yaziyor$") to "ekranı oku",
        Regex("^(muzigi|sarkiyi|turkuyu) (ac|baslat|surdur)\\w*$") to "müziğe devam et",
        Regex("^(bana )?(youtube ?(dan|da|den|de)? )?(bir )?(seyler|sey|muzik|sarki) (ac|cal)\\w*$") to "müzik aç",
        Regex("^(hangi uygulama|ne|kim) (en )?(cok )?(pil|sarj|pili|sarji|pilimi|sarjimi) (yemis|yedi|yiyor|harcamis|harcadi|bitirmis|bitirdi)$") to "pilimi bitiren ne",
        Regex("^(sarjim|pilim|telefonun sarji) (niye|nicin|neden) (bu kadar )?(cabuk|hizli|cok) (bitiyor|gidiyor|tukeniyor)$") to "şarjım neden çabuk bitiyor",
        Regex("^telefon(um|u)? (neden|niye|cok) (bu kadar )?(yavas|yavasladi|kasiyor|agir)\\w*$|^(telefonda )?yer acmam (lazim|gerek)$") to "gereksiz dosyaları temizle",
        Regex("^ekran\\w* (hep|surekli) acik (kalsin|kalmasin|tut)$|^ekran\\w* (cok )?(gec|erken|cabuk) (kapaniyor|karariyor|sonuyor)$") to "ekran hemen kapanıyor",
        Regex("^(araba|arac|hoparlor|kulakli[kg]|saat)\\w* baglan$") to "kulaklığı bağla",
        Regex("^(ben )?(su an )?neredeyim( ben)?$|^(burasi|bulundugum yer) neresi$") to "konumumu göster",
        Regex("^(acil durum (numara|kisi|bilgi)\\w*|kan grub\\w*|alerji\\w*) (ekle|kaydet|yaz|degistir)\\w*$") to "sağlık bilgilerimi göster",
        Regex("^klavye\\w* (buyut|kucult|buyuk olsun)\\w*$") to "klavyeyi değiştir",
        Regex("^(benim )?internet(im|imiz)? (neden|niye|nicin) (yok|calismiyor|gelmiyor|cekmiyor|gitti)$") to "internetim yok",
        Regex("^(beni |bana )?(en )?son (kim|kimler) aradi( beni)?$|^(beni )?en son kim aradi$") to "son aramaları göster",
        Regex("^(birini|birisini|bir kisiyi) ara\\w*( istiyorum)?$|^arama yap$") to "ara",
        Regex("^ses (kayit|kayd)\\w*( listem\\w*| dosya\\w*)? (ac|goster|dinle|dinlet|cal|bul)\\w*$") to "ses kaydediciyi aç",
        Regex("^(yarin|bugun|bu hafta) (ne isim var|ne islerim var|isim var mi|programim ne|ne yapacagim|randevum var mi|bir seyim var mi)$") to "takvimde bugün ne var",
        Regex("^netflix\\w*( te| de| da)? (film|dizi|bir sey|bir film|bir dizi) (ac|izle|izlet)\\w*$") to "netflix aç",
        // Around the house and the day.
        Regex("^yarin (semsiye|mont|kaban|hirka|ceket)\\w* (alayim mi|almali miyim|lazim mi|gerekir mi|alsam mi|giyeyim mi|giysem mi)$") to "yarın hava nasıl olacak",
        Regex("^(yanima )?(semsiye|mont|kaban|hirka)\\w* (alayim mi|almali miyim|lazim mi|gerekir mi|alsam mi|giyeyim mi)( bugun)?$|^(bugun )(semsiye|mont|kaban)\\w* (alayim mi|lazim mi|gerekir mi)$") to "bugün hava nasıl olacak",
        Regex("^(bana )?(bugunku |son |gunun |sabah |aksam )?haber(ler|leri|lerini) (oku|okur|soyle|anlat|ozetle|ne)$|^gundemde ne(ler)? var$") to "bugün gündemde neler var",
        Regex("^(\\w+ )?taksi(ci)?(nin)? (duragi\\w* )?(numara|telefon)\\w* (bul|ver|soyle|goster|ne|lazim)$") to "taksi çağır",
        Regex("^(beni )?(en yakin )?hastaneye (gotur|gitmem lazim|gitmek istiyorum)( beni)?$") to "en yakın hastaneye yol tarifi",
    )

    private val surah = Regex("^((?:\\S+ ){1,2}(?:suresi|duası|ilahisi)|ezan|kuran|kur'an)(?:ni|sini|yi|i|ı|'ı)? (?:aç|oku|okut|çal|dinlet|açar mısın|okur musun)$", RegexOption.IGNORE_CASE)
    private val filling = Regex("^(en yakin|yakinda|yakinlarda|buralarda|yakinimda) (bir )?(benzinci|petrol|tuvalet|manav|kasap|pastane|market|bakkal|eczane|cami|kafe|lokanta|firin|atm|otopark|park)\\w{0,2}( (var mi|nerede|neresi|bul|goster|ara))?$")
    private val nature = Regex("^((?:yağmur|deniz|dalga|kuş|rüzgar|orman|şömine|su|doğa|şelale) ses)(?:i|leri|ini|lerini) (?:aç|çal|dinlet|koy|açar mısın|dinlemek istiyorum)$", RegexOption.IGNORE_CASE)
    private val channel = Regex("^(trt ?(?:1|bir|haber|spor|çocuk|belgesel|müzik|türk)|atv|kanal d|kanal 7|show tv|star tv|tv ?8|now tv|fox tv|ntv|habertürk|cnn türk|halk tv|sözcü tv|tgrt haber|a haber|beyaz tv|teve 2)(?:'?[yn]?[iıuü])? (?:kanalını )?(?:aç|izle|izlet|göster|koy|açar mısın|izlemek istiyorum)$", RegexOption.IGNORE_CASE)
    private val forChild = Regex("^(?:bebe|torun|çocu|yavru|kız|oğl)\\S* (?:için )?(?:bir )?(ninni|çizgi film|masal|çocuk şarkısı) (?:aç|çal|izlet|koy|dinlet|açar mısın)$", RegexOption.IGNORE_CASE)
    private val patterns = Regex("^(\\S+(?: \\S+){0,3} (?:model|örne|desen)(?:leri|kleri|i|ği)?)(?: (?:göster|bul|bak|ara|gösterir misin))?$", RegexOption.IGNORE_CASE)
    private val talkTo = Regex("^(?:ben )?(\\S+(?: \\S+){0,2}?)(?:['’]?(?:yla|yle|la|le)| ile) (?:telefonda |biraz |hemen )?(?:konuşmak|görüşmek) istiyorum$", RegexOption.IGNORE_CASE)
    private val nobody = setOf("senin", "sizin", "seninle", "onun", "biri", "biriy", "kimse", "kimsey", "bun", "insan", "yapay zeka", "herkes", "kendim")
    private val travel = Regex("^((?:\\S+ ){1,5}(?:bilet|otel|tatil|pansiyon|uçuş)\\S*) (?:bul|bak|ara|göster|bakar mısın|bulur musun)$", RegexOption.IGNORE_CASE)
    private val radio = Regex("^((?:\\S+ ){1,3}(?:radyo|fm))(?:su|sunu|yu|'yu|'yi)? (?:aç|çal|dinle|dinlet|açar mısın|dinlemek istiyorum)$", RegexOption.IGNORE_CASE)

    private val NAMES = mapOf("benzinci" to "benzin istasyonu", "petrol" to "benzin istasyonu", "firin" to "fırın", "atm" to "ATM")

    /** The plain sentence for [command]; null = it is said plainly already, or is not known here. */
    fun plain(command: Command): Command? {
        if (command.tokens.size > 8) return null
        val text = command.tokens.filterNot { it in soft }.joinToString(" ")
        said.firstOrNull { it.first.matches(text) }?.let { return Command(it.second) }
        filling.matchEntire(text)?.let { m -> return Command("haritada en yakın ${NAMES[m.groupValues[3]] ?: m.groupValues[3]} ara") }
        val raw = command.raw.trim().trimEnd('.', '!', '?')
        nature.matchEntire(raw)?.let { return Command("youtube'dan ${it.groupValues[1]}i çal") }
        channel.matchEntire(raw)?.let { return Command("youtube'dan ${it.groupValues[1]} canlı yayın izlet") }
        forChild.matchEntire(raw)?.let { return Command("youtube'dan ${it.groupValues[1]} aç") }
        patterns.matchEntire(raw)?.takeIf { command.tokens.none { t -> t.startsWith("telefon") } }?.let { return Command("${it.groupValues[1]} resimlerini göster") }
        surah.matchEntire(raw)?.let { return Command("${it.groupValues[1]} dinlemek istiyorum") }
        talkTo.matchEntire(raw)?.takeIf { tr.yasliasistan.core.text.TurkishText.normalize(it.groupValues[1]).let { n -> n !in nobody && !n.startsWith("bir ") } }?.let { return Command("${it.groupValues[1]}'i ara") }
        travel.matchEntire(raw)?.takeIf { command.tokens.none { t -> t.startsWith("yakin") || t == "youtube" || t.startsWith("harita") || t.endsWith("imi") || t.endsWith("imin") } }?.let { return Command("google'da ${it.groupValues[1]} ara") }
        radio.matchEntire(raw)?.let { return Command("youtube'dan ${it.groupValues[1]} canlı yayın çal") }
        return null
    }
}
