package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.asr.TurkishNumbers
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.text.TurkishText

/** Emergency, calling a said number, new contact, call list, searches and weather without an app (B2). */
internal object ReachIntents {

    fun decide(command: Command, apps: InstalledAppsSource): Decision? =
        callNumber(command) ?: calls(command.tokens) ?: addContact(command) ?: downloads(command.tokens) ?: listen(command, apps) ?: singer(command, apps) ?: search(command) ?: weather(command, apps)

    // --- Emergency -------------------------------------------------------------------------------

    private val help = setOf(
        "yardim", "yardima", "acil", "acilen", "durum", "durumu", "var", "edin", "et", "eden", "yok", "mu", "ihtiyacim", "lazim", "gerek", "gerekiyor", "istiyorum",
        "cagir", "cagirin", "cagirir", "cagirsana", "gonder", "gonderin", "gelsin", "ara", "arar", "arayin", "arayalim", "arasana", "cok", "kotuyum", "kotu", "servis", "servisi", "servisini", "hatti", "hattini", "numarasi", "numarasini",
        "eve", "buraya", "kurtarin", "kurtar", "geciriyorum", "galiba", "allah", "askina",
    )
    private val rescuers = Regex("^(ambulans|cankurtaran|polis|polisi|itfaiye|itfaiyeyi|jandarma|jandarmayi|ambulansi|zabita)$")
    private val danger = Regex(
        "\\bkalp krizi gecir\\w*|\\bdustum\\b.*\\byardim\\w*|\\byardim\\w*\\b.*\\bdustum\\b|\\bbayildi\\b.*\\b(yardim|nefes)\\w*|\\bnefes al(amiyorum|amiyom)\\b|\\b(dustum|yere dustum)\\b.*\\bkalkami\\w*|\\bbayil(iyorum|acagim)\\b|\\bfelc gecir\\w*|\\bgaz (koku\\w*|kaca\\w*|sizi\\w*)( var)?\\b|\\bevde yangin\\b|\\byangin (var|cikti)\\b|\\b(eve|evime|iceri) hirsiz girdi\\b|\\bgogsum (cok )?(agriyor|sikisiyor)\\b",
    )

    /** A help call opens the emergency page at once; it never dials by itself. */
    fun emergency(t: List<String>): Decision? {
        val text = TurkishNumbers.toDigits(t).joinToString(" ").replace(Regex("\\b1 12\\b|\\b11 2\\b|\\b100 12\\b"), "112")
        val words = text.split(' ')
        fun known(w: String) = w in help || Daily.isPolite(w)
        val number = words.any { it in setOf("112", "155", "110", "156") }
        val cry = words.any { it.startsWith("imdat") }
        val rescue = words.any(rescuers::matches)
        val hit = when {
            danger.containsMatchIn(text) -> words.size <= 8
            cry -> words.all { known(it) || it.startsWith("imdat") }
            number -> words.all { known(it) || it in setOf("112", "155", "110", "156") || rescuers.matches(it) } &&
                (words.size == 1 || words.any { it.startsWith("ara") || it.startsWith("cagir") || it == "yardim" || it == "acil" })
            rescue -> words.all { known(it) || rescuers.matches(it) } &&
                words.any { it.startsWith("ara") || it.startsWith("cagir") || it in setOf("lazim", "gelsin", "gonder", "gonderin", "gerek", "gerekiyor", "ihtiyacim", "imdat", "yardim") }
            else -> words.all(::known) && (("yardim" in words && words.any { it == "acil" || it == "edin" || it == "cagir" || it == "cagirin" || it == "imdat" }) || (("acil" in words || "acilen" in words) && ("servis" in words || "servisi" in words || "durum" in words)))
        }
        return if (hit) Daily.act(DailyAction.Emergency, DailyTexts.emergency(), DailyTexts.confirmEmergency()) else null
    }

    // --- Numbers ---------------------------------------------------------------------------------

    private val writtenNumber = Regex("(?<![\\p{L}\\d])\\+?\\d[\\d ()./-]*\\d")

    /** The digits said or written in the command, with the words left; null = no number of 3+ digits. */
    private fun numberIn(raw: String): Pair<String, String>? {
        writtenNumber.findAll(raw).maxByOrNull { it.value.count(Char::isDigit) }?.let { m ->
            val digits = m.value.filter(Char::isDigit)
            if (digits.length >= MIN_DIGITS) return (if (m.value.startsWith("+")) "+$digits" else digits) to raw.removeRange(m.range).replace(Regex("['’]\\p{L}+"), " ")
        }
        // "sıfır beş yüz otuz iki ..." said in words.
        val digits = TurkishNumbers.toDigits(TurkishText.tokens(raw))
        val from = digits.indexOfFirst { it.all(Char::isDigit) }
        if (from < 0) return null
        val run = digits.drop(from).takeWhile { it.all(Char::isDigit) }
        val number = run.joinToString("")
        return if (number.length >= MIN_DIGITS) number to (digits.take(from) + digits.drop(from + run.size)).joinToString(" ") else null
    }

    private fun isNumberWord(w: String) = w.startsWith("numara") || w.startsWith("telefon") || w == "nolu" || w == "no" || w == "hatti" || w == "hattini"

    private fun callNumber(command: Command): Decision? {
        if (command.tokens.none(CommandWords::isCallVerb)) return null
        val (number, rest) = numberIn(command.raw) ?: return null
        val left = TurkishText.tokens(rest).filterNot { CommandWords.isCallVerb(it) || Daily.isPolite(it) || isNumberWord(it) || it in setOf("i", "u", "yi", "yu", "e", "a", "ye", "ya") }
        if (left.isNotEmpty() || number.length > MAX_DIGITS) return null
        return Daily.act(DailyAction.CallNumber(number), DailyTexts.callingNumber(), DailyTexts.confirmCallNumber(number))
    }

    private fun calls(t: List<String>): Decision? {
        val text = t.joinToString(" ")
        val thing = Regex("\\b(cevapsiz|kacan|kacirdigim|gelen|giden|son|arama|telefon)? ?(arama gecmis\\w*|arama kay\\w*|arama(lar|larim|larimi|lari|lara|larima)?|cagri(lar|larim|larimi|lari)?)\\b")
        val who = Regex("\\b(kim|kimler) (beni |bizi )?(aradi|aramis|ariyor)\\b|\\b(beni|bizi) (kim|kimler) (aradi|aramis)\\b|\\barayan (var|oldu|olmus|kim|kimdi)\\b")
        val m = who.find(text) ?: thing.find(text)?.takeIf { it.value.trim() !in setOf("arama", "telefon arama") } ?: return null
        val glue = setOf("goster", "gosterir", "ac", "acar", "bak", "bakar", "listele", "var", "bakayim", "kimden", "kim", "neler", "oldu", "gormek", "bugun", "telefonda", "gecmisi", "gecmisini", "kayitlari", "kayitlarini", "listesi", "listesini", "az", "once", "demin")
        val ok = text.removeRange(m.range).split(' ').all { it.isEmpty() || Daily.isPolite(it) || it in glue }
        return if (ok) Daily.act(DailyAction.ShowCalls, DailyTexts.calls(), DailyTexts.confirmCalls()) else null
    }

    private fun addContact(command: Command): Decision? {
        val t = command.tokens
        val save = t.any { CommandWords.isVerbOf(it, "kaydet", "ekle", "yaz") || it == "kayit" }
        val book = t.any { it.startsWith("rehber") || it.startsWith("kisi") }
        val found = numberIn(command.raw)
        val number = found?.first?.takeIf { it.trimStart('+').length in 7..MAX_DIGITS }
        val noun = t.any(::isNumberWord)
        if (!save || !(book || (number != null) || (noun && t.any { CommandWords.isVerbOf(it, "kaydet") }))) return null
        if (t.any { CommandWords.isVerbOf(it, "yaz") } && !book) return null
        // "Telefonun ekranını kaydet" is about a picture or a film of it.
        if (!book && t.any { Regex("^(ekran|video|sayfa|resim|resm|foto|ses|dosya|belge|sifre|konum|adres|bunu)\\w*$").matches(it) }) return null
        val name = SpokenWords.of(found?.second ?: command.raw).words.filterNot { w ->
            w.norm.split(' ').any {
                CommandWords.isVerbOf(it, "kaydet", "ekle", "yaz") || it.startsWith("rehber") || it.startsWith("kisi") || isNumberWord(it) || Daily.isPolite(it) ||
                    it in setOf("kayit", "et", "eder", "yeni", "olarak", "diye", "adiyla", "ismiyle", "adi", "ismi", "listesine", "listeme", "i", "u", "yi", "yu", "ni", "nu")
            }
        }.joinToString(" ") { it.stem }.trim().take(MAX_NAME)
        if (name.split(' ').size > 4) return null
        val n = name.takeIf(String::isNotEmpty)
        return Daily.act(DailyAction.AddContact(n, number), DailyTexts.addContact(n), DailyTexts.confirmAddContact())
    }

    // --- Downloads -------------------------------------------------------------------------------

    private fun isDownload(w: String) = w.startsWith("indirilen") || w.startsWith("indirdik") || w.startsWith("indirdig") || w.startsWith("indirmeler")

    private val downloadGlue = Regex("^(klasor|dosya|belge|telefon|pdf|evrak)\\w*$|^(son|en|ac|acar|acsana|goster|gosterir|gir|bak|bakar|bul|bulur|nerede|nerde|var|neler|sey|seyler|seyleri|icine|icini|acabilir|gorebilir|gormek|bakmak|girmek|acmak)$")

    private fun downloads(t: List<String>): Decision? =
        if (t.any(::isDownload) && t.all { isDownload(it) || Daily.isPolite(it) || downloadGlue.matches(it) }) {
            Daily.act(DailyAction.ShowDownloads, DailyTexts.downloads(), DailyTexts.confirmDownloads())
        } else {
            null
        }

    // --- Music and videos ------------------------------------------------------------------------

    private val hearWords = setOf("dinlemek", "dinleyeyim", "dinleyelim", "dinlesem", "dinleyebilir", "calar", "calsana", "calabilir", "calarmisin", "caliver", "dinletir", "dinletsene")
    private val watchWords = setOf("izlemek", "izleyeyim", "izleyelim", "izlesem", "izleyebilir", "seyretmek", "seyredeyim", "seyredelim", "izletir", "izletsene")
    private fun isHear(w: String) = w in hearWords || CommandWords.isVerbOf(w, "cal", "dinlet", "dinle")
    private fun isWatch(w: String) = w in watchWords || CommandWords.isVerbOf(w, "izlet", "izle", "seyret", "oynat")
    private fun isSong(w: String) = Regex("^(sarki|turku|muzik|ilahi|ezgi|melodi)\\w*$").matches(w)
    private fun isVideo(w: String) = Regex("^(video|klip)\\w*$").matches(w)
    private fun isTurnOn(w: String) = CommandWords.isVerbOf(w, "ac", "koy", "baslat") || w in setOf("acar", "acsana", "acabilir", "koyar", "koysana")

    /** Things that ring or play but are not on YouTube. */
    private val notMedia = Regex("^(alarm|zil|telefon|saat|mesaj|kapi|korna|radyo|ses|galeri|foto|resim|resm|kamera|cektig|hatirlat|bildirim|gecmis|indirdig|pdf|dosya|belge)\\w*$")

    /**
     * "Müslüm Gürses dinlemek istiyorum", "bana bir türkü çal", "YouTube'dan Neşet Ertaş aç": the song or
     * video itself is wanted, so it is played, not only searched. Another app named in the command
     * ("Spotify'dan çal") is not ours.
     */
    private fun listen(command: Command, apps: InstalledAppsSource): Decision? {
        val t = command.tokens
        if (t.first() == "hayir") return null // a correction, not a title
        val tube = t.any(::isYouTube)
        val hear = t.any(::isHear)
        val watch = t.any(::isWatch)
        val media = t.any(::isSong) || t.any(::isVideo) || tube
        if (!hear && !watch && !(media && t.any(::isTurnOn))) return null
        if (t.any(notMedia::matches) || t.size > MAX_LISTEN_WORDS || t.any { it.startsWith("durdur") || it.startsWith("kapat") || it.startsWith("gecmis") }) return null
        val said = SpokenWords.of(command.raw).words
        if (namesOtherApp(t, apps)) return null
        // "Netflix'te dizi izlemek istiyorum": that app is meant; what to watch is chosen there.
        if (!tube) t.firstOrNull { STREAMS.matches(it) }?.let { app ->
            val rest = Daily.rest(t).filterNot { it == app || isWatch(it) || isHear(it) || isTurnOn(it) || it in setOf("istiyorum", "da", "de", "ta", "te", "dan", "den", "bir", "sey", "seyler", "dizi", "film", "mac", "muzik", "sarki") }
            val open = Command(app.replace(Regex("(d[ae]|t[ae])n?$"), "") + " aç")
            return if (rest.isEmpty()) tr.yasliasistan.core.decision.rules.OpenAppRule(apps).apply(open) ?: MoreIntents.missingApp(open, apps) else null
        }
        val q = playQuery(said)
        val seen = watch || (t.any(::isVideo) && !hear)
        if (q.isEmpty()) {
            // "YouTube'u aç" is an app; "müzik aç" lacks the subject.
            if (tube && !hear && !watch) return null
            // "Bana bir türkü aç": something of that kind plays at once; "hayır, Neşet Ertaş aç" changes it.
            if (!seen) anyOf(t)?.let { return play(it, watch = false) }
            return Decision.Ask(DailyTexts.askPlay(seen), { answerPlay(it, seen) }, 0)
        }
        return play(q, seen)
    }

    private fun anyOf(t: List<String>): String? = when {
        t.any { it.startsWith("turku") } -> "en güzel türküler"
        t.any { it.startsWith("ilahi") } -> "en güzel ilahiler"
        t.any { it.startsWith("sarki") || it.startsWith("muzik") } -> "en sevilen türkçe şarkılar"
        else -> null
    }

    /**
     * The name alone, or "... aç": "müslüm gürses", "müslüm gürses aç", "kurtlar vadisi aç". A known singer is
     * played at once; other words are asked about first, and only when they cannot mean the phone itself.
     */
    private fun singer(command: Command, apps: InstalledAppsSource): Decision? {
        val t = command.tokens
        val open = t.any(::isTurnOn)
        if (t.any { Regex("^(instagram|facebook|tiktok|twitter|whatsapp)\\w*$").matches(it) }) return null
        // "TRT 1 canlı aç": the broadcast itself.
        if (open && t.size in 3..6 && t.any { it == "canli" } && t.none { it.startsWith("konum") || it.startsWith("instagram") || it.startsWith("altyazi") || notMedia.matches(it) }) {
            val q = playQuery(SpokenWords.of(command.raw).words)
            if (q.isNotEmpty()) return play(if ("yayin" in TurkishText.normalize(q)) q else "$q yayın", watch = true)
        }
        val name = Daily.rest(t).filterNot { isTurnOn(it) || it == "istiyorum" || isSong(it) || isVideo(it) }
        MediaNames.find(name)?.let { known ->
            // One word may also be somebody's name: "Yalın", "Nilüfer".
            val sure = name.size > 1
            if (!sure && !open) return null
            return play(known, watch = false, certain = sure)
        }
        if (!open || "hayir" in t || name.size !in 2..4 || name.any { it.length < 3 || it in HOUSEHOLD || it.any(Char::isDigit) || aboutPhone.containsMatchIn(it) }) return null
        // "İlk haberi aç", "ikinci sonucu aç" mean something on the screen.
        if (name.first() in PLACED) return null
        // "Çalışma masasını aç" names a thing; a title is said without that ending.
        if (name.last().length > 4 && accusative.containsMatchIn(name.last())) return null
        if (tr.yasliasistan.core.decision.rules.AppNameMatcher.match(name.joinToString(""), apps.launchableApps()).apps.isNotEmpty()) return null
        val q = playQuery(SpokenWords.of(command.raw).words)
        // "Eski türk filmleri", "uyku müziği": the words themselves say what it is.
        val plain = t.any { Regex("^(film|muzig|muzik|dizi|turku|ninni|ilahi|konser|belgesel|masal|klib|klip|roman|marsi|marslari)\\w*$").matches(it) } || "canli yayin" in t.joinToString(" ")
        return if (q.isEmpty()) null else play(q, watch = false, certain = plain)
    }

    private val PLACED = setOf("ilk", "birinci", "ikinci", "ucuncu", "dorduncu", "besinci", "son", "sonraki", "siradaki", "onceki", "alttaki", "ustteki", "ortadaki", "sagdaki", "soldaki", "diger", "obur", "oteki", "bastaki", "ekrandaki", "listedeki")
    /** Said to somebody in the room, not a title. */
    private val HOUSEHOLD = setOf("cay", "cayi", "kahve", "kahveyi", "yemek", "yemegi", "sofra", "sofrayi", "su", "suyu", "corba", "corbayi", "tuz", "ekmek", "ekmegi", "hanim", "bey", "anne", "baba")
    private val accusative = Regex("[yn][iu]$")
    private val aboutPhone = Regex(
        "^(sohbet|konusma|ayar|menu|ekran|klavye|depolama|hafiza|bellek|pil|sarj|guncelle|yazilim|bilgi|uygulama|numara|rehber|kisi|arama|mesaj|bildirim|parola|sifre|kilit|parmak|yuz|dil|tarih|saat|" +
            "hesap|tasarruf|sayfa|klasor|dosya|belge|sekme|site|kapi|pencere|televizyon|radyo|lamba|isik|klima|musluk|ocak|firin|perde|mod|modu|sim|hat|hiz|nokta|erisim|baglanti|paylas|" +
            "ses|zil|titres|alarm|gecmis|foto|resim|galeri|kamera|harita|konum|internet|veri|wifi|bluetooth|yazi|punto|tema|arka|duvar|widget|simge|asistan|yardim|not|takvim|hava|telefon)\\w*$",
    )

    private fun namesOtherApp(t: List<String>, apps: InstalledAppsSource): Boolean = apps.launchableApps().any { a ->
        val name = TurkishText.tokens(a.label)
        !isYouTube(name.firstOrNull().orEmpty()) && name.size == 1 && name[0].length >= 4 && !isSong(name[0]) && !isVideo(name[0]) &&
            t.any { it == name[0] || (it.startsWith(name[0]) && it.length <= name[0].length + 4 && it.drop(name[0].length).let { e -> e in appEndings }) }
    }

    private val STREAMS = Regex("^(netflix|blutv|exxen|gain|disney|mubi|puhu|puhutv|spotify|deezer|fizy|tabii)(d[ae]|t[ae])?n?$")
    private val appEndings = setOf("da", "de", "dan", "den", "ta", "te", "tan", "ten", " da", " de", " dan", " den", " ta", " te", " tan", " ten")

    private fun playQuery(words: List<SpokenWords.Word>): String {
        val left = words.filterNot { w -> w.norm.split(' ').any { it.startsWith("uygulama") || isYouTube(it) || isHear(it) || isWatch(it) || isTurnOn(it) } || w.norm in setOf("biraz", "bana", "bize", "birazcik") }
            .dropWhile { Daily.isPolite(it.norm) }.dropLastWhile { Daily.isPolite(it.norm) }
        // "Bir şarkı", "müzik" alone say nothing to look for.
        if (left.all { Daily.isPolite(it.norm) || isSong(it.norm) || isVideo(it.norm) }) return ""
        return left.joinToString(" ") { w -> if (w.ending in appEndings || w.ending in setOf("i", "u", "yi", "yu", "in", "un", "nin", "nun")) w.stem else w.raw }.take(MAX_QUERY)
    }

    private fun play(query: String, watch: Boolean, certain: Boolean = true): Decision {
        val p = DailyAction.Play(query, watch)
        return Daily.act(p, DailyTexts.play(p), DailyTexts.confirmPlay(p), certain)
    }

    private fun answerPlay(answer: Command, watch: Boolean): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val said = SpokenWords.of(answer.raw).words
        val q = playQuery(said).ifEmpty { said.joinToString(" ") { it.raw } }
        return if (q.isEmpty()) null else play(q.take(MAX_QUERY), watch)
    }

    private val channelWish = Regex("^(?:youtube\\S* )?(.{2,40}?)(?:['’][ıiuü]n|['’]n[ıiuü]n)? (?:youtube |yutub )?kanal(?:ı|i|ına|ina|ını|ini) (?:aç|gir|git|göster|bul|getir|açar mısın|girer misin|gösterir misin)$", RegexOption.IGNORE_CASE)
    private val noChannel = Regex("\\b(bu|su|o|baska|diger|obur|sonraki|onceki|ilk|son|radyo|televizyon|tv|haber|whatsapp|telegram|instagram|bildirim|abone|hangi|bir)$")

    /** "YouTube'da Barış Özcan kanalına gir": the page of the channel itself. */
    fun channel(command: Command): Decision? {
        val name = channelWish.matchEntire(command.raw.trim().trimEnd('.', '!', '?'))?.groupValues?.get(1)?.trim() ?: return null
        if (TurkishText.tokens(name).size > 5 || (noChannel.containsMatchIn(TurkishText.normalize(name)) && " " !in name)) return null
        val p = DailyAction.Play(name, watch = false, channel = true)
        return Daily.act(p, DailyTexts.play(p), DailyTexts.confirmPlay(p))
    }

    // --- Searches --------------------------------------------------------------------------------

    private fun isYouTube(w: String) = w.startsWith("youtub") || w.startsWith("yutub") || w.startsWith("yutup") || w.startsWith("youtup")
    private fun isMap(w: String) = w.startsWith("harita") || w == "maps" || w == "mapste" || w == "navigasyon" || w == "navigasyonda"
    private fun isWeb(w: String) = w.startsWith("internet") || w.startsWith("google") || w.startsWith("gogil") || w.startsWith("gugil") || w.startsWith("gugl") || w == "netten" || w == "nette" || w.startsWith("chrome")
    private fun isSearchVerb(w: String) = CommandWords.isVerbOf(w, "ara", "bul", "arat", "arastir", "bak", "sorgula", "goster") || w == "aratir" || w == "bakar" || w == "buluver"
    private fun isPlayVerb(w: String) = isSearchVerb(w) || CommandWords.isVerbOf(w, "ac", "cal", "oynat", "izle", "dinle", "koy", "izlet", "dinlet") || w in setOf("izlemek", "dinlemek", "izleyeyim", "izleyelim", "dinleyeyim", "dinleyelim")

    private val places = Regex("^(eczane|hastane|market|cami|postane|ptt|park|bakkal|durak|duragi|otobus|metro|benzinlik|benzinci|restoran|lokanta|atm|karakol|firin|manav|kasap|berber|kuafor|saglik|ocagi|banka|noter|kafe|tuvalet|taksi|pastane|belediye|muhtarlik|avm|otopark|okul|kutuphane|disci|doktor)\\w*$")

    private fun search(command: Command): Decision? {
        val t = command.tokens
        // "Bu resmi Google'da ara", "benzer resimleri ara": the picture in front is meant, words cannot look for it.
        if (t.any(::isPicture) && t.any { it == "bu" || it == "benzer" }) return null
        val words = SpokenWords.of(command.raw).words
        images(t, words)?.let { return it }
        if (t.any(::isYouTube)) {
            if (t.none(::isPlayVerb) || t.first() == "hayir") return null
            val q = query(words) { isYouTube(it) || isPlayVerb(it) || it == "videosu" && false }
            // "YouTube'u aç" is an app; "YouTube'da ara" lacks the subject.
            if (q.isEmpty()) return if (t.any { CommandWords.isVerbOf(it, "ara", "bul") }) ask(SearchPlace.YOUTUBE) else null
            return act(SearchPlace.YOUTUBE, q)
        }
        route(command, words)?.let { return it }
        if (t.any(::isMap)) {
            if (t.none(::isSearchVerb) && t.none { it == "nerede" || it == "nerde" }) return null
            val q = query(words) { isMap(it) || isSearchVerb(it) || it == "nerede" || it == "nerde" || it == "google" || it == "yerini" }
            if (q.isEmpty()) return if (t.any { CommandWords.isVerbOf(it, "ara", "bul") }) ask(SearchPlace.MAP) else null
            return act(SearchPlace.MAP, q)
        }
        val near = "en yakin" in command.normalized || "yakinlarda" in t || "yakinimda" in t || "yakindaki" in t || "nobetci" in t
        val where = t.any { it == "nerede" || it == "nerde" || it == "nerededir" || it == "neresi" || it == "var" } || t.any { CommandWords.isVerbOf(it, "bul", "goster", "ara") }
        if (t.any(places::matches) && where && (near || t.any { it == "nerede" || it == "nerde" })) {
            val q = query(words) { it == "nerede" || it == "nerde" || it == "nerededir" || it == "neresi" || it == "var" || CommandWords.isVerbOf(it, "bul", "goster", "ara") }
            return if (q.isEmpty() || t.size > 9) null else act(SearchPlace.MAP, q)
        }
        if (t.any(::isWeb)) {
            if (t.none { CommandWords.isVerbOf(it, "ara", "bul", "arat", "arastir", "bak", "sorgula", "yaz") || it == "aratir" }) return null
            val q = query(words) { isWeb(it) || isSearchVerb(it) || CommandWords.isVerbOf(it, "yaz") }
            return if (q.isEmpty()) ask(SearchPlace.WEB) else act(SearchPlace.WEB, q)
        }
        return null
    }

    private fun isPicture(w: String) = Regex("^(resim|resmi|resimler\\w*|resimleri\\w*|resmini|fotograf\\w*|foto|fotosu\\w*|gorsel\\w*)$").matches(w)

    /** "Google'dan gül resmi göster", "kedi resimleri bul": pictures of a thing, from the internet. Own photos were read before. */
    private fun images(t: List<String>, words: List<SpokenWords.Word>): Decision? {
        if (t.none(::isPicture) || t.any(::isYouTube)) return null
        // "Buna benzer resimleri bul", "geçen yazki fotoğraflar": about the picture in front or the user's own ones.
        if (t.any { it == "benzer" || it == "gecen" || it == "dunku" || it == "bugunku" || it == "bu" || it == "eski" || it == "cektigim" || it == "cektigimiz" }) return null
        val web = t.any(::isWeb)
        val show = t.any { isSearchVerb(it) || CommandWords.isVerbOf(it, "ac", "cikar") || it == "gormek" || it == "goreyim" }
        if (!show || t.size > 10 || t.any { it.startsWith("galeri") || it.startsWith("cek") || it.startsWith("telefon") || it.startsWith("album") || it.startsWith("whatsap") || it == "son" || it.startsWith("silinen") || it.startsWith("sildig") || it.endsWith("umun") || it.endsWith("imin") || Regex("^(foto\\w*|resim\\w*)(lar|ler)(im|imi|imda|da|de|imde|imin)$").matches(it) }) return null
        val left = words.filterNot { w -> w.norm.split(' ').any { isPicture(it) || isWeb(it) || isSearchVerb(it) || CommandWords.isVerbOf(it, "ac", "cikar") || it == "gormek" || it == "goreyim" } }
            .dropWhile { Daily.isPolite(it.norm) }.dropLastWhile { Daily.isPolite(it.norm) }
        // "Ayşe'nin resmini göster": a person's picture is on this phone, not on the internet.
        if (left.isEmpty()) return if (web) ask(SearchPlace.IMAGES) else null
        if (!web && left.any { it.ending in setOf("in", "un", "nin", "nun", "im", "um") }) return null
        return act(SearchPlace.IMAGES, left.joinToString(" ") { it.raw }.take(MAX_QUERY))
    }

    private val routeTail = Regex("\\b(yol tarif\\w*( (ver|al|goster|ac)\\w*)?|yolu(nu)? (tarif et|goster|bul|ac)\\w*|nasil (giderim|gidebilirim|gidilir|gidecegim|gideriz|gidiyoruz|varirim)|gitmek istiyorum|yolu goster\\w*|navigasyon\\w* (ac|baslat)\\w*|beni gotur\\w*|gotur beni)\\b")

    private fun route(command: Command, words: List<SpokenWords.Word>): Decision? {
        val m = routeTail.find(command.normalized) ?: return null
        val tail = m.value.split(' ').toSet()
        val used = tail + setOf("giden", "nasil", "haritada", "haritadan", "otobusle", "metroyla", "arabayla", "araba ile", "otobus", "ile", "taksiyle", "tramvayla", "trenle", "yuruyerek", "yaya", "vapurla", "minibusle", "buradan", "burdan", "bulundugum", "yerden", "ver", "goster", "al", "ac", "istiyorum", "oraya")
        val left = words.filterNot { w -> w.norm.split(' ').all { it in used || Daily.isPolite(it) || isMap(it) } }
        if (left.isEmpty()) return ask(SearchPlace.ROUTE)
        if (left.size > 6) return null
        // "ayarlara nasıl giderim" is about the phone.
        if (left.any { it.norm.startsWith("ayar") || it.norm.startsWith("menu") || it.norm.startsWith("ekran") }) return null
        return act(SearchPlace.ROUTE, (left.dropLast(1).map { it.raw } + undative(left.last())).joinToString(" "))
    }

    /** "Taksim'e" -> "Taksim", "hastaneye" -> "hastane": maps look for the bare name. */
    private fun undative(w: SpokenWords.Word): String {
        if (w.stem != w.raw) return w.stem
        val raw = w.raw
        val n = w.norm
        return when {
            n.length > 4 && (n.endsWith("ye") || n.endsWith("ya")) && n[n.length - 3] in "aeiou" -> raw.dropLast(2)
            n == "eve" -> "ev"
            n.length > 4 && (n.endsWith("e") || n.endsWith("a")) && n[n.length - 2] !in "aeiou" -> raw.dropLast(1)
            else -> raw
        }
    }

    /** The words to look for: everything except [drop] words, and polite words at the edges. */
    private fun query(words: List<SpokenWords.Word>, drop: (String) -> Boolean): String =
        words.filterNot { w -> w.norm.split(' ').any(drop) }
            .dropWhile { Daily.isPolite(it.norm) }
            .dropLastWhile { Daily.isPolite(it.norm) }
            .joinToString(" ") { it.raw }.take(MAX_QUERY)

    private fun act(place: SearchPlace, query: String): Decision {
        val s = DailyAction.Search(place, query)
        return Daily.act(s, DailyTexts.search(s), DailyTexts.confirmSearch(s))
    }

    private fun ask(place: SearchPlace) = Decision.Ask(DailyTexts.askQuery(place), { answer(it, place) }, 0)

    private fun answer(answer: Command, place: SearchPlace): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val words = SpokenWords.of(answer.raw).words.dropWhile { Daily.isPolite(it.norm) }
            .dropLastWhile { Daily.isPolite(it.norm) || isSearchVerb(it.norm) || it.norm == "gitmek" }
        if (words.isEmpty()) return null
        val q = if (place == SearchPlace.ROUTE) (words.dropLast(1).map { it.raw } + undative(words.last())).joinToString(" ") else words.joinToString(" ") { it.raw }
        return act(place, q.take(MAX_QUERY))
    }

    // --- Weather ---------------------------------------------------------------------------------

    private val sky = Regex("\\bhava(lar|si)? (durum\\w*|nasil\\w*|tahmin\\w*|kac derece|sicak mi|soguk mu|guzel mi|yagmurlu mu)|\\bhava (bugun|yarin) \\w+|\\b(yagmur|kar) (yagacak|yagar|yagiyor|var|yagicak)\\b|\\bdisari(si)? (soguk|sicak|nasil|kac derece)\\b|\\b(semsiye|mont) (alayim|almam|lazim)\\b")

    /** A weather app if there is one; otherwise the web's own forecast (the A15 has no such app). */
    private fun weather(command: Command, apps: InstalledAppsSource): Decision? {
        val text = command.normalized
        val m = sky.find(text) ?: return null
        val rest = text.removeRange(m.range).split(' ').filter { it.isNotEmpty() && !Daily.isPolite(it) }
        val known = setOf("bugun", "yarin", "nasil", "olacak", "durumu", "gosterir", "goster", "soyle", "soyler", "ac", "acar", "hafta", "sonu", "bu", "kac", "derece", "aksam", "sabah", "gece", "bak", "bakar", "ogren", "merak", "disarida", "disari", "kadar", "yagmur", "yagacak", "var", "gerekir")
        val strangers = rest.filterNot { it in known }
        if (strangers.size > 2) return null
        val installed = apps.launchableApps().filter { CommandWords.isWeatherApp(TurkishText.tokens(it.label)) }.distinctBy { it.packageName }
        if (installed.isNotEmpty() && strangers.isEmpty()) {
            return if (installed.size == 1) Decision.Act(tr.yasliasistan.core.decision.Action.OpenApp(installed.single()), certain = true) else null
        }
        val q = if (strangers.isEmpty() && "yarin" !in text) "hava durumu" else command.raw.trim().trimEnd('?', '.', '!')
        val s = DailyAction.Search(SearchPlace.WEB, q.take(MAX_QUERY))
        return Daily.act(s, "Hava durumunu internette açıyorum.", "Hava durumunu internette açayım mı?")
    }

    private const val MIN_DIGITS = 3
    private const val MAX_DIGITS = 15
    private const val MAX_NAME = 40
    private const val MAX_QUERY = 100
    private const val MAX_LISTEN_WORDS = 12
}
