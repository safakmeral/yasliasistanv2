package tr.yasliasistan.core.masking

/**
 * What the screen masker may treat as the app's own interface text (docs/MASKELEME.md §6, PLAN G-32).
 *
 * - [phrases]: interface texts known to be written by an app (Settings menu titles, tabs, common
 *   buttons). Only nouns and commands that never identify a person; reply words such as "Tamam"
 *   or "Merhaba" are left out on purpose, because they are also typical message bodies.
 * - [trustedUiPackages]: apps whose control labels (buttons, switches outside lists) are trusted as
 *   interface text. In every other app a control label must be a known phrase or a toggle-like
 *   control, otherwise it is masked as content: chat titles there are clickable texts too.
 *
 * Everything not covered here is masked: unnecessary masking is preferred to missing masking.
 */
data class ScreenUiLexicon(
    val phrases: List<String>,
    val trustedUiPackages: Set<String>,
    /**
     * Interface words kept only inside [trustedUiPackages] (G-38K): short option names such as the
     * "Aydınlık"/"Karanlık" theme choices could also be a message body elsewhere, so there they stay masked.
     */
    val trustedOnlyPhrases: List<String> = emptyList(),
    /** Captions kept only in apps that do not show people or their messages ([PersonalApps]). */
    val everydayCaptions: List<String> = emptyList(),
) {
    private val everyday: Set<String> = everydayCaptions.mapTo(HashSet()) { key(it) }
    private val folded: Set<String> = phrases.mapTo(HashSet()) { key(it) }
    private val trustedOnly: Set<String> = trustedOnlyPhrases.mapTo(HashSet()) { key(it) }

    internal fun isUiPhrase(text: String) = key(text) in folded

    /** [isUiPhrase], or a [trustedOnlyPhrases] word shown by a trusted app ([packageName]). */
    internal fun isUiPhrase(text: String, packageName: String?) =
        isUiPhrase(text) || (packageName in trustedUiPackages && key(text) in trustedOnly) ||
            (key(text) in everyday && !PersonalApps.holdsPeople(packageName))

    companion object {
        private val SPACES = Regex("\\s+")

        internal fun key(text: String) = TurkishFold.fold(text.trim().trimEnd('.', ':', '…')).replace(SPACES, " ")

        /** Menu titles of One UI and stock Android settings (Turkish), written by the phone's maker. */
        private val SETTINGS_TITLES = listOf(
            // One UI, read on the Galaxy A15
            "Garanti ve bakım", "Google servisleri", "Ebeveyn denetimleri", "Yazılım güncellemesi", "Kullanıcı kılavuzu",
            "Geliştirici seçenekleri", "Koyu mod programı", "Koyu mod", "Adaptif parlaklık", "Pürüzsüz hareket",
            "Göz rahatlığı kalkanı", "Ekran modu", "Yazı tipi ve boyutu", "Kamera silüeti", "Kolay mod", "Edge panelleri",
            "Navigasyon çubuğu", "Yanlışlıkla dokunma koruması", "Dokunma hassasiyetini artır", "Şarj bilgilerini göster",
            "Ekran koruyucu", "Yan tuş", "Görüş iyileştirmeleri", "Geçici olarak sessize al", "Arama titreşimi",
            "Bildirim titreşimi", "Sistem titreşimi", "Titreşim yoğunluğu", "Ses kalitesi ve efektler", "Ayrı uygulama sesi",
            "Telefon alındığında uyar", "Duyma desteği", "Ana ekran uygulaması", "Arayan kimliği ve spam uygulaması",
            "Dijital asistan uygulaması", "SMS uygulaması", "Tarayıcı uygulaması", "Telefon uygulaması", "Bağlantıları açma",
            "Varsayılan uygulama seçimi", "Varsayılan uygulamaları seçin", "Varsayılan uygulamaları seç", "Hafıza", "Şimdi optimize et", "Otomatik optimizasyon", "Samsung uygulama ayarları", "Uygulamalarınız",
            "Durum bilgisi", "Yasal bilgiler", "TalkBack", "Etkileşim ve yetenek", "Erişilebilirlik kısayolları",
            "Yüklü uygulamalar", "Klavye listesi ve varsayılan", "Samsung Klavye ayarları", "Fiziksel klavye", "Fare ve dokunmatik yüzey",
            "Metin okuma", "Dil ve bölge", "Uygulama dilleri", "Sesli giriş", "Müşteri Hizmetleri", "Otomatik iyileştirme", "Bellek", "Uygulama koruması", "Bakım modu", "Tanılama",
            "Şimdi iyileştir", "Pil kullanımı", "Güç tasarrufu", "Arka plan kullanım sınırları", "Hızlı şarj", "Pil koruması",
            // stock Android and other makers
            "Ağ ve internet", "Bağlı cihazlar", "Bildirim geçmişi", "Ses ve titreşim", "Ekran ve dokunma", "Görüntü boyutu ve metin",
            "Yazı tipi boyutu", "Görüntü boyutu", "Gece Işığı", "Otomatik döndür", "Sistem", "Hareketler", "Diller", "Yedekleme",
            "Depolama alanı", "Acil durum", "Güvenlik", "Pil tasarrufu", "Karanlık tema", "Ekran koruyucu",
        )

        /**
         * Captions the makers of everyday apps write themselves (files, video, music, shops, maps, browser),
         * read in Turkish and English. Hidden, the model could not find the plainly visible "İndirilenler"
         * folder. Only fixed names of places and buttons; nothing a person could have written as a message.
         */
        private val EVERYDAY_CAPTIONS = listOf(
            // files
            "İndirilenler", "İndirilen dosyalar", "İndirilen", "Download", "Downloads", "Belgeler", "Dokümanlar", "Documents", "Ses dosyaları", "Sesler",
            "Audio", "Videolar", "Videos", "Görüntüler", "Images", "Yükleme dosyaları", "APK dosyaları", "Sıkıştırılmış", "Sıkıştırılmış dosyalar", "Arşivler",
            "Son dosyalar", "Yakındaki", "Son kullanılanlar", "En son", "Recents", "Kategoriler", "Dahili depolama alanı", "Dahili hafıza", "Internal storage",
            "SD kart", "SD card", "Çöp kutusu", "Geri dönüşüm kutusu", "Trash", "Google Drive", "OneDrive", "Ağ depolama alanı", "Dosyalar", "Klasör", "Yeni klasör",
            "Klasör oluştur", "Yıldızlı", "Güvenli klasör", "Dosyalarım", "My Files", "DCIM", "Pictures", "Music", "Movies", "Ekran görüntüleri", "Screenshots",
            "Depolamayı analiz et", "Yer aç", "Temizle", "Göz at", "Browse",
            // video and music
            "Ana Sayfa", "Ana sayfa", "Home", "Shorts", "Abonelikler", "Subscriptions", "Kitaplık", "Kütüphane", "Library", "Siz", "Keşfet", "Explore", "Trendler",
            "Oluştur", "Geçmiş", "History", "Çalma listeleri", "Oynatma listeleri", "Playlists", "Daha sonra izle", "Watch later", "Beğenilen videolar", "Müzik",
            "Canlı", "Oyun", "Haberler", "Spor", "Podcast'ler", "Filtreler", "Tümü", "Oynat", "Duraklat", "Çal", "Karıştır", "Sonraki", "Önceki", "Tam ekran",
            "Reklamı atla", "Atla", "Yayınla", "Altyazılar", "Kalite", "Ses", "Sesi aç", "Sesi kapat", "Sanatçılar", "Albüm", "Şarkılar", "Kanallar",
            "YouTube'da ara", "YouTube'da arayın", "Sesle ara", "Sesli arama yap", "Ekranı yayınla", "Mini oynatıcıyı kapat",
            // shops, maps, browser and common buttons
            "Yükle", "Aç", "Güncelle", "Kaldır", "Kategoriler", "Uygulamalar ve oyunlar", "Oyunlar", "Teklifler", "Kitaplar", "Yol tarifi", "Başlat", "Keşfet",
            "Kaydedilenler", "Katkıda bulun", "Restoranlar", "Eczaneler", "Kafeler", "Yeni sekme", "Yeni gizli sekme", "Sekmeler", "Yer işaretleri", "İndirmeler",
            "Adres çubuğu", "Yenile", "İleri", "Bitti", "Tamam", "Devam", "Devam et", "Seç", "Tümünü seç", "Tümünü göster", "Tümünü gör", "Daha fazla", "Daha fazla göster",
            "Sırala", "Filtrele", "Görünüm", "Liste", "Izgara", "Profil", "Hesap", "Hesabım", "Menü", "Menu", "Yardım", "Yardım ve geri bildirim", "Hakkında", "Giriş yap",
            "Şimdi değil", "İzin ver", "Reddet", "Kabul et", "Kapat", "Vazgeç", "Temizle", "Aramayı temizle", "Search", "Settings", "Back", "Close", "More options",
            // clock, calendar, notes, calculator
            "Saat dilimi ekle", "Tur", "Durdur", "Devam ettir", "Yatma zamanı", "Uyku", "Etkinlik ekle", "Yeni etkinlik", "Hatırlatıcı", "Hatırlatıcılar", "Not ekle",
            "Yeni not", "Tüm notlar", "Yeni liste", "Ay", "Hafta", "Gün", "Yıl", "Ajanda",
            // travel and city cards
            "Bakiye", "Bakiyem", "Kartlarım", "Kart ekle", "Nasıl giderim", "Hatlar", "Duraklar", "Sefer saatleri", "Otobüsüm nerede", "Seyahat", "İşlem geçmişi",
        )

        val DEFAULT = ScreenUiLexicon(
            phrases = listOf(
                // Settings (Samsung One UI and stock Android, Turkish).
                "Ayarlar", "Bağlantılar", "Bağlı cihazlar", "Modlar ve Rutinler", "Sesler ve titreşim",
                "Ses ve titreşim", "Bildirimler", "Ekran", "Pil", "Pil ve cihaz bakımı", "Duvar kağıdı ve stil",
                "Temalar", "Ana ekran", "Kilit ekranı", "Kilit ekranı ve AOD", "Güvenlik ve gizlilik", "Konum",
                "Güvenlik ve acil durum", "Hesaplar ve yedekleme", "Gelişmiş özellikler", "Dijital denge",
                "Dijital denge ve ebeveyn denetimleri", "Cihaz bakımı", "Uygulamalar", "Genel yönetim",
                "Erişilebilirlik", "Yazılım güncelleme", "Telefon hakkında", "İpuçları ve kullanım kılavuzu",
                "Wi-Fi", "Bluetooth", "Mobil veri", "Uçak modu", "Mobil ağlar", "Veri kullanımı", "SIM yöneticisi",
                "Mobil Hotspot ve Bağlantı Paylaşımı", "NFC ve temassız ödemeler", "Ses düzeyi", "Titreşim",
                "Zil sesi", "Bildirim sesi", "Sistem sesi", "Ses modu", "Sessiz", "Parlaklık", "Uyarlanır parlaklık",
                "Yazı tipi boyutu ve stili", "Yazı tipi boyutu", "Ekran yakınlaştırma", "Ekran zaman aşımı",
                "Karanlık mod", "Açık mod", "Göz konforu kalkanı", "Dil", "Dil ve giriş", "Tarih ve saat",
                "Klavye", "Sıfırla", "Yazılım bilgileri", "Durum bilgileri", "Pil bilgileri", "Görüş", "İşitme",
                "Etkileşim ve beceri", "Yüksek kontrast", "Büyütme", "Şifre ve güvenlik", "Kullanıcılar",
                "Depolama", "Depolamayı yönet", "Dahili depolama", "Büyük dosyalar", "Bellek", "Rahatsız etmeyin", "Gizlilik", "İzin yöneticisi", "Varsayılan uygulamalar",
                "Cihaz adı", "Telefon adı", "Model adı", "Model numarası", "Seri numarası", "Telefon numarası",
                "Android sürümü", "One UI sürümü", "Kullanılabilir ağlar", "Mevcut ağ", "Kayıtlı ağlar",
                // Common tabs, titles and buttons of the allowed apps (V-14).
                "Sohbetler", "Durum", "Aramalar", "Topluluklar", "Güncellemeler", "Kişiler", "Favoriler",
                "Son aramalar", "Tuş takımı", "Albümler", "Resimler", "Hikayeler", "Alarm", "Alarm ekle",
                "Dünya saati", "Kronometre", "Zamanlayıcı", "Ara", "Arama", "Gönder", "Mesaj yazın", "Mesaj",
                "Mesajlar", "Yeni sohbet", "Yeni mesaj", "Yeni kişi", "Kişi ekle", "Paylaş", "Sil", "Düzenle",
                "Kaydet", "İptal", "Geri", "Kapat", "Ekle", "Daha fazla seçenek", "Diğer seçenekler",
                "Gezinme menüsü", "Yukarı git", "Fotoğraf", "Video", "Telefon", "Kamera", "Galeri", "Saat",
                "Hava durumu", "Sesli arama", "Görüntülü arama", "Ekli dosya", "Emoji", "Sesli mesaj",
            ),
            everydayCaptions = EVERYDAY_CAPTIONS,
            trustedUiPackages = setOf(
                "com.android.settings",
                "com.sec.android.app.clockpackage", "com.google.android.deskclock",
                "com.sec.android.app.camera", "com.google.android.GoogleCamera",
                "com.sec.android.daemonapp",
                // Parts of the Settings app that Samsung ships as packages of their own.
                "com.samsung.android.lool", "com.samsung.accessibility",
            ),
            // G-38K (device, Galaxy A15 One UI): the Display page's theme options; masked, the model
            // could not tell them apart and planned a needless extra tap after the goal was reached.
            // B5 (device): fixed menu titles of the same pages; hidden, the model scrolled past them or
            // touched the wrong row. Titles only: names, numbers and summaries on those pages stay masked.
            trustedOnlyPhrases = listOf("Aydınlık", "Karanlık") + SETTINGS_TITLES,
        )
    }
}
