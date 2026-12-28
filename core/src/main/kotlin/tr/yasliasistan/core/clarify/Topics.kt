package tr.yasliasistan.core.clarify

/**
 * "Neler söyleyebilirim?": what can be asked for, by subject, in the very words that work. Every sentence of
 * [Topic.says] runs when it is tapped, so none of them changes anything for good, reaches a person or makes a noise by
 * surprise; [Topic.withName] are shown only, because a name of the user's own belongs in them.
 */
object Topics {
    /** Which picture stands beside a subject; the app knows the drawings. */
    enum class Sign { ASK, PHONE, WATCH, PERSON, CLOCK, PICTURE, SCREEN, MAP, CARE, BOOK }

    class Topic(val sign: Sign, val title: String, val hint: String, val says: List<String>, val withName: List<String> = emptyList())

    val all: List<Topic> = listOf(
        Topic(
            Sign.ASK, "Sorular ve bilgi", "Hava, haber, tarif, hesap",
            listOf("Hava nasıl?", "Bugün gündemde neler var?", "Dolar kaç lira?", "Namaz vakitleri", "Mercimek çorbası nasıl yapılır?", "Bana bir fıkra anlat", "150 çarpı 12 kaç eder?", "Yılbaşına kaç gün kaldı?"),
        ),
        Topic(
            Sign.PERSON, "Arama ve mesaj", "Söylemeden önce size sorarım",
            listOf("Son aramaları göster", "Rehberi aç"),
            listOf("Ayşe'yi ara", "Ayşe'yi WhatsApp'tan görüntülü ara", "Ayşe'ye mesaj yaz: akşama geliyorum", "Ayşe'ye konumumu gönder", "Ayşe'ye son fotoğrafı gönder"),
        ),
        Topic(
            Sign.WATCH, "Müzik ve video", "YouTube'da arar, açar, durdurur",
            listOf("Türkü aç", "Komik video aç", "Yemek videosu aç", "Videoyu durdur", "Tam ekran yap", "Yorumları aç", "On saniye ileri sar"),
        ),
        Topic(
            Sign.MAP, "Yakınımda ve yolda", "Eczane, yol tarifi, konum",
            listOf("Nöbetçi eczane bul", "En yakın hastane nerede?", "Yakındaki marketleri göster", "Neredeyim?"),
            listOf("Taksim'e nasıl giderim?"),
        ),
        Topic(
            Sign.CLOCK, "Hatırlatma ve notlar", "Alarm, ilaç, alışveriş listesi",
            listOf("Alarmlarımı göster", "Alışveriş listemi oku", "Notlarımı oku", "Takvimi aç"),
            listOf("Yarın sabah 7'ye alarm kur", "Her gün akşam 8'de ilacımı hatırlat", "Alışveriş listesine süt ekle", "Gözlüğümü çekmeceye koydum", "Gözlüğüm nerede?"),
        ),
        Topic(
            Sign.PICTURE, "Fotoğraf ve kamera", "Çeker, bulur, gösterir",
            listOf("Kamerayı aç", "Selfie çek", "Son fotoğrafı göster", "Google'dan gül resmi göster"),
        ),
        Topic(
            Sign.SCREEN, "Ekran ve ses", "Büyütür, okur, kaydırır",
            listOf("Ekranda ne yazıyor?", "Bildirimlerimi oku", "Yazıları büyüt", "Ekranı parlat", "Feneri aç", "Aşağı kaydır", "Geri dön"),
        ),
        Topic(
            Sign.CARE, "Telefonun bakımı", "Şarj, internet, yer açma",
            listOf("Şarjım kaç?", "En çok pili ne yiyor?", "Telefonda ne kadar yer kaldı?", "Bu ay ne kadar internet kullandım?", "Güncelleme var mı?"),
        ),
        Topic(
            Sign.PHONE, "Uygulamalar", "Açar, indirir, içinde arar",
            listOf("WhatsApp'ı aç", "Ayarları aç", "Son uygulamaları göster"),
            listOf("Subway Surf indir", "Hürriyet sitesini aç", "Trendyol'da terlik ara"),
        ),
        Topic(
            Sign.BOOK, "Öğrenmek isterseniz", "Yapmam, adım adım gösteririm",
            listOf("Yazıları büyütmeyi öğret", "Wi-Fi açmayı öğret"),
        ),
    )
}
