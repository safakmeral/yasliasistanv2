# İlerleme (plan B bölümü)

"devam et" gelince: önce bu dosya, sonra `git log --oneline`. Dal: `final`. `git push` YOK.

## Derleme
`JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`, `./gradlew ... --max-workers=2`. adb: `%LOCALAPPDATA%\Android\Sdk\platform-tools`.
Yazılı komut: `am start -n tr.yasliasistan.app/.typing.TypedProbeActivity --es b64 <base64>`

## Telefonun ilk ayarları (sonda geri al; 25.12.2026)
| Ayar | İlk değer |
|---|---|
| global stay_on_while_plugged_in | 0 (oturum başında 15'ti, planda ilk değer 0 yazılı) |
| system screen_off_timeout | 600000 |
| system screen_brightness / mode | 160 / 0 |
| system font_scale | 1.0 |
| system accelerometer_rotation / user_rotation | 0 / 0 |
| global bluetooth_on | 0 |
| secure location_mode | 3 |
| global zen_mode | 0 |
| secure ui_night_mode | 2 (koyu) |
| secure navigation_mode | 0 |
| secure enabled_accessibility_services | boş |
| secure accessibility_enabled | 0 |
| ses: müzik (3) / zil (2) | 4 / 0, zil kipi SESSİZ |
| ekran boyutu / yoğunluk | 1080x2340 / 450 |

Dokunulmaz: mobil veri, erişim noktası, Wi-Fi, uçak modu, telefonu yeniden başlatma.

## SESSİZLİK KURALI (kullanıcı, 25.12.2026)
Kullanıcı kütüphanede: telefondan ve bilgisayardan **dışarı ses çıkmayacak**. Medya sesi 0, zil sessiz tutulur;
hoparlörden komut çalınmaz; ses açan komut, çalan alarm ya da zamanlayıcı denenmez. Sesli denemeler SENIN-TESTLERIN.md'ye yazılır.
Bu yüzden medya sesi sonda 4'e değil, 0'da bırakılır ve kullanıcıya söylenir.

## Biten
- B1 klon, dal, testler. B2 günlük işler (telefonda yazılı komutla denendi). B3 öğret kipi (telefonda: bluetooth, fener aç/kapat,
  karanlık mod, alarmlar, alarm kurma (Kaydet'ten önce durduruldu), zamanlayıcı, konum, döndürme, yazı boyutu, rahatsız etme).
- B4 takip dinlemesi, iş sürerken yeni komut, "bir saat sonraya al" (birim testli; sesli denemesi kullanıcıya kaldı).

- B5 toparlanma ve Gemini (son tur 11/12, `docs/olcum/telefon-turu-2026-12-25.md`). B6 arayüz. B7 farklı ekran ve markalar (birim testi).
- B8 yerel model ölçümü (eklenmedi) ve "Hey yardımcı" (deneysel, kapalı gelir). B9 temizlik ve belgeler.
- Doğrulama: üç tur, 150 komut, dersler, gitleaks, debug ve release derlemesi.

- 26.12 ürünleştirme turu: ses öncelikli arayüz (durum etiketi), çerçeveli işaretleme, gezinme çubuğu payı, ana ekran taraması, iş defteri,
  YouTube çalma, İndirilenler, alarm dersinde saat adımları, bütün uygulamalara erişim, yeni kurulum sayfaları, doğal ses seçimi, kilitli telefon kuralı.
  Birim testleri geçiyor, sürüm telefona kuruldu.

- 26.12 telefon denemeleri (sessiz, yazılı komutla): `docs/RAPOR-2026-12-26.md`.

## Süren
- Yok. Sesli komut, gerçek arama ve gerçek mesaj gönderme kullanıcıya kaldı.

## Sıradaki
- Kullanıcının kendi denemeleri: `docs/SENIN-TESTLERIN.md`.

## Bilinen hata / not
- Gemini: "kilit ekranı" son turda olmadı; "depolama" kararsız.
- Öğretme modu: yarım saniye içinde iki farklı yere dokunulursa ikincisi yanlış dokunuş sayılmayabilir.
- Bulut yalnız maskeli **metin** alır; ekran görüntüsü göndermek için aracı sunucunun değişip yeniden kurulması ve ayrı rıza gerekir (görüntüdeki yüz, ad ve mesajlar maskelenemez).
- Release APK imzasız (imza dosyası bu kopyada yok). Başka marka telefonda deneme yok.
- Medya sesi 0'da bırakıldı (başta 4'tü).
- Önceki bir denemede yazılı komutla WhatsApp kısa süre açıldı (bir şey okunmadı, gönderilmedi); sonda söylenecek.

## 26.12.2026 akşam: kulaklıkla yapılan sesli denemedeki 8 sorun
- Sekizi de düzeltildi (ayrıntı `docs/SAPMALAR.md`, son yedi kayıt). Birim testleri: core 1337, speech 141, app 219 (debug ve release); lintRelease 0 hata.
- Telefonda sessiz konuşma denemesi: `TalkProbeActivity` (yalnız debug) üretilen konuşmayı mikrofon yerine verir; medya ve asistan sesi 0 iken çalışır.
- Denenemedi (kullanıcıya kaldı): gerçek insan sesi, hoparlörde yankı, Bluetooth'ta ilk hece, gerçek arama ve gerçek mesaj gönderme.
- Değişiklikler commit edilmedi, push yok.

## 26.12.2026 gece: kullanıcının ikinci sesli denemesi
- Düzeltilenler `docs/SAPMALAR.md` son yedi kayıtta. Testler: core 1353, speech 142, app 219 (debug ve release).
- Telefonda sessiz denendi: alarm kurma/kapatma (uzun listede de), hepsini kapatma, hatırlatma, zamanlayıcı iptali, "müslüm gürses aç", "sesi kıs", Helenim mesajı (nefes payıyla, "hayır").
- Denenmedi: ses yükselten komutlar, titreşim, zil izni verilmiş hâli, WhatsApp'a fotoğrafta kısalan bekleme, yeni maskeleme kuralıyla bulut (rıza yeniden verilmeli).
- Tanıyıcıya ipucu sözcüğü vermek (`EXTRA_BIASING_STRINGS`) sonucu değiştirmedi, eklenmedi.
- Kullanıcı test listesi: `docs/SENIN-TESTLERIN.md` A bölümü. Commit yok, push yok.

## 27.12.2026: üçüncü sesli denemenin sonuçları
- Kök neden: aydınlatma metni 5'e çıkmış, telefondaki bulut izni 4'te kalmıştı; bulut hiç çağrılmıyordu. Ana ekranda artık uyarı kartı çıkar.
- "Akşam sekize kurduğun alarmı kapat": tanıyıcı "kurdular mı kapat" yazabiliyor; öbür tahminler ve bütün cümle de denenir.
- Yalnız "hey" duyulunca uyandırma iş parçacığı çöküyordu (dizin hatası); düzeldi.
- Samsung Ayarlar'da uzun kaydırma alttaki yüzen "Ara" çubuğunda başlıyor ve listeyi oynatmıyordu; düzeldi.
- Yazı boyutu buluta sorulmadan Ekran sayfasından açılır (14,7 sn -> yaklaşık 5 sn).
- Ayrıntı ve gerekçeler: `docs/SAPMALAR.md`, 27.12.2026 satırları. Yeni test listesi: `docs/SENIN-TESTLERIN.md` A bölümü.
- Uyarı: `uiautomator dump` erişilebilirlik servisini kısa süre kapatır; konuşma denemesi sürerken kullanılmaz.
- Vekil sunucu: ikinci model isteği reddedince zincir duruyor (`UPSTREAM_REJECTED`). Sunucuya dokunulmadı; öneri raporda.
- Commit yok, push yok.
- Açık eksikler: YouTube yorum kutusu bulunamıyor (adı değişmiş); sesle fotoğraf seçme her zaman bitmiyor; uçak modu, gerçek insan sesi ve hoparlör yankısı denenmedi.

## 27.12.2026 akşam: duyma, "durdur", yorum ve bulut turu
- Yapılanlar: isteğe bağlı bulut kulağı (kapalı gelir), telefonda ikinci küçük kulak, evet/hayır ve miktar sözleri, "durdur" ayrımı, YouTube yorumu, buluttan ısrarla cevap alma, "tekrar dene". Gerekçeler: `docs/SAPMALAR.md` son dokuz satır.
- Ölçümler: `docs/olcum/bulut-modelleri-2026-12-27.md`. Yeni test listesi: `docs/SENIN-TESTLERIN.md` (baştan yazıldı).
- Telefonda sessiz denendi: süre uzatma/kısaltma, alarm kaydırma, sayfa kaydırma, çalan videoyu durdurma ve sürdürme, "kapan", "cık", "ı ıh", yorum (normal video, Shorts, sayılı panel; **gönder düğmesine basılmadan**), klavye sayfası (ilk 10-13 sn, defterden 6 sn), bulut kulağı (bilgisayar sesiyle, geçici izinle; izin kaydı eski hâline döndürüldü).
- Denenmedi: gerçek yorum gönderme, "tekrar dene" (internet kesilemediği için yalnız birim testi), Spotify/radyo durdurma, gerçek insan sesi, televizyon gürültüsü.
- Vekil yeniden yayımlandı (`36b86833-c336-43ab-9556-bbaae3a063ba`); önceki sürüme `wrangler rollback` ile dönülür.
- Açık karar: sesin buluta gidebilmesi NFG-16 ve NFG-48 ile çelişir, danışmana bildirilmeli.
- Yorum denemesi: yalnız debug sürümde `ScreenProbeReceiver --ez dry true` her şeyi yapar ama göndermez.
- Commit yok, push yok.

## 28.12.2026 gece turu (kullanıcı uyuyor; "devam et" gelince buradan sürdür)
**İzinler:** push serbest (`git push origin final:main`), her sürümde commit + push. Soru sorma. 10:50-11:30 arası telefona dokunma (11:00 alarmı onun). WhatsApp'a girme, kimseyi arama, mesaj yazma. Ses çıkmayacak (medya 0, asistan 0, bilgisayar sessizde).
**Telefon ilk değerleri:** stay_on_while_plugged_in 0, screen_off_timeout 600000, parlaklık 77/elle, medya 0, zil sessiz, bluetooth 0, mobil veri 0, wifi 1, döndürme 0. Nöbet betiği ekranı açık tutar; sonda stay_on 0 yapılır.
**Ekran nöbeti (28.12, 02:13):** screen_off_timeout geçici olarak 86400000; telefonda `/data/local/tmp/levi_nobet.sh` (150 sn'de bir tuş 59, 10:50-11:30 susar, 12:45'te kendi biter); bilgisayarda `nobet.sh`. Sonda: timeout 600000, stay_on 0, iki nöbet durdurulur, `levi_nobet.*` silinir, zamanlanmış devam işi (CronDelete) kaldırılır.
**Rıza durumu:** bulut, ses, hatırlama izinleri verilmiş; "Liva" açık.

Bulgular
- "5 dakika ekledim" deyip eklememe: One UI saati, iptalin hemen ardından gelen yeni sayacı ve iptali yutuyor; ayrıca birden çok sayaç tutuyor. Artık süre saatin kendi sayfasından okunuyor, eskisi gitmeden yenisi başlatılmıyor, yenisi görünmeden "ekledim" denmiyor.
- Nöbetçi eczane: Google sonuç sayfasındaki "yakındaki eczaneler" nöbetçi sanılıyordu. Artık yalnız nöbet sitesinin kendi sayfası okunuyor.
- "Liva" kaçırma nedeni: genel yazı modeli sözcüğü bilmiyor, 1,25 sn'lik parçalar boş yazı dönüyor; ayrıca -48 dBFS altındaki ses hiç bakılmadan atılıyor.

Plan
1. [~] Uyandırma: yalnız "Liva"yı bilen küçük model eğitildi (`tools/liva/`), telefonda sessiz denendi ("Liva feneri aç" tek nefeste). Ölçüm: `docs/olcum/liva-2026-12-28.md`. Gerçek konuşmayla yeniden eğitildi (3. versiyon). Kalan: gerçek insan sesiyle deneme.
2. [x] Anlama (1. versiyon, telefonda denendi): bilgi soruları, "resmi göster", "X indir / kaldır", nöbetçi eczane, gün+saat birlikte, "eski haline getir", süre ekleme, "bir iki fiske", "hayır, takvimi aç".
3. [~] Gereksiz onaylar kalktı (1. versiyon); Play Store sayfası maskelenmiyor. Herkese açık web sayfaları, uygulamaların kendi yazıları ve kişisel olmayan sayılar da açık (4. versiyon).
4. [~] Bulut ajanı (4. versiyon): birkaç adım tek planda, görülmeyen menüye adıyla dokunma, "Ayarlar'dan bakabilirsiniz" demeyip kendisi bakma, web sayfasında bekleme ve gerçek dokunuş. Pil sorusu 35 sn yerine 5 sn. Kalan: adla arama yalnız aşağı kaydırıyor; sayfanın göstermediği bilgilerde dolaşabiliyor.
5. [x] Uygulama içi işler ve yetenek listesi (2. versiyon, `docs/ISLEMLER.md`). WhatsApp konum/kişi gönderme yazıldı ama telefonda denenmedi.
6. [~] Akıcı sohbet (3. versiyon): tam ve zararsız bir komut duyulunca cümlenin bittiği ~0,5 sn'de anlaşılır (önce ~1,7); uzak ve kısık ses yükseltilir; "Liva" ile komut arasında söz kaybolmaz. Video sarma gerçekten çalışır. Kalan: iki konuşma sırası arasındaki kısa boşlukta söylenen söz.
7. [~] Arayüz: dinlerken/çalışırken ekranın kenarında ince ışık (3. versiyon).
8. [x] Söyleyiş taraması (5. versiyon): 633 günlük cümle kurallardan geçirildi, yanlış çıkanlar düzeltildi ve kalıcı teste kondu (`soyleyisler.txt`). Genel bilgi soruları ekransız sorulup 2-3 sn'de cevaplanıyor.
9. [x] Tek nefeste iki iş (6. versiyon, telefonda sessiz denendi): `ikiis.txt` içinde 50 cümle. Turlar arası mikrofon devri ile art arda sorular kaybolmuyor.
10. [x] Sayfadaki cevabı sesli söyleme (pil, mobil internet), YouTube kanalı açma (7. versiyon, telefonda denendi). Çalan alarmı susturma/erteleme yazıldı, gerçek alarmla denenmedi.
11. [x] İş sürerken yeni komut (eskisi hemen bırakılır), öndeki ekrana göre anlama, listede doğru satıra dokunma, site içi arama (8. versiyon, telefonda sessiz denendi).
12. [x] Yazıyı bütün cümlelerle ve parça parça okuma, reklamsız "ilk sonucu aç", adıyla site açma, eşya yeri hatırlama, okunanların buluta gitmemesi (9. versiyon, telefonda sessiz denendi).
13. [x] Hız (10. versiyon): bulut öncesi hazırlık 1,5-2 sn yerine 0,1-0,5 sn (telefonda ölçüldü). Kalan: ücretsiz modeller ara sıra 5-9 sn sürüyor.
14. [x] Üçüncü söyleyiş taraması (11. versiyon): 70 yeni cümle; yazı tipi sayfası, "torunumla konuşmak istiyorum", bilet/otel arama, "buradan ... nasıl giderim", "su içmemi hatırlat" adında "su"nun kaybolmaması. Hatırlatmalar yalnız birim testiyle sınandı.
15. [x] Güvenlik ve akıcılık (12. versiyon): söylenmeyen ayar sorulmadan değişmez; bulut beklenirken gelen yeni komut bekletilmez (ekran okunurken verilen "vazgeç" kayboluyordu); yukarı doğru arama; yorumları kapatma; 95 yeni cümle.
16. [x] Telefon bakımı söyleyişleri (13. versiyon): yavaşlama, yer açma, ekranın kapanması, internetin çalışmaması, acil durum bilgileri; 58 yeni cümle. Ana ekranda "beğen" gibi sözlere anında cevap.
17. [~] "Neler söyleyebilirim?" sayfası, yeni ikonlar, Konuş düğmesinde nefes halkası, bağlaçsız iki iş, hoparlörden arama, 107 yeni cümle (14. versiyon). Birim testleri geçti; yeni sayfanın görünümü ve hoparlörden arama telefonda denenmedi.
18. [x] Yeni beyin, 1. aşama (15. versiyon): canlı konuşma, araçlar, ekran ajanı, sessiz kapanma; eski bulut planlayıcısı, maskeleme ve gömme modeli silindi. Telefonda bilgisayar sesiyle sessiz denendi; gerçek insan sesiyle denenmedi. Ölçüm: `docs/olcum/yeni-beyin-2026-12-28.md`.
19. [x] Yeni beyin, 2. aşama (16. versiyon): internette araştırma, işe yarayan yolu izleme, ayar sayfasını doğrudan açma, numarayı parça parça alma ve biçim değiştirme; vekildeki `/v1/generate` silindi. Telefonda bilgisayar sesiyle sessiz denendi. Araştırıp bulduğunu ekranda uygulama telefonda görülmedi, yalnız araştırıp dürüst cevap verme görüldü. Ölçüm: `docs/olcum/yeni-beyin-2026-12-28.md` sonundaki ek.
20. [~] Yeni beyin, 3. aşama (17. versiyon): "Sesimi tanıt" sayfası, kayıtlarla eğitim aracı (`tools/liva/sesim.py`), konuşma kapanınca "Liva"nın hemen duyulması, ulaşılmayan kodun silinmesi. Hepsi yapay sesle, sessiz denendi. Kalan: kullanıcının gerçek kayıtlarıyla eğitim. Uygulamadaki "Liva" modeli değişmedi. Ölçüm: `docs/olcum/liva-2026-12-28.md` sonundaki ek.
21. [~] Kullanıcının 29.12 geri bildirimi (18. versiyon): "Sesimi tanıt" artık ses yüksekliğini beklemiyor; "Beni açan sesleri sakla" (kapalı gelir); bir iş, istenen sonuç oluşunca bitiyor ("sesliye al" zili ve bildirimi duyulur yapar); araştırıp bulduğunu ekranda uygulama telefonda bir kez görüldü; arama ve WhatsApp mesajı son soruya kadar denendi, "hayır" denince bırakıldı. Kalan: Levi'nin kendi kendine açılmasının nedeni bulunamadı; 16 kaydın yeniden alınması ve eğitim; "sesliye al" telefonda denenmedi.
22. [x] Xiaomi (19. versiyon): ilk kurulum, ana ekran taraması 6 sayfa ve 5 klasörde telefonda denendi; pencere açma izni kurulumda hatırlatılıyor. Samsung'da 29.12 akşamı bir kez denendi: 12 sn, 6 klasör, 41 uygulama. Ayrıntı: `docs/RAPOR-2026-12-29-XIAOMI.md`, kurallar: `docs/ANA-EKRAN-TARAMASI.md`.
23. [~] Kullanıcının 29.12 akşamı geri bildirimi (20. versiyon): ekran ajanı döngüye girmez (iş haritası, `/v1/advise`, ikinci takılmada somut soru), konuşma, bulut ve ajan aynı bağlamı görür, uygulamanın içindeki istek orada aranır, çubuklar yüzdeyle ayarlanır, dolu giriş kutuları sorulmaz, "kendi sesin" yalnız Levi'nin sesidir. Kendi kendine açılmanın nedeni saklanan seslerde bulundu (hafif arka plan konuşması) ve kesildi. "Liva" modeli kullanıcının kayıtlarıyla eğitilip kondu (duyma %59 → %81). Telefonda sessiz denendi; ses yükselten işler ve gerçek insan sesi denenmedi. Kalan: kullanıcının denemesi (`docs/SENIN-TESTLERIN.md` U1-U8). Ölçüm: `docs/olcum/yeni-beyin-2026-12-28.md` sonundaki ek.
