# Telefon turu, 25.12.2026

Telefon: Galaxy A15 (SM-A155F), Android 17, One UI 9, Türkçe, 1080x2340, animasyonlar kapalı (telefon sahibinin ayarı).
Komutlar sesle değil, geliştirme derlemesindeki yazılı komut ekranıyla verildi. Bu yüzden konuşma tanımanın doğruluğu bu turda **ölçülmedi**.

## 1. Gemini ile bilinmeyen işler (Ayarlar ve Saat)

Rıza açık, ekran metni maskeli. Son turda 12 görevden 11'i hedefe ulaştı. İlk turda bu sayı 5'ti; aradaki farkı düzeltmeler getirdi.

| Görev | Sonuç | Süre (sn) |
|---|---|---|
| Yazılım sürümü | Oldu | 21,5 |
| Depolama | Oldu (kararsız: önceki turlarda birkaç kez olmadı) | 20,7 |
| Ekran zaman aşımı | Oldu | 12,1 |
| Kilit ekranı | **Olmadı**: "Ekran" sayfasında durdu (önceki turda 15,7 sn'de olmuştu) | 5,4 |
| Dünya saati | Oldu | 6,5 |
| Kronometre | Oldu | 9,8 |
| Klavye | Oldu | 17,6 |
| Gezinme çubuğu | Oldu | 16,1 |
| Yazı tipi stili | Oldu | 12,1 |
| Pil kullanımı | Oldu (önceki bir turda yanlış sayfada bitti) | 20,3 |
| Varsayılan uygulamalar | Oldu | 16,5 |
| Göz rahatlığı | Oldu | 8,7 |

Her görev son turda bir kez koşuldu. Aynı görev turdan tura değişebiliyor; 11/12 kesin bir başarı oranı sayılmamalıdır.

## 2. Günlük işler, üç tur

Sonuç cümlesine değil, telefonun gerçek durumuna bakıldı.

- 3/3: bluetooth aç/kapat, karanlık mod aç/kapat, ekran döndürme aç/kapat, rahatsız etme aç/kapat, konum aç/kapat, parlaklık tam ve %50,
  fener aç/kapat, haritada eczane, internette arama, hava durumu, kamera, hesap makinesi, bildirimler, ayarlar.
- 1. ve 2. turda oldu, 3. turda geçersiz: geri dön, ana ekrana dön, saat, şarj, "ne yapabilirsin". Aynı anda ikinci bir deneme betiği çalıştığı için
  3. turun bu bölümü sayılmadı; işler sonra ayrı ayrı denendi ve oldu.
- "Yazıları büyüt": 2. ve 3. turda **olmadı** ("Yazı tipi stili" satırına dokunuyordu). Düzeltmeden sonra ardışık 10'dan fazla denemede oldu.
- Üç kez tekrarlanmadı: alarm, zamanlayıcı, ses, sessiz kipi. Kütüphanede ses çıkmaması için yalnız daha önce 1-2 kez denenmişti.

## 3. Dayanıklılık

- İş sürerken "dur", ekran döndürme, uygulama değiştirme, geri tuşu: iş temiz bitti, çökme ve donma yok.
- 150 komut (3 x 50): yarım kalan 0, süreç hiç yeniden başlamadı. Bellek (PSS) 111 MB'tan 138 MB'a çıkıp orada kaldı.

## 4. Farklı ekran

- 720x1520 @ 340 benzetiminde bluetooth, parlaklık ve yazı boyutu çalıştı. Kapanmayan işaret halkaları, bölünen uzun kelimeler ve
  "Dur" düğmesinin altında kalan kaydırma bu denemede bulundu ve düzeltildi.
- Hareketle gezinme açıkken de çalıştı.
- Başka markada gerçek telefon **denenmedi** (yalnız sahte ekran ağaçlarıyla birim testi).

## 5. Öğretme modu

Bir betik kullanıcının yerine geçti: halkaya dokundu, oku izledi, bazen bilerek yanlış yere dokundu.

- Sonuna kadar gidenler: bluetooth, fener, parlaklık, konum, karanlık mod, yazı boyutu, döndürme, rahatsız etme, alarmları görme, zamanlayıcı.
  Alarm kurma dersi "Kaydet"ten önce durduruldu.
- Yanlış dokunuş kimi zaman fark edilmiyordu (yanlış sayfada "yukarı kaydırın" deniyordu). İki nedeni vardı: dokunma bilgisi yeni sayfadan sonra
  geliyordu; kaydırma istenirken bir satıra dokunulması hiç yargılanmıyordu. İkisi de düzeltildi. Son derlemede bilerek
  yanlış dokunuşlu deneme: yazı boyutu 6/6, karanlık mod 6/7. Olmayan denemede iki farklı yere yarım saniye arayla dokunuldu; ikinci dokunuş
  yargılanmadı, 20 saniye sonra "Yardım ister misiniz?" dendi. Bu durum **açık**. Yazı boyutunun üç denemesi sayılmadı: ders çok kez
  başarıldığı için uygulama bilerek halkasız kısa anlatıma geçmişti ve betik halka olmadan ilerleyemiyor.

## Sınırlar

Sesle komut, takip dinlemesi, "Hey yardımcı", arama, SMS, WhatsApp, Wi-Fi, mobil veri ve uçak modu bu turda denenmedi; `docs/SENIN-TESTLERIN.md` dosyasındadır.
Tek telefon, tek dil, tek Android sürümü kullanıldı.
