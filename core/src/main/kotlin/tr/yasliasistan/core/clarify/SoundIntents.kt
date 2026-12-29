package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.VolumeChange

/**
 * Which sound is meant? People say only "sesi aç". What they name decides first ("zil sesini", "müziğin
 * sesini"); then what is going on: a call, music playing, a silenced phone. Only what the phone cannot
 * tell stays a guess, and then the other meaning is said at the end.
 */
internal object SoundIntents {

    private enum class Wish { OPEN, UP, DOWN, OFF }

    fun decide(t: List<String>, sound: PhoneFacts.Sound?): Decision? {
        cannotHear(t, sound)?.let { return it }
        val volume = t.any { CommandWords.isVolumeNoun(it) || it.startsWith("hoparlor") }
        val named = targetIn(t)
        // "Müziği kıs", "zili aç": the sound is named by what makes it.
        val bare = !volume && t.any { isMusic(it) || it.startsWith("zil") }
        if (!volume && !bare) return null
        val percent = PhoneIntents.levelIn(t, volume = true)
        val deaf = volume && t.any(::isDeaf)
        val wish = wishIn(t) ?: if (percent != null || deaf) Wish.UP else return null
        // "Müzik aç" plays something; "müziği kapat" has nothing to do with the ringer.
        if (bare && wish == Wish.OPEN && t.none { it.startsWith("zil") }) return null
        if (t.any { !isKnown(it) }) return null
        val phone = t.any { it.startsWith("telefon") }
        val target = named ?: when {
            sound == null -> null
            sound.inCall -> SoundTarget.CALL
            sound.mediaPlaying -> SoundTarget.MEDIA
            else -> null
        }
        val muted = sound != null && sound.ringer != PhoneFacts.Ringer.NORMAL
        if (percent != null) {
            val to = target ?: if (phone && !muted) SoundTarget.RING else SoundTarget.MEDIA
            if ((to == SoundTarget.RING || to == SoundTarget.NOTIFICATION) && muted && percent > 0) return silence(false)
            return level(percent, to)
        }
        return when (wish) {
            Wish.OFF -> when (target) {
                null, SoundTarget.RING -> silence(true)
                SoundTarget.MEDIA, SoundTarget.NOTIFICATION -> level(0, target)
                else -> step(VolumeChange.DOWN, target)
            }
            Wish.DOWN -> step(VolumeChange.DOWN, target ?: if (phone && sound != null && !muted) SoundTarget.RING else SoundTarget.MEDIA)
            Wish.OPEN, Wish.UP -> when {
                target == SoundTarget.RING || target == SoundTarget.NOTIFICATION -> if (muted) silence(false) else step(VolumeChange.UP, target)
                target != null -> step(VolumeChange.UP, target)
                // Nothing plays and the phone is silenced: "aç" is the opposite of "sessiz".
                muted && (wish == Wish.OPEN || phone) -> silence(false, guessed = !phone)
                phone && sound != null -> step(VolumeChange.UP, SoundTarget.RING)
                else -> step(VolumeChange.UP, SoundTarget.MEDIA)
            }
        }
    }

    /** "Seni duyamıyorum", "telefonun çaldığını duymuyorum", "karşı tarafı duyamıyorum". */
    private fun cannotHear(t: List<String>, sound: PhoneFacts.Sound?): Decision? {
        val deaf = t.any(::isDeaf)
        val muted = sound != null && sound.ringer != PhoneFacts.Ringer.NORMAL
        val rings = t.any { it.startsWith("caldig") || it == "calinca" || it == "calarken" || it.startsWith("zil") }
        val silentPhone = t.any { it.startsWith("telefon") } && t.any { it == "calmiyor" }
        val glue = setOf("telefon", "telefonu", "telefonun", "telefonum", "telefonumun", "hic", "iyi", "pek", "cok", "neden", "niye", "artik", "sesi", "sesini", "zili", "zilini", "zil", "arayinca", "arayanlari")
        fun rest(also: (String) -> Boolean) = t.all { Daily.isPolite(it) || it in glue || also(it) }
        if ((deaf && rings || silentPhone) && rest { it.startsWith("duy") || it.startsWith("isit") || it.startsWith("cal") || it.startsWith("zil") }) {
            return if (muted) silence(false) else step(VolumeChange.UP, SoundTarget.RING)
        }
        if (!deaf) return null
        val other = t.any { it == "karsi" || it == "karsidaki" || it == "karsidakini" || it.startsWith("konusan") || it == "arayani" }
        if (other && t.size <= 6) return step(VolumeChange.UP, SoundTarget.CALL)
        val you = t.any { it in setOf("seni", "sizi", "senin", "sizin") } && rest { it in setOf("seni", "sizi", "senin", "sizin", "soyledigini", "dedigini") || it.startsWith("duy") || it.startsWith("isit") }
        return if (you) step(VolumeChange.UP, SoundTarget.ASSISTANT) else null
    }

    private fun isDeaf(w: String) = w.startsWith("duyam") || w.startsWith("duymuyor") || w.startsWith("duyulmuyor") || w.startsWith("isitemiyor") || w.startsWith("isitmiyor")

    private fun isMusic(w: String) = Regex("^(muzig|muzik|sarki|turku|video|film|dizi|medya)\\w*$").matches(w)

    private fun targetIn(t: List<String>): SoundTarget? = when {
        t.any(::isMusic) || t.any { it.startsWith("youtub") || it.startsWith("oyun") } -> SoundTarget.MEDIA
        t.any { it.startsWith("alarm") } -> SoundTarget.ALARM
        t.any { it.startsWith("zil") || it.startsWith("melodi") || it == "calma" } -> SoundTarget.RING
        t.any { it.startsWith("bildirim") } -> SoundTarget.NOTIFICATION
        // "Kendi sesini aç", "konuşurken senin sesin kısık": the one who is spoken to.
        t.any { it in OURS || it.startsWith("asistan") } -> SoundTarget.ASSISTANT
        t.any { it.startsWith("gorusme") || it.startsWith("konusma") || it == "karsi" || it == "arama" || it == "aramanin" } -> SoundTarget.CALL
        else -> null
    }

    private val OURS = setOf("senin", "sizin", "kendi", "kendinin", "liva", "levi", "livanin", "levinin", "yardimci", "yardimcinin")

    private fun wishIn(t: List<String>): Wish? {
        val off = t.any { CommandWords.isVerbOf(it, "kapat", "kes", "sustur") || it == "kapa" || it == "kapansin" }
        val down = t.any { CommandWords.isVerbOf(it, "kis", "azalt", "dusur", "alcalt", "indir") || it in setOf("kisilsin", "azalsin", "asagi") }
        val up = t.any { CommandWords.isVerbOf(it, "artir", "arttir", "yukselt", "cogalt", "cikar", "fulle") || it in setOf("artsin", "yukselsin", "yukari", "yuksek", "yukseltir", "arttirir") }
        // "Sesin kısık geliyor, yükselt": how it is, not how it is wanted.
        val low = !up && t.any { it in setOf("kisik", "dusuk", "alcak") }
        val open = t.any { CommandWords.isVerbOf(it, "ac", "ver", "getir") || it in setOf("acilsin", "gelsin", "acik") }
        return listOfNotNull(Wish.OFF.takeIf { off }, Wish.DOWN.takeIf { down || low }, Wish.UP.takeIf { up }, Wish.OPEN.takeIf { open && !up && !down && !low && !off })
            .singleOrNull()
    }

    private val glue = setOf(
        "daha", "cok", "az", "azicik", "azcik", "birazcik", "iyice", "tamamen", "komple", "sonuna", "kadar", "en", "son", "yuzde", "yariya", "yarisina", "yari", "hale",
        "telefon", "telefonu", "telefonun", "telefonumun", "telefonumu", "telefonda", "seviyesini", "seviye", "seviyesi", "duzeyini", "duzeyi", "yap", "olsun", "tarafin", "taraf",
        "calan", "yuksege", "dusuge", "maksimum", "minimum", "ful", "ayarla", "ayarini", "tane", "tik", "kademe", "istemiyorum", "seslerini", "sesler", "sesleri", "senin", "sizin", "arama", "aramanin", "calma",
        "ai", "yapay", "zeka", "konusurken", "bana", "geliyor", "biraz",
    )

    private fun isKnown(w: String) = Daily.isPolite(w) || w in glue || CommandWords.isVolumeNoun(w) || w.startsWith("hoparlor") || targetIn(listOf(w)) != null || isDeaf(w) ||
        wishIn(listOf(w)) != null || w.all(Char::isDigit) || tr.yasliasistan.core.asr.TurkishNumbers.toDigits(listOf(w)).all { d -> d.all(Char::isDigit) }

    private fun silence(on: Boolean, guessed: Boolean = false) =
        DailyAction.Silence(on, guessed = guessed).let { Daily.act(it, DailyTexts.silence(it), DailyTexts.confirmSilence(it)) }

    private fun step(change: VolumeChange, target: SoundTarget): Decision =
        Action.AdjustVolume(change, target).let { Daily.act(it, DailyTexts.soundStep(it), DailyTexts.confirmSoundStep(it)) }

    private fun level(percent: Int, target: SoundTarget): Decision =
        Daily.act(DailyAction.SetVolumeLevel(percent, target), DailyTexts.volume(percent, target), DailyTexts.confirmVolume(percent, target))
}
