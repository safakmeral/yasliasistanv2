package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.asr.TurkishNumbers
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.SystemScreen

/**
 * Torch, switches, silent mode, exact volume and brightness levels, camera, photos and moves (B2).
 * The thing is found by a pattern on the normalized command and cut out; every word left must be a
 * verb of the group or a polite word, otherwise the command is not ours.
 */
internal object PhoneIntents {

    fun decide(t: List<String>): Decision? {
        val text = t.joinToString(" ")
        return torch(text) ?: silence(text) ?: level(text) ?: toggle(text) ?: internet(text) ?: move(text) ?: camera(text) ?: photos(text) ?: scroll(t)
    }

    // --- The page in front -----------------------------------------------------------------------

    private val scrollWords = setOf("asagi", "asagiya", "asagilara", "yukari", "yukariya", "yukarilara", "sayfa", "sayfayi", "sayfada", "ekran", "ekrani", "ekranda", "liste", "listeyi", "listede", "daha", "tik", "dogru")

    /** "Aşağı kaydır", "sayfayı biraz yukarı çıkar", "aşağı in". */
    private fun scroll(t: List<String>): Decision? {
        val rest = Daily.rest(t)
        val down = rest.any { it.startsWith("asagi") }
        val up = rest.any { it.startsWith("yukari") }
        val slide = rest.any { CommandWords.isVerbOf(it, "kaydir") }
        if ((down && up) || !(down || up || slide) || rest.any { it !in scrollWords && !CommandWords.isVerbOf(it, "kaydir", "in", "indir", "cik", "cikar", "git", "gec") }) return null
        return Daily.act(DailyAction.ScrollPage(down = !up), DailyTexts.scrolling(DailyAction.ScrollPage(!up)), DailyTexts.confirmScrolling(DailyAction.ScrollPage(!up)))
    }

    // --- Wanted state ----------------------------------------------------------------------------

    /** [on] null = no verb was said; [sure] false = "nasıl açılır", a complaint: asked first. */
    private class Wanted(val on: Boolean?, val sure: Boolean, val strangers: Int)

    private val onForms = setOf("acik", "acilsin", "acilir", "aktif", "etkin", "etkinlestir", "calissin", "yansin", "yanar", "devrede", "acivi", "acki", "acalim", "acilmasini")
    private val offForms = setOf("kapa", "kapali", "kapansin", "kapanir", "kapatir", "sonsun", "devre", "disi", "cikar", "cik", "ciksin", "cikart", "pasif", "kapalim", "kapanmasini", "gerek", "yok")
    private val stateGlue = setOf(
        "et", "eder", "edin", "olsun", "kalsin", "hale", "getir", "getirir", "konuma", "ayari", "ayarini", "ayarlardan", "ayarlarda", "ayarlardaki", "ayarlari",
        "telefon", "telefonu", "telefonun", "telefonumu", "telefonumun", "telefonda", "telefonumda", "baglantisi", "baglantisini", "baglantimi",
        "dugmesini", "dugmesi", "modu", "modunu", "moduna", "modundan", "ozelligini", "ozelligi", "nasil", "yardim", "yardimci", "istemiyorum", "kendi",
    )

    private fun wanted(rest: String): Wanted {
        var on: Boolean? = null
        var sure = true
        var strangers = 0
        var conflict = false
        fun say(v: Boolean) {
            if (on != null && on != v) conflict = true
            on = v
        }
        val words = rest.split(' ').filter(String::isNotEmpty)
        for (w in words) when {
            w in setOf("acik", "kapali") && words.any { it == "mi" } -> strangers++ // a question about the state
            CommandWords.isVerbOf(w, "kapat", "sondur", "durdur", "cikar", "kaldir") || w in offForms -> say(false)
            CommandWords.isVerbOf(w, "ac", "yak", "calistir", "baslat", "aktiflestir", "etkinlestir", "gec", "gecir", "al", "baglan", "bagla") || w in onForms -> say(true)
            w == "nasil" -> sure = false
            Daily.isPolite(w) || w in stateGlue -> Unit
            else -> strangers++
        }
        if (words.any { it == "istemiyorum" } && on == true) on = false
        return Wanted(if (conflict) null else on, sure, strangers)
    }

    // --- Torch -----------------------------------------------------------------------------------

    private val torchNoun = Regex("\\b(el )?(fener|flas|lamba|penel)\\w*( isig\\w*)?|\\b(telefon\\w* )?isi(k|g)\\w*")
    private val darkRoom = Regex("\\b(burasi|ortalik|ortam|oda|odam|ev|evin ici|etraf|yolum|merdiven|disari|disarisi)( cok| biraz)? (karanlik|kapkaranlik|zifiri karanlik)\\b|\\bonumu goremiyorum\\b|\\bkaranlikta kaldi[mk]\\b|\\belektrik\\w* (gitti|kesildi|kesik|yok)\\b")

    private fun torch(text: String): Decision? {
        if (darkRoom.containsMatchIn(text) && "ekran" !in text && "fener" !in text) {
            return torchAct(true, certain = false).takeIf { text.split(' ').size <= 8 }
        }
        if ("ekran" in text || "klavye" in text) return null
        val m = torchNoun.find(text) ?: return null
        val w = wanted(text.removeRange(m.range))
        if (w.strangers > 0) return null
        val light = !m.value.contains("fener") && !m.value.contains("flas")
        val on = w.on ?: if (light || text.split(' ').size > 2) return null else true
        return torchAct(on, certain = w.sure && w.on != null)
    }

    private fun torchAct(on: Boolean, certain: Boolean) =
        Daily.act(DailyAction.Torch(on), DailyTexts.torch(on), DailyTexts.confirmTorch(on), certain)

    // --- Silent mode -----------------------------------------------------------------------------

    private val quiet = Regex("\\b(sessiz|titresim)\\w*")

    /** "Sesliye al", "normal moda al": the ringer back on. */
    private val loud = Regex("\\bsesliye\\b|\\b(sesli|normal)( mod\\w*)?\\b")

    private fun silence(text: String): Decision? {
        val t = text.split(' ')
        // "Sessizden titreşime al": the last one said is where the phone should go.
        val m = quiet.findAll(text).lastOrNull()
        // "Telefon sessizde mi" asks; it must not silence the phone.
        if (m != null && t.last() in setOf("mi", "mu")) return null
        if (m != null) {
            val vibrate = m.value.startsWith("titresim")
            val rest = quiet.replace(text, " ").split(' ').filter(String::isNotEmpty)
            val out = m.value.endsWith("den") || m.value.endsWith("dan") || rest.any { CommandWords.isVerbOf(it, "cikar", "kapat", "cik", "kaldir") || it == "kapa" || it == "modundan" || it == "moddan" }
            val stuck = rest.any { it == "kalmis" || it == "kaldi" }
            val ok = rest.all {
                Daily.isPolite(it) || it in stateGlue || it in onForms || it in offForms || it == "moddan" || it == "mod" || it == "moda" || it == "sesi" || it == "zil" || it == "zili" ||
                    it == "kalmis" || it == "kaldi" || CommandWords.isVerbOf(it, "al", "yap", "gec", "gecir", "ac", "cikar", "cik", "kapat", "kaldir", "ayarla", "getir", "koy")
            }
            return if (ok) silenceAct(!(out || stuck), certain = !stuck && "nasil" !in rest, vibrate = vibrate && !(out || stuck)) else null
        }
        loud.find(text)?.let { l ->
            val rest = text.removeRange(l.range).split(' ').filter(String::isNotEmpty)
            val turned = rest.any { CommandWords.isVerbOf(it, "al", "yap", "gec", "gecir", "ac", "getir", "cevir", "don") || it == "olsun" }
            val ok = turned && rest.all { Daily.isPolite(it) || it in stateGlue || it == "mod" || it == "moda" || CommandWords.isVerbOf(it, "al", "yap", "gec", "gecir", "ac", "getir", "cevir", "don") }
            if (ok) return silenceAct(false, certain = true)
        }
        // "Telefonu sustur", "sesi kapat", "telefon çalmasın".
        val sound = t.any { CommandWords.isVolumeNoun(it) || it.startsWith("zil") }
        val phone = t.any { it.startsWith("telefon") }
        val known = t.all {
            Daily.isPolite(it) || CommandWords.isVolumeNoun(it) || it.startsWith("zil") || it.startsWith("telefon") || it in setOf("tamamen", "komple", "kapa", "calmasin", "sussun", "sus", "ses", "cikmasin", "cikarmasin") ||
                CommandWords.isVerbOf(it, "kapat", "sustur", "kes")
        }
        if (!known) return null
        val off = t.any { CommandWords.isVerbOf(it, "sustur") || it == "calmasin" || it == "sussun" || it == "cikmasin" || it == "cikarmasin" } ||
            (sound && t.any { CommandWords.isVerbOf(it, "kapat", "kes") || it == "kapa" })
        return if (off && (sound || phone)) silenceAct(true, certain = true) else null
    }

    private fun silenceAct(on: Boolean, certain: Boolean, vibrate: Boolean = false) =
        DailyAction.Silence(on, vibrate).let { Daily.act(it, DailyTexts.silence(it), DailyTexts.confirmSilence(it), certain) }

    // --- Exact levels ----------------------------------------------------------------------------

    private val most = Regex("\\b(sonuna kadar|en yuk\\w*|en fazla\\w*|en ust\\w*|en son\\w*|ful+\\w*|tam ac|maksimum\\w*|son ses\\w*|tamamen ac)\\b")
    private val least = Regex("\\b(en dusuk\\w*|en az\\w*|en alt\\w*|minimum\\w*|iyice kis)\\b")
    private val half = Regex("\\b(yariya|yarisina|yari yariya|orta\\w*)\\b")

    private fun level(text: String): Decision? {
        val t = text.split(' ')
        val volume = t.any(CommandWords::isVolumeNoun)
        val light = t.any(CommandWords::isBrightnessNoun)
        if (volume == light) return null
        val percent = levelIn(t, volume) ?: return null
        return if (volume) {
            Daily.act(DailyAction.SetVolumeLevel(percent), DailyTexts.volume(percent, SoundTarget.MEDIA), DailyTexts.confirmVolume(percent, SoundTarget.MEDIA))
        } else {
            Daily.act(
                Action.OpenSystemScreen(SystemScreen.BRIGHTNESS, null, percent = percent),
                "Parlaklığı yüzde $percent yapıyorum.",
                "Parlaklığı yüzde $percent yapayım mı?",
            )
        }
    }

    /** The exact level said: a number, "sonuna kadar", "yarıya"; null = none. */
    fun levelIn(t: List<String>, volume: Boolean): Int? {
        val text = t.joinToString(" ")
        return percentIn(t) ?: when {
            most.containsMatchIn(text) -> 100
            least.containsMatchIn(text) -> if (volume) 10 else 0
            half.containsMatchIn(text) -> 50
            else -> null
        }
    }

    /** "yüzde elli", "yüzde 50 ye", "%50" (the sign is lost in normalizing: "50"). */
    private fun percentIn(t: List<String>): Int? {
        val i = t.indexOf("yuzde")
        val digits = TurkishNumbers.toDigits(if (i >= 0) t.drop(i + 1) else t)
        val first = (if (i >= 0) digits.firstOrNull() else digits.firstOrNull { it.all(Char::isDigit) && it.length in 2..3 }) ?: return null
        return first.takeWhile(Char::isDigit).toIntOrNull()?.takeIf { it in 0..100 }
    }

    // --- Switches --------------------------------------------------------------------------------

    /** Names of the switches as people and speech recognizers say them (normalized). */
    private val names: List<Pair<PhoneToggle, Regex>> = listOf(
        PhoneToggle.AIRPLANE to Regex("\\b(ucak|ucus|ucag)\\w* mod\\w*"),
        PhoneToggle.MOBILE_DATA to Regex("\\b(mobil|hucresel|sim|hat|gsm)\\w* (veri|internet|data)\\w*|\\b(4|5|4 5) ?g\\b"),
        PhoneToggle.WIFI to Regex("\\b(wi ?fi|way ?fay|vay ?fay|vi ?fi|wayfa|vayfa|kablosuz (ag|baglanti|internet)|ev(in|deki|imin)? internet)\\w*"),
        PhoneToggle.BLUETOOTH to Regex("\\b(blu ?e? ?t\\w*|bulut ?ut\\w*|blutu\\w*|blue ?too\\w*|mavi dis\\w*)"),
        PhoneToggle.LOCATION to Regex("\\b(konum|gps|lokasyon|ci pi es)(u|umu|un|umun|unu|a|i|um)?( (servis|bilgi|hizmet)\\w*)?\\b"),
        PhoneToggle.DO_NOT_DISTURB to Regex("\\brahatsiz (etme|edilme|olma|etmeyin)\\w*"),
    )
    /** "Wifi açık mı", "telefon sessizde mi": a question is answered; nothing is switched by it. */
    fun state(t: List<String>, facts: PhoneFacts): Decision? {
        val words = t.filterNot { it in setOf("lutfen", "acaba", "su", "an", "anda", "simdi", "benim", "bak", "bakar", "misin") }
        if (words == listOf("internet", "var", "mi")) return state(listOf("internet", "acik", "mi"), facts)
        if (words.size !in 2..7 || words.none { it == "mi" || it == "mu" }) return null
        val text = words.joinToString(" ")
        Regex("^(telefon\\w* )?(ses\\w* )?(sessiz(de|e alinmis)?|titresim(de)?|sesi? (acik|kapali)|sesli)( mod(da|unda|u)?)?( acik)? (mi|mu)( kalmis| kaldi| acaba)?$").matchEntire(text)?.let {
            val ringer = facts.sound()?.ringer ?: return null
            return Decision.Say(DailyTexts.ringer(ringer))
        }
        val asks = Regex("^(.+?)(?: baglantisi| servisi| ozelligi)? (?:acik|kapali|calisiyor|aktif|devrede) (?:mi|mu)(?: (?:acik|kapali) (?:mi|mu))?$").matchEntire(text)?.groupValues?.get(1) ?: return null
        val toggle = when {
            asks == "internet" || asks == "internetim" -> return if (facts.isOn(PhoneToggle.WIFI) == true || facts.isOn(PhoneToggle.MOBILE_DATA) == true) Decision.Say(DailyTexts.switchState(if (facts.isOn(PhoneToggle.WIFI) == true) PhoneToggle.WIFI else PhoneToggle.MOBILE_DATA, true)) else null
            dark.matches(asks) -> PhoneToggle.DARK_MODE
            else -> names.firstOrNull { (_, r) -> r.find(asks)?.let { m -> asks.removeRange(m.range).split(' ').all { it.isEmpty() || it.startsWith("telefon") } } == true }?.first
        } ?: return null
        return facts.isOn(toggle)?.let { Decision.Say(DailyTexts.switchState(toggle, it)) }
    }

    private val dark = Regex("\\b(karanlik|koyu|gece|siyah) (mod|tema|ekran|gorunum)\\w*")
    private val bright = Regex("\\b(aydinlik|acik|beyaz|gunduz) (mod|tema|ekran|gorunum)\\w*")
    private val rotation = Regex("\\b(ekran\\w* )?(otomatik )?(kendi kendine |surekli |yan )?(dondur\\w*|donme\\w*|donus\\w*|donsun|donuyor|donmuyor)\\b")

    private fun toggle(text: String): Decision? {
        bright.find(text)?.let { m ->
            val w = wanted(text.removeRange(m.range).replace("yap", "ac"))
            return if (w.strangers == 0 && w.on != null) switch(PhoneToggle.DARK_MODE, !w.on, w.sure) else null
        }
        dark.find(text)?.let { m ->
            val w = wanted(text.removeRange(m.range).replace("yap", "ac"))
            return if (w.strangers == 0 && w.on != null) switch(PhoneToggle.DARK_MODE, w.on, w.sure) else null
        }
        rotate(text)?.let { return it }
        for ((toggle, name) in names) {
            val m = name.find(text) ?: continue
            val rest = text.removeRange(m.range)
            if (toggle == PhoneToggle.DO_NOT_DISTURB && Regex("\\b(istemiyorum|edilmesin|olmayayim)\\b").containsMatchIn(rest)) {
                val ok = rest.split(' ').all { it.isEmpty() || Daily.isPolite(it) || it in stateGlue }
                return if (ok) switch(toggle, true, certain = false) else null
            }
            // "Uçak modundan çık": the ending says it.
            val w = wanted(rest)
            if (w.strangers > 0 || w.on == null) return null
            return switch(toggle, w.on, w.sure)
        }
        return null
    }

    private fun rotate(text: String): Decision? {
        val m = rotation.find(text) ?: return null
        if ("ana ekran" in text || ("ekran" !in text && "otomatik" !in text)) return null
        val word = m.value.substringAfterLast(' ')
        val rest = (text.removeRange(m.range)).replace(Regex("\\b(ekran\\w*|otomatik|surekli|kendi|kendine|yan|yana|cevirince|yatirinca|bile)\\b"), " ")
        val w = wanted(rest)
        if (w.strangers > 0) return null
        return when {
            w.on != null -> switch(PhoneToggle.ROTATION, w.on, w.sure)
            word in setOf("donmesin", "donuyor") -> switch(PhoneToggle.ROTATION, false, certain = word == "donmesin")
            word in setOf("donsun", "donmuyor") -> switch(PhoneToggle.ROTATION, true, certain = word == "donsun")
            else -> null
        }
    }

    private fun switch(t: PhoneToggle, on: Boolean, certain: Boolean): Decision {
        val a = DailyAction.SetSwitch(t, on)
        return Daily.act(a, DailyTexts.switching(a), DailyTexts.confirmSwitch(a), certain)
    }

    /** "İnterneti aç": two switches fit, so one question (FG-101). */
    private fun internet(text: String): Decision? {
        val m = Regex("\\b(internet|nete?)(i|im|imi|e|in)?\\b").find(text) ?: return null
        val rest = text.removeRange(m.range)
        val broken = Regex("\\b(yok|gitti|gelmiyor|calismiyor|cekmiyor|kesildi|baglanmiyor|baglanamiyorum|giremiyorum)\\b")
        if (broken.containsMatchIn(rest)) {
            val left = rest.replace(broken, " ").split(' ').filter(String::isNotEmpty)
            return if (left.all { Daily.isPolite(it) || it in stateGlue }) askInternet(true) else null
        }
        val w = wanted(rest)
        return if (w.strangers == 0 && w.on != null) askInternet(w.on) else null
    }

    private fun askInternet(on: Boolean) = Decision.Ask(DailyTexts.whichInternet(on), { answerInternet(it, on) }, 2)

    private fun answerInternet(answer: Command, on: Boolean): Decision? {
        if (Daily.rejected(answer)) return Daily.CANCELLED
        val text = answer.normalized
        val wifi = names.first { it.first == PhoneToggle.WIFI }.second.containsMatchIn(text) || text.startsWith("ev") || text.startsWith("birinci") || text.startsWith("ilk")
        val data = Regex("\\b(mobil|hucresel|veri|data|sim|hat|ikinci)").containsMatchIn(text)
        return when {
            wifi && !data -> switch(PhoneToggle.WIFI, on, certain = true)
            data && !wifi -> switch(PhoneToggle.MOBILE_DATA, on, certain = true)
            else -> null
        }
    }

    // --- Moves -----------------------------------------------------------------------------------

    private val moves: List<Pair<PhoneMove, Regex>> = listOf(
        PhoneMove.SCREENSHOT to Regex("\\bekran\\w* (goruntu\\w*|resm\\w*|resim\\w*|fotograf\\w*|foto\\w*)( (al|cek|kaydet|yakala)\\w*)?"),
        PhoneMove.NOTIFICATIONS to Regex("\\bbildirim(ler|lerim|lerimi|leri|lere|lerime|im|imi)?\\b( (ac|goster|bak|oku|gor|in|indir|var|neler|geldi|gelmis)\\w*)*"),
        PhoneMove.HOME to Regex("\\b(ana|giris|bas) (ekran|sayfa|menu)\\w*( (don|git|gec|ac|cik|goster|gel|gid)\\w*)?"),
        PhoneMove.BACK to Regex("\\b(bir )?(onceki (sayfa|ekran)\\w*( (don|git|gel|gec)\\w*)?|geri( (don|git|gel|cik|al|gid)\\w*)?)\\b"),
    )

    private fun move(text: String): Decision? {
        for ((move, name) in moves) {
            val m = name.find(text) ?: continue
            val rest = text.removeRange(m.range).split(' ').filter(String::isNotEmpty)
            if (rest.any { !Daily.isPolite(it) && it != "sayfaya" && it != "adim" && it != "telefonun" && it != "telefonu" }) return null
            if (move == PhoneMove.SCREENSHOT && Regex("(gonder|at|ac|goster)").containsMatchIn(rest.joinToString(" "))) return null
            if (move == PhoneMove.NOTIFICATIONS && Regex("\\b(kapat|sil)").containsMatchIn(text)) return null
            return Daily.act(DailyAction.Move(move), DailyTexts.move(move), DailyTexts.confirmMove(move))
        }
        return null
    }

    // --- Camera and photos -----------------------------------------------------------------------

    private fun camera(text: String): Decision? {
        val t = text.split(' ')
        val cam = t.any { it.startsWith("kamera") }
        val shoot = t.any { CommandWords.isVerbOf(it, "cek") || it == "cekecegim" || it == "cekecem" || it == "cekmek" || it == "cekelim" || it == "cekilelim" }
        val thing = t.any { CommandWords.isPhotoNoun(it) || it.startsWith("video") || it.startsWith("selfi") || it.startsWith("ozcekim") }
        val open = t.any { CommandWords.isVerbOf(it, "ac", "calistir", "baslat", "gir") }
        if (!(cam && (open || shoot || t.size == 1)) && !(thing && shoot)) return null
        val ok = t.all {
            it.startsWith("kamera") || CommandWords.isVerbOf(it, "ac", "calistir", "baslat", "gir", "cek") || it.startsWith("cek") || CommandWords.isPhotoNoun(it) ||
                it.startsWith("video") || it.startsWith("selfi") || it.startsWith("ozcekim") || Daily.isPolite(it) || it in setOf("yeni", "kendi", "kendimi", "telefonun", "telefonla")
        }
        if (!ok) return null
        val video = t.any { it.startsWith("video") }
        return Daily.act(DailyAction.OpenCamera(video), DailyTexts.camera(video), DailyTexts.confirmCamera())
    }

    private val photoGlue = setOf("en", "son", "sonuncu", "cektigim", "cektigimiz", "cekilen", "yeni", "telefondaki", "telefonumdaki", "telefonda", "telefonumda", "albumu", "album", "albumde", "resimlerde", "bakayim", "bakmak", "gormek", "goreyim", "gorelim", "dunku", "eski", "olan")

    private fun photos(text: String): Decision? {
        val t = text.split(' ')
        val gallery = t.any { it.startsWith("galeri") }
        val photo = t.any(CommandWords::isPhotoNoun)
        if (!gallery && !photo) return null
        val asks = t.any { CommandWords.isVerbOf(it, "ac", "goster", "bak", "gir") || it in setOf("bakayim", "bakmak", "gormek", "goreyim", "gorelim", "bakalim") }
        if (!asks) return null
        val ok = t.all { CommandWords.isPhotoNoun(it) || it.startsWith("galeri") || it in photoGlue || Daily.isPolite(it) || CommandWords.isVerbOf(it, "ac", "goster", "bak", "gir") }
        if (!ok) return null
        val latest = "son" in t || "sonuncu" in t
        return Daily.act(DailyAction.ShowPhotos(latest), DailyTexts.photos(latest), DailyTexts.confirmPhotos())
    }
}
