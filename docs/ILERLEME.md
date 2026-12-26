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
