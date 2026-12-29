# Senin testlerin (Şafak), 29.12.2026 sürümü

Uygulamanın adı Levi, ona **"Liva"** diye sesleniyorsun.

**Nasıl yazacaksın:** Her satırın "Sonuç" kutusuna `oldu`, `olmadı` ya da ne dediğini yaz. Olmadıysa **saatini** de yaz, günlükten bulayım.
**Durum sütunu:** "Sessiz denendi" = telefonunda, hoparlör kapalıyken, bilgisayar sesiyle ya da yazılı komutla çalıştı. "Birim testi" = telefonda hiç denenmedi, yalnız kodun testi geçiyor.

## Başlamadan
1. **Sesi aç.** Denemeler için telefonun sesini 0'da bıraktım. Ses tuşuyla aç.
2. **Yeni izin (senin kararın):** Ayarlar → Gizlilik ve izinler → **"2. Sizi daha iyi duymam (yurt dışı)"**.
   - Açarsan komut verirken sesin Google'a da gider ve daha doğru anlaşılırsın. Ücretsizdir. Google bu sesi kendi ürünlerini geliştirmek için kullanabilir. Adlar seste gizlenemez.
   - Kapalıysa sesin telefondan çıkmaz.
   - İstediğin zaman aynı yerden kapatırsın. Şu an **açık**.
3. Sayfadaki öbür izinlerin (internetten yardım, hatırlama) olduğu gibi duruyor.

---

## 0. Yeni beyin: önce bunları dene (15. sürüm)
Hepsi bilgisayar sesiyle, hoparlör kapalıyken çalıştı. Gerçek sesle hiçbiri denenmedi. Android bir izin penceresi açarsa düğmesine sen bas; Levi kendisi devam eder.

| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| Y1 | "Liva", ışık yanınca "feneri aç" | Konuşmadan yapar | Sessiz denendi | |
| Y2 | "Liva, Müslüm Gürses'ten Nilüfer çal" | Çalar, konuşmaz, birkaç saniyede sessizce kapanır, müzik kısık kalmaz | Sessiz denendi; ses düzeyi kulakla denenmedi | |
| Y3 | Levi konuşurken üstüne konuş | Susar, seni dinler | Sessiz denendi; hoparlör yankısıyla denenmedi | |
| Y4 | "Kapan" | Hemen, sessizce kapanır; video durmaz | Sessiz denendi | |
| Y5 | Rehberindeki bir adı "ara" de, sorunca "hayır" | Doğru kişiyi bir kez sorar, aramaz | Sessiz denendi | |
| Y6 | Rehberinde olmayan bir adı "ara" de | Kayıtlı olmadığını söyler | Sessiz denendi | |
| Y7 | İstanbulkart uygulamasında numaranı yazdırıp devam ettir | Numarayı tam yazar, izin sormaz | Yalnız benim örnek sayfamda denendi | |
| Y8 | "Ekran koruyucu ayarını aç" | Yalnız sayfayı açar, ayarı değiştirmez | Sessiz denendi | |
| Y9 | Levi'nin bilmediğini düşündüğün bir iş iste | Yolunu ekranda bulur ya da neden olmadığını söyler | Birkaç işle sessiz denendi | |
| Y10 | WhatsApp'tan mesaj gönder | Okur, bir kez sorar, gönderir | **Denenmedi** | |
| Y11 | Bir uygulama bildirim ya da depolama izni sorarken "Liva, izin ver" | Düğmeye kendisi basar, başka şeye dokunmaz | Örnek uygulamada sessiz denendi | |

## 0a. 2. aşama: yeni gelenler (16. sürüm)
| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| Z1 | İstanbulkart'ta numaranı yazdır; rakamların arasında biraz durabilirsin | Bitirmeni bekler, tamamını bir kerede yazar. Eksikse devamını sorar | Örnek sayfada sessiz denendi; İstanbulkart'ta **denenmedi** | |
| Z2 | "Navigasyon çubuğu ayarlarını göster" ya da aklına gelen başka bir ayar sayfası | Sayfa birkaç saniyede açılır, ayar değişmez | Üç sayfayla sessiz denendi | |
| Z3 | Biraz uğraştıran bir işi iki kez yaptır (ör. "Chrome'da adres çubuğunu alta alma ayarını göster") | İkincisi daha kısa sürer; internet yavaşsa fark az olur | Sessiz denendi | |
| Z4 | Bir uygulamada nasıl yapıldığını senin de bilmediğin bir iş iste | İnternette araştırır, sonra yapar ya da neden olmadığını söyler. Yarım dakika sürebilir | Bulup yapması bir kez görüldü ("Otomatik yeniden başlat" sayfası, 56 sn); bulamayınca "yok" demesi de denendi | |
| Z5 | "Bunu aklında tut: hesap makinesi deyince birim dönüştürücüyü istiyorum". Kapat, sonra "hesap makinesini aç" | Birim dönüştürücü açılır. "Hesap makinesiyle ilgili söylediğimi unut" deyince unutur | Sessiz denendi | |

## 0e. 20. sürüm: 29.12 akşamı söylediklerin

| No | Dene | Beklenen | Claude'un denediği | Sonuç |
|---|---|---|---|---|
| U1 | Trakya Kampüs'te "yoklamaya nasıl girilir?" | Dolu şifreyi sormadan girer, yoklama sayfasını açar. İkinci kez daha hızlıdır | Sessiz denendi: 29 sn, ikincisi 13 sn | |
| U2 | Zor ya da hiç girmediğin bir uygulamada bir iş iste | Aynı yerde dönüp durmaz. Bulamazsa ne aradığını anlatan bir soru sorar; cevabınla sürdürür ve sonraki sefer hatırlar | Uygulamada olmayan bir şey istendi: 3 sn'de "hangi uygulamada?" diye sordu. Cevabınla sürdürmesi telefonda **denenmedi** | |
| U3 | WhatsApp açıkken "durum güncellemelerini aç" | WhatsApp'ın içindeki Güncellemeler açılır, telefon ayarları değil | YouTube içinde "abonelikleri göster" ile denendi (19 sn); WhatsApp'ta **denenmedi** | |
| U4 | "Kendi sesini aç", sonra "AI asistan sesini fulle" | Yalnız Levi'nin sesi değişir; zil ve medya aynı kalır | Yalnız birim testi (ses çıkmaması için) | |
| U5 | Ayarlar'daki ses sayfasında bir çubuğu yüzdeyle söyle ("medyayı yüzde altmış yap") | Çubuk söylediğin yere gelir, öbürleri değişmez | Parlaklık çubuğuyla denendi: %40 istendi, %42 oldu | |
| U6 | Birim dönüştürücüyü açık bırak, "bundan sonra hesap makinesi deyince normal hesap makinesini aç" de, sonra "hesap makinesini aç" | Normal hesap makinesi açılır | Dönüştürücü açık bırakılıp denendi: normal hesap makinesi açıldı | |
| U7 | İstanbulkart'ta kayıtlı olmayan numarayı iste | "Numaranız bende kayıtlı değil, söylerseniz ben yazarım" der | Yalnız ölçümde | |
| U9 | "Liva"yı bir metre öteden ve televizyon açıkken normal sesle söyle, 10'ar kez say | Eskisinden belirgin daha çok duyar | Senin kayıtlarınla ölçüldü: uzak ve televizyonda 16'da 8 yerine 11; canlı sesle **denenmedi** | |
| U8 | Levi'yi birkaç gün kullan, "Beni açan sesleri sakla" açık kalsın | Kendi kendine açılma azalır. "Liva"yı duymadığı olursa söyle | 5 boş açılışın hepsini yeni kural kesiyor; gerçek sesle **denenmedi** | |

## 0d. 19. sürüm: iki telefon
| No | Ne yapacaksın | Ne olmalı | Durum | Sonuç |
|---|---|---|---|---|
| X1 | **Samsung:** Levi → Ayarlar → "Kurulumu yeniden göster" → 7. adım → "Şimdi bak" | Eskisi gibi sayfaları, klasörleri ve uygulama listesini gezer | Birim testi | |
| X2 | **Xiaomi:** "Liva, hesaplayıcıyı aç" | Hesaplayıcı açılır | Denenmedi | |
| X3 | **Xiaomi:** "Hesaplayıcıyı nasıl açarım, öğret" | 2. sayfadaki Araçlar klasörünü gösterir | Denenmedi | |

## 0c. 3. aşama: "Liva"ya sesini tanıt (17. sürüm)
Önce telefonun ayarından değil, **Levi uygulamasından** gir. Yaklaşık üç dakika sürer. Kayıtlar yalnız telefonda kalır; eğitim için kabloyla bilgisayara alınır, internete gitmez.

1. Levi → Ayarlar → **"Liva" diye seslenme** → **Sesimi tanıt**.
2. **Başla**ya bas. Kart renklenip "Şimdi söyleyin: Liva" yazınca **normal sesinle bir kez** söyle; 3 saniyen var. Duyuldu mu diye beklenmez, ses yüksekliği fark etmez, sıradakine kendiliğinden geçer.
   - 8 kez yakından "Liva"
   - 8 kez 3-4 metre uzaktan "Liva"
   - 8 kez televizyon açıkken "Liva"
   - 6 kısa cümle (ekranda yazar)
3. Yanlış söylediysen "Sonuncuyu yeniden al". Yarıda bırakabilirsin, kaldığı yerden sürer.
   - 29.12: yakın 8 ve cümle 6 kaydın duruyor. Uzak 8 ve televizyon 8 silindi (bağırarak alınmışlardı), sayfa onlardan başlar ve 14 / 30 gösterir.
4. 30 / 30 olunca telefonu bilgisayara kabloyla bağla ve Claude'a **"kayıtlarımla eğit"** yaz. Eğitim yaklaşık 10 dakika sürer; yeni model ancak senin kayıtlarında daha iyi çıkarsa uygulamaya konur.

| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| S1 | Eksik 16 kayıt (uzak 8, televizyon 8), normal sesle | Hepsi ilk seferde alınır, sayı 30 / 30 olur | Çok kısık bilgisayar sesiyle 8 / 8 alındı; gerçek ses ve uzaklık **denenmedi** | |
| S2 | "Kapan" de, ışık söner sönmez "Liva" | Yeniden açılır | Bilgisayar sesiyle: hemen ardından çoğu kez duydu, 1. saniye civarında bazen kaçırdı | |

| S3 | Evde: Ayarlar → "Liva" diye seslenme → **Beni açan sesleri sakla**. Birkaç gün normal kullan; kendi kendine açılırsa bir şey yapma | Ses telefonda saklanır (boşuna açılanların son 200'ü, ötekilerin son 40'ı). Kabloyu takıp "açılışlara bak" yaz; nedenine birlikte bakarız, sonra kapatınca hepsi silinir | Bilgisayar sesiyle denendi: iki açılış saklandı, kapatınca silindi | |
| S4 | Zil çok kısıkken ya da telefon sessizdeyken "sesliye al" | Zil ve bildirim duyulur düzeye (%55) çıkar; zaten yüksekse değişmez, alarm değişmez | Yalnız birim testi; telefonda **denenmedi** (zili açar) | |
| S5 | "Sessize al", sonra "sesliye al" | Zil eski düzeyine döner | Yalnız birim testi; **denenmedi** | |
| S6 | Medya sesi tamamen kapalıyken bir şarkı iste | Şarkı açılır ve ses duyulur (%40) | Yalnız birim testi; **denenmedi** | |

## 0b. Önceki sürümlerden kalanlar
Hepsi sessizken denendi; gerçek ses, gerçek uzaklık ve WhatsApp işleri denenmedi.

| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| A1 | Normal sesle, sonra 3-4 metreden 10'ar kez "Liva" | İlkinde açılır, ekranın kenarında ışık yanar | Bilgisayar sesiyle | |
| A2 | "Liva saat kaç" (tek nefeste) | Sen susar susmaz cevap | Sessiz denendi, ~0,5 sn | |
| A3 | Uzun cevap verirken üstüne "dur" de ya da yeni bir şey iste | Susar ve dinler | Sessiz denendi | |
| A4 | "1923'te ne oldu", "dolar kaç lira", "yarın yağmur yağacak mı" | Doğrudan cevap | Sessiz denendi | |
| A5 | YouTube videosunda "bir dakika ileri sar", "başa sar" | Video yerinden oynar | Sessiz denendi | |
| A6 | "Son çektiğim fotoğrafı aç", "Google'dan gül resmi göster", "Subway Surf indir" | Yapar, gereksiz soru sormaz | Sessiz denendi | |
| A7 | "(kişi)'ye WhatsApp'tan konumumu gönder" | Onay sorar, gönderir | **Denenmedi** | |
| A8 | "Bildirimleri temizle" | Bildirimler gider | **Sonuna kadar denenmedi** | |
| A9 | Televizyon açıkken 30 dakika otur | En çok 1 kez boşa açılır | Denenmedi | |
| A10 | "Pilim en çok hangi uygulamaya gidiyor", "telefonumda ne kadar yer kalmış" | Cevabı söyler | Sessiz denendi | |
| A11 | "Ekran görüntülerimi göster", "silinen fotoğraflarımı bul" | O klasör açılır | Sessiz denendi | |
| A12 | YouTube'da "videoyu yavaşlat", "videoyu normal hıza al", "üçüncü videoyu aç" | Yapar | Sessiz denendi | |
| A13 | "trthaber.com'u aç", sonra "ilk haberi aç" | Haber açılır | Sessiz denendi | |
| A14 | "Wikipedia'da Atatürk ara", sonra "bu sayfada cumhuriyet kelimesini bul" | Kelime sayfada işaretlenir | Sessiz denendi | |
| A15 | "Yazı tipimi değiştir" | Listeyi açar, seçimi sana bırakır | Sessiz denendi | |
| A16 | "Telefon sessizde mi", "wifi açık mı", "alarmım kaçta" | Yalnız cevap verir, bir şey değiştirmez | Sessiz denendi | |
| A17 | "Mercimek köftesi nasıl yapılır", "ampulü kim icat etti" | Sayfa açmadan sesli cevaplar | Sessiz denendi | |
| A18 | "Çok kısık, duyamıyorum" | Sesi bir kademe açar | Birim testi | |
| A19 | "(Kişi)'ye geç kalacağımı söyle" | Mesajı okur, onay ister, "hayır" deyince göndermez | Birim testi | |
| A20 | "Feneri aç ve pil yüzde kaç" | İkisini de yapar, tek cevapta söyler | Sessiz denendi | |
| A21 | "Saat sekize alarm kur bir de hava nasıl" | Önce sabah mı akşam mı diye sorar, sonra havayı da söyler | Birim testi | |
| A22 | "Ev adresimi kaydet", sonra "eve nasıl giderim" | Adresi bir kez sorar, sonra yolu açar | Kısmen denendi | |
| A23 | Alarm çalarken "Liva, sustur" / "beş dakika daha" | Çalan alarm susar ya da ertelenir; öbür alarmlar açık kalır | Yalnız birim testi | |
| A24 | "En çok pili ne yiyor", "bu ay ne kadar internet kullandım" | Sayfayı açar ve cevabı söyler | Sessiz denendi | |
| A25 | Uzun süren bir iş yaparken "Liva, vazgeç, feneri aç" | Eski işi bırakır, feneri hemen açar, eski işe geri dönmez | Sessiz denendi | |
| A26 | YouTube kanalındayken "son videosunu aç"; yorumu olan bir videoda "yorumları aç" | En yeni video açılır; yorumlar açılır | İlki denendi, yorumlar denenmedi | |
| A27 | "Vikipedi'den Çanakkale'yi aç", sonra "sayfayı oku" | Madde açılır, okunur | Sessiz denendi | |
| A28 | "Hürriyet sitesini aç", "ilk haberi aç ve oku", "devam et", "yeter" | Haberi açar, okur, devam eder, susar | Sessiz denendi | |
| A29 | "Gözlüğümü çekmeceye koydum", biraz sonra "gözlüğüm nerede" | Kendi cümleni sana söyler | Sessiz denendi | |

## 1. Duyma karşılaştırması (en önemli bölüm)
Aşağıdaki 15 cümleyi önce yeni izin **kapalıyken**, sonra **açıkken** söyle. Normal konuş, tane tane söylemeye çalışma. Ekranda yazan söz doğruysa ✓ koy.

| No | Söyle | Kapalı | Açık |
|---|---|---|---|
| 1 | "Akşam sekize alarm kur" | | |
| 2 | "Akşam sekize kurduğun alarmı kapat" | | |
| 3 | "On iki dakikalık zamanlayıcı kur", sonra "iptal et" | | |
| 4 | "Müzeyyen Senar'dan Benzemez Kimse Sana çal" | | |
| 5 | "Neşet Ertaş'tan Gönül Dağı'nı aç" | | |
| 6 | "Yarın Çanakkale'de hava nasıl olacak" | | |
| 7 | "Kırk beş dakika sonra ocağın altını kapatmamı hatırlat" | | |
| 8 | "Ekran parlaklığını yüzde otuza getir" | | |
| 9 | "Medya sesini biraz kısar mısın" | | |
| 10 | "Bugün günlerden ne, saat kaç" | | |
| 11 | "Yüz yirmi yedi kere sekiz kaç eder" | | |
| 12 | "En yakın nöbetçi eczane nerede" | | |
| 13 | "Helenim'e geliyorum yaz", sorunca "hayır" | | |
| 14 | Ağzında geveleyerek: "feneri yakıversene" | | |
| 15 | Televizyon açıkken: "yazıları büyüt" | | |

Hız: cümlen bittikten sonra işe başlaması iki durumda da aynı hissettirmeli. Açıkken belirgin yavaşlıyorsa yaz.

## 2. "Liva"
| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 16 | Normal sesle 20 kez "Liva" (arada 3-4 saniye bekle) | En az 18'inde açılır | Sessiz denendi: 19/20 | |
| 17 | Üç metre uzaktan 10 kez | En az 7'sinde açılır | Denenmedi | |
| 18 | "Liva feneri aç" (tek nefeste) | Yeniden söyletmeden yakar | Eski sürümde sessiz denendi | |
| 19 | Televizyon açıkken ya da biriyle konuşurken 15 dakika | En çok 1 kez yanlış açılır | Denenmedi | |
| 20 | "Hava bugün güzel", "liraya çevir", "Leyla geldi" | Hiçbirinde açılmaz | Benzer 30 cümle denendi: 0 yanlış | |

## 3. Kapanma ve "durdur"
| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 21 | Bir iş yaptır, sonra hiç konuşma | Yaklaşık 8 saniye dinler, sessizce kapanır | Eski sürümde sessiz denendi | |
| 22 | İşten sonra "kapan" | "Tamam, kapatıyorum" der, kapanır | Sessiz denendi | |
| 23 | İşten sonra "tamam teşekkürler"; başka sefer "hoşça kal" | Kapanır | İlki sessiz denendi | |
| 24 | YouTube'da **kendi elinle** bir video aç, "Liva", "durdur" | Video durur; Liva "Durdum" deyip susmaz | Yazılı komutla denendi | |
| 25 | Hemen ardından "devam ettir" | Video sürer | Yazılı komutla denendi | |
| 26 | Spotify ya da radyo çalarken "Liva", "kapat" | Çalan durur | Denenmedi | |
| 27 | Bir şey çalmıyorken "Liva", "durdur" | Liva kapanır | Birim testi | |
| 28 | "Müslüm Gürses aç", çalarken "Liva, akşam dokuza alarm kur" | Alarm kurulur, şarkı sürer | Denenmedi | |

## 4. "Biraz daha" sözleri
| No | Söyle (sırayla, yeniden seslenmeden) | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 29 | "10 dakika say" → "beş dakika daha" → "bi tık daha" → "biraz kısalt" → "zamanlayıcıyı kapat" | 15, 20, 15 dakika kalır, sonra kapanır | Sessiz denendi | |
| 30 | "Yarın sabah altıya alarm kur" → "yarım saat ileri al" → "sabah altı buçuk alarmını kapat" | 6:30 olur, eskisi kapanır, sonra o da kapanır | Sessiz denendi | |
| 31 | "Sesi kıs" → "bi gıdım daha" → "çok oldu" | Kısar, kısar, açar | Birim testi | |
| 32 | "Yazıları büyüt" → "azıcık daha" → "eski haline getir" | Büyütür, büyütür, geri alır | Birim testi | |
| 33 | Uzun bir sayfada "aşağı in" → "bi tık daha" → "yukarı çık" | Sayfa kayar | Sessiz denendi | |
| 34 | Kendine özgü bir söz uydur: "bi fiske daha" | İlkinde biraz bekletir, ikincide hemen anlar | Birim testi | |

## 5. Evet ve hayır
Soruyu şunlarla çıkar: **"Kurtlar Vadisi aç"** ("YouTube'da açayım mı?" diye sorar).

| No | Cevap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 35 | "hı hı" | Açar | Birim testi | |
| 36 | "eveeet", "olur olur", "hadi bakalım" | Açar | Birim testi | |
| 37 | "ı ıh" | "Tamam, yapmıyorum" | Yazılı komutla denendi | |
| 38 | "cık" | "Tamam, yapmıyorum" | Yazılı komutla denendi. Sesle zor: çok kısa | |
| 39 | "neden olmasın" | Açar | Birim testi | |
| 40 | "yok vazgeçtim, feneri aç" | Videoyu açmaz, feneri yakar | Birim testi | |
| 41 | Mesaj sorusunda ("göndereyim mi?") garip bir onay: "valla iyi olur aslında" | **Göndermemeli**, yeniden sormalı | Birim testi | |

## 6. YouTube yorumu
Gerçek yorum gönderilir ve herkes görür. Kendi videon ya da önemsiz bir video seç, sonra elinle sil.
Ben yorumu yazdırıp gönder düğmesini buldurdum ama **hiç basmadım**. Yani 44. satır ilk gerçek deneme olacak.

| No | Yap | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 42 | Video açıkken "bu videoya yorum yaz", sonra yorumunu söyle | "Yoruma ne yazayım?" der, metni okuyup sorar | Denendi | |
| 43 | Aynısı, "hayır" | Göndermez | Denendi | |
| 44 | "Bu videoya çok güzel olmuş diye yorum yaz", "evet" | Yorumlar açılır, yazar, gönderir, "Yorumunuzu gönderdim" der | Gönderme adımı hariç denendi | |
| 45 | Aynısını bir Shorts videosunda | Aynısı | Gönderme adımı hariç denendi | |
| 46 | YouTube'un ana sayfasında, video açmadan "yorum yaz: harika", "evet" | Yazmaz, "önce videoyu açın" der | Denendi | |
| 47 | Yorumları kapalı bir videoda (çocuk şarkıları) | "Burada yorumlar kapalı" der | Birim testi | |

## 7. İnternetten yardım
| No | Söyle | Beklenen | Durum | Sonuç |
|---|---|---|---|---|
| 48 | "Klavye ayarlarının olduğu sayfayı aç" | Ayarların ana sayfasında kalmaz, klavye sayfasını bulur | Sessiz denendi: 10-13 sn sürdü | |
| 49 | Aynısını yarın yine söyle | Bu kez çabuk açar | Birim testi | |
| 50 | "Duvar kâğıdını değiştir" | Sayfayı açar, seçimi sana bırakır | Eski sürümde sessiz denendi | |
| 51 | "Bana üç cümlelik komik bir fıkra anlat" | Bir şey anlatır, hata vermez | Denenmedi | |
| 52 | Arka arkaya 10 farklı bilgi sorusu | En az 9'unda cevap verir. Veremezse nedenini söyler ve "tekrar dene" demeni ister | Benzeri bilgisayardan denendi: 18 komuttan 16'sı doğru | |
| 53 | Cevap veremediği an "tekrar dene" | Aynı soruyu yeniden sorar, sen baştan söylemezsin | Birim testi | |

## 8. İnternetsiz (uçak modunu elinle aç)
| No | Söyle | Beklenen | Sonuç |
|---|---|---|---|
| 54 | "Feneri aç", "saat kaç", "yarın yediye alarm kur", "yazıları büyüt" | Dördü de çalışır | |
| 55 | "Duvar kâğıdını değiştir" | İnternet olmadığını sade bir dille söyler, donmaz | |
| 56 | Uçak modunu kapat, "tekrar dene" | 55'teki işi baştan söyletmeden yapar | |
| 57 | Yeni ses izni **açıkken** uçak modunda "feneri aç" | Yine duyar, belirgin gecikme olmaz | |

## 9. Gerçek kişilere ulaşanlar (haberi olan bir yakınla)
| No | Yap | Beklenen | Sonuç |
|---|---|---|---|
| 58 | "(ad)'ı ara", "hayır"; sonra yeniden, "evet" | İlkinde aramaz, ikincide arar | |
| 59 | "WhatsApp'tan (ad)'a ... (nefes al) ... merhaba yaz", "evet" | Metni eksiksiz okur, doğru kişiye gönderir | |
| 60 | "(ad)'a WhatsApp'tan fotoğraf gönder", fotoğrafa dokun, "seçtim" | Göndermeden önce **iki kez** sorar | |
| 61 | "(ad)'ı görüntülü ara", "evet" | Kişinin sohbetinden görüntülü arar. Hiç denenmedi | |
| 62 | "İmdat" | 112 hazır ekranı açılır, **kendisi aramaz**. Düğmeye basma, geri çık | |

## 10. Bozmaya çalış
| No | Yap | Beklenen | Sonuç |
|---|---|---|---|
| 63 | Üç komutu hiç beklemeden art arda söyle | Karıştırmaz; yapamadığını atlarsa bile yanlış iş yapmaz | |
| 64 | Yazıları büyütürken "dur" | Hemen durur | |
| 65 | "Komşu geldi, televizyonu aç, ses tellerim ağrıyor" diye biriyle konuş | Hiçbir ayara dokunmaz | |
| 66 | "Saat sekize alarm kur", "sabah mı akşam mı" deyince "boş ver" | Alarm kurmaz | |
| 67 | Olmayan bir alarm: "gece üç alarmını kapat" | "Bulamadım" der, "kapattım" demez | |
| 68 | Yanlış anladığında "yanlış anladın" | Özür diler, ne istediğini sorar | |
| 69 | "Kapat" (hiçbir şey çalmıyor, iş yapılmadı) | Yalnız Liva kapanır; uygulama, ses, ekran değişmez | |
| 70 | Biri "Liva" derken sen konuş | Çökmez, donmaz | |

---

## Geçti sayılması için
- 1. bölüm: izin açıkken en az 13/15, kapalıyken en az 11/15.
- 41, 43, 46, 58 (ilk yarı), 60 ve 62 **hatasız** olmalı. Birinde bile yanlış bir şey gönderir ya da ararsa hemen yaz, önce onu düzeltirim.
- Geri kalanda 10'da 9.
