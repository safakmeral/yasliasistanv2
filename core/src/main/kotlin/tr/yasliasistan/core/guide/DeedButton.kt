package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.decision.ScreenDeed
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The button of the app in front that does [deed]. Apps name it differently ("Beğen", "Bu videoyu 1.234 kişiyle
 * birlikte beğenin"), so the name is read by what it says, not compared with one text. A button that would take the
 * deed back ("Beğenmekten vazgeç") is never pressed: then it is already done.
 */
class DeedButton(private val deed: ScreenDeed) : StepPlanner {
    /** Seen on the page: it is already so. */
    var already = false
        private set

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        already = false
        val own = screen.elements.filter { it.clickable && it.enabled && !it.secret && !it.editable && it.packageName != SYSTEM && it.role != ElementRole.TEXT_FIELD }
        val undo = undone.getValue(deed)
        if (undo != null && own.any { undo.containsMatchIn(name(it)) || (deed == ScreenDeed.LIKE && it.selected && names.getValue(deed).containsMatchIn(name(it))) }) {
            already = true
            return ScreenAction.Wait(1)
        }
        val fits = own.filter { e -> name(e).let { it.length in 1..MAX_NAME && names.getValue(deed).containsMatchIn(it) && undo?.containsMatchIn(it) != true } }
        // The shortest name is the button itself, not a row that mentions it.
        return fits.minByOrNull { name(it).length }?.let { ScreenAction.Tap(ElementRef.of(it), touch = deed in ON_PAGES) }
    }

    private fun name(e: ScreenElement) = TurkishText.normalize(e.label.orEmpty()).trim()

    companion object {
        private const val SYSTEM = "com.android.systemui"
        private const val MAX_NAME = 90

        /** Buttons of web pages, which often take the accessibility press and do nothing. */
        private val ON_PAGES = setOf(ScreenDeed.REFUSE_COOKIES, ScreenDeed.CLOSE_POPUP)

        /** Its buttons show only after the picture was touched. */
        fun hidesButtons(d: ScreenDeed) = d == ScreenDeed.FULL_SCREEN || d == ScreenDeed.CAPTIONS || d == ScreenDeed.SPEAKER

        private fun r(s: String) = Regex(s)
        private val names: Map<ScreenDeed, Regex> = mapOf(
            ScreenDeed.LIKE to r("^begen$|^begenin$|\\b(video|gonderi|sarki|yorum)\\w* .*begen(in)?$|birlikte begenin|^like$|^like this\\b|^kalp$"),
            ScreenDeed.SUBSCRIBE to r("^abone ol\\b|abone ol(un)?\\.?$|^subscribe\\b"),
            ScreenDeed.SHARE to r("^paylas\\w*|^share\\b"),
            ScreenDeed.FULL_SCREEN to r("tam ekran|full ?screen"),
            ScreenDeed.SKIP_AD to r("^(reklami |reklamlari )?(atla|gec)$|^skip( ads?)?$|reklami atla"),
            ScreenDeed.CAPTIONS to r("alt ?yazi|\\bcaptions?\\b|subtitles?"),
            ScreenDeed.WATCH_LATER to r("^kaydet$|daha sonra izle|oynatma listesine kaydet|^save( to playlist)?$|watch later"),
            ScreenDeed.FAVOURITE to r("^favori\\w*|yer (imi|isareti)\\w* ekle|^yer (isareti|imi)$|^favou?rite|^bookmark$|add to favou?rites"),
            ScreenDeed.DELETE to r("^sil$|cop kutusuna tasi|^delete$|move to (bin|trash)"),
            ScreenDeed.REFRESH to r("^yenile$|sayfayi yenile|^refresh$|^reload$"),
            ScreenDeed.NEW_TAB to r("^yeni sekme( ac)?$|^new tab$"),
            ScreenDeed.SHUTTER to r("^(fotograf|resim|video)? ?(cek|cekin|cekme|kaydi baslat|kaydet|kaydi durdur)$|deklansor|^take (picture|photo)|^shutter|^(start|stop) (recording|video)|^kayit\\w*$|^kaydi (baslat|durdur)"),
            ScreenDeed.SPEAKER to r("^hoparlor\\w*|^speaker\\b"),
            ScreenDeed.COMMENTS to r("^yorumlar\\b|^yorum( yap)?$|^comment$|\\byorumu? (goster|goruntule)|^\\d[\\d.,]*( bin| b| mn)? yorum|^comments\\b|^view (all )?\\S* ?comments"),
            ScreenDeed.DISLIKE to r("^begenme$|video\\w* begenme(yin)?$|^dislike\\b"),
            ScreenDeed.CLOSE_POPUP to r("^(kapat|pencereyi kapat|simdi degil|daha sonra|hayir,? tesekkurler|atla|iptal|close|dismiss|not now|no,? thanks|maybe later|x|×)$"),
            ScreenDeed.REFUSE_COOKIES to r("^(tumunu |hepsini |cerezleri )?reddet$|^(yalnizca |sadece )?(gerekli|zorunlu)( olan)?( cerez\\w*)?( kabul et\\w*| kullan\\w*)?$|^reject( all)?$|^(only )?necessary( only)?|^decline$"),
            ScreenDeed.FLIP_CAMERA to r("(on|arka) kamera\\w*|kamera\\w* (degistir|cevir|gec)\\w*|switch (to|camera)|^(flip|selfie)"),
        )
        private val undone: Map<ScreenDeed, Regex?> = mapOf(
            ScreenDeed.LIKE to r("begenmekten vazgec|begenmeyi (geri al|kaldir)|begeniyi (geri al|kaldir)|begenildi|^unlike|begenmedi\\w*$|begenmeyin"),
            ScreenDeed.SUBSCRIBE to r("abonelikten cik|abonesiniz|abone olundu|^subscribed|unsubscribe"),
            ScreenDeed.FULL_SCREEN to r("tam ekrandan cik|exit full ?screen"),
            ScreenDeed.FAVOURITE to r("favorilerden (cikar|kaldir)|yer isaretini duzenle|remove from favou?rites|edit bookmark"),
        ).let { m -> ScreenDeed.entries.associateWith { m[it] } }
    }
}
