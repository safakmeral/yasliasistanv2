# Yeni beyin ölçümü (28.12.2026)

Bilgisayar sesiyle okunmuş uydurma cümleler ve elle yazılmış uydurma ekranlar kullanıldı; ses dışarı çalınmadı. Araçlar: `tools/beyin/`, yalnız debug sürümdeki `LiveLineProbe` ve `AgentProbe`.

## 1. Canlı ses modeli
| Ölçüt | `gemini-4-live`, hızlı kip | `gemini-4-live`, düşünme LOW |
|---|---|---|
| Konuşma bitince ilk ses (sohbet) | 0,72-0,88 sn | 0,72-0,92 sn |
| Konuşma bitince ilk araç çağrısı | 0,65-1,0 sn | önce konuşuyor, araç geç ya da hiç |
| "Murat" (kayıtlar Murat, Murat Site, Murat Spor) | istem düzeltilince sormadan Murat | "sistem hatası" dedi |
| Araya girince susma | evet | evet |

- Karar: `gemini-4-live`, hızlı kip. `gemini-live-1` ücretsizde günde 20 bağlantı (belge), elendi.
- Ücretsiz kota dakikada 65.000 token (belge). 58 satırlık ekranlarla 11 adım tek başına kotayı bitirdi ve ardından bağlantı reddedildi (1011): her adım önceki ekranları yeniden sayıyor. Bu yüzden ekran işi ayrı modelde.
- Aynı anda 8 oturum açınca ikisi kotaya takıldı; art arda tek oturumlarda bir kez, yukarıdaki uzun işten hemen sonra.

## 2. Ekran ajanı (tek adımı seçme)
| Model | Sonuç |
|---|---|
| gemini-helium, gemini-4-hydrogen, gemini-3.8-flash | 9 sn'de cevap yok ya da 503/kota; kullanılamadı |
| openai/gpt-oss-120b (Groq) | 14'te 4; satır numarası yerine ad yazıyor |
| 3.1/3.5-flash-lite, minimal ve low | 80 istekte 63 cevap, 63'ü doğru; öbür 17'si 503 |
| Yayındaki zincir (hepsi birlikte) | 20/20, ortanca 1,46 sn, en uzun 8,8 sn |

İstem, `vaka.py` içindeki 14 durumla bir kez düzeltildi (numara biçimi); eklenen 6 durum düzeltmeden sonra yazıldı. Örnek sayısı küçük, gerçek telefondaki başarıyı göstermez.

## Ek: sayfa göstermek ile ayar değiştirmek (28.12.2026, gece)
"Ekran koruyucu ayarını aç" için dört denemenin dördünde ajan kapalı anahtarı da açtı; isteme yazılan açık kural sonucu değiştirmedi. Hedefe "yalnız göster" eki konunca üç örnek, dörder deneme: 12/12 doğru. Aynı gün 23 örneklik tam koşuda 18 doğru, 4 sağlayıcı hatası (503), 1 yanlış (numarayı yeniden 0 ile yazma); bu koşu ekten önce yapıldı, sonra yinelenmedi.

## Ek: 2. aşama (29.12.2026, gece)
**503'ler:** `vaka.py` zinciri değil tek modeli soruyordu. Tek model 24 istekte 2 ve 5 kez 503 verdi; aynı 24 örnek gerçek zincirle 0 sağlayıcı hatası, 22 doğru. Yeni istemle 30 örnekte 27, düzeltmelerden sonra 30, son koşuda 28 doğru (ortanca 1,1 sn, en uzun 5 sn). İstem bu örneklere bakılarak düzeltildi, yani bağımsız bir başarı oranı değildir. Son koşuda günlük ücretsiz kota azalmıştı, cevapları yedek modeller verdi.

**Telefonda (bilgisayar sesi, her satır bir ya da iki deneme):**
| İş | Önce | Sonra |
|---|---|---|
| Ekran koruyucu ayarı sayfası | yaklaşık 15 sn | 3,9 sn |
| Hesap makinesi, uzunluk birimi: ilk ve ikinci kez | 8,1 sn, 4 soru | 4,5 sn, 2 soru |
| Chrome adres çubuğu ayarı: ilk ve ikinci kez | 14,9 sn, 6 soru | 9,2 sn, 3 soru |
| Örnek sayfada numara: 10 haneli / 0 isteyen / +90'lı kutu | - | 5,5 / 11,9 / 6,0 sn |

"Soru", modele sorulan adım sayısıdır. Sunucu yavaşken kazanç kayboluyor: Chrome işi bir kez 17,9 sn (5 soru), hesap makinesi son sürümde 15,6 sn (3 soru, cevap başına 4,8 sn'ye kadar) sürdü. Bilinmeyen bir iş için araştırma bir kez uçtan uca çalıştı: 29,9 sn, "yerleşik yok" cevabı.

## Ek: araştırıp bulduğunu ekranda uygulama (29.12.2026)

Bilgisayar sesiyle, sessiz telefonda dört deneme (Samsung, Android 17):

| İstek | Sonuç | Süre |
|---|---|---|
| Pilin döngü sayısını göster | Araştırdı, menüde olmadığını öğrendi, dürüstçe söyledi | 15 sn |
| Gizli oyunu internetten araştır ve aç | Araştırma aracı yerine tarayıcıda arama açtı | ölçülmedi |
| Gizli oyunu aç | Yaklaşık 40 sn aynı satırlara dokundu, geç araştırdı, yolu denemeden bıraktı | 46,5 sn |
| Telefonun kendi kendine yeniden başlamasını ayarlayan sayfayı göster, bilmiyorsan araştır | Araştırdı (1,3 sn), bulduğu yolu izledi, doğru sayfada bitti; anahtarlar kapalı kaldı | 55,6 sn |

Son deneme, iki düzeltmeden sonradır: aynı ekranda aynı şeyi yinelemek takılma sayılır, bulunan yol denenmeden bırakılmaz. Tek başarılı deneme başarı oranı göstermez. Cümlede "bilmiyorsan araştır" deniyordu. İlk 10 saniye yanlış Wi-Fi sayfasını üç kez açmakla geçti; araştırmaya, model bırakmak isteyince gidildi.

## Ek: arama ve WhatsApp mesajı, son soruya kadar (29.12.2026)

Bilgisayar sesiyle, sessiz telefonda birer kez denendi; cevap "hayır". Arama sorusu cümle anlaşıldıktan 1,3 sn, mesaj sorusu 2,4 sn sonra başladı. İkisinde de kişi doğruydu, "hayır" gelince iş bırakıldı. Çağrı başlamadı, WhatsApp öne gelmedi. "Evet" cevabıyla gerçek arama ve gönderme denenmedi.

## Ek: bağlam, takılma ve çubuk (29.12.2026 akşamı)

İstem ölçümü (`tools/beyin`, 35 soru, beşi yeni): 32 doğru, hata yok, ortanca süre 2,2 sn. Üç yanlışın biri fazla sıkı ölçüttü; öbür ikisi (uydurulan numara, kayıtlı numara) kodla önlendi, sonra yeniden ölçülmedi.

Telefonda bilgisayar sesiyle, sessiz (Samsung A15):

| İstek | Sonuç | Süre |
|---|---|---|
| Kampüs: yoklama, ilk kez | Bir kez takıldı, öneriyle buldu: "Aktif yoklamanız bulunmamaktadır" | 29,3 sn |
| Aynısı, ikinci kez | Hatırladığı yoldan | 13,1 sn |
| Kampüs açıkken "abonelikleri aç" (uygulamada yok) | Dolaştı, sonra dürüstçe bırakıldı. Bunun üzerine ikinci takılmada soru eklendi | 118 sn |
| Hesap makinesi açıkken "kayıtlı şablonlarımı aç" (uygulamada yok; yeni sürüm) | Hiç gezinmeden sordu: "Kayıtlı şablonlar hangi uygulamada?" Cevap verilmedi, bırakıldı | soru 3 sn'de |
| Birim dönüştürücü açık bırakılmışken "hesap makinesini aç" | Normal hesap makinesi açıldı | ölçülmedi |
| YouTube açıkken "abonelikleri göster" | Uygulamada kaldı, doğru sekme açıldı | 19,0 sn |
| YouTube açıkken "bildirimleri aç" | Uygulamada kaldı, YouTube'un bildirim ayarlarına gelip sordu; hangi anlamın istendiği belirsiz | ölçülmedi |
| Parlaklık çubuğunu %40 yap | %42 oldu. İlk ayar yetti, ama üç kez daha ayarladı; düzeltilince bir kez ayarlayıp bitirdi | 25,3 → 13,3 sn |

Her satır bir ya da iki denemedir; başarı oranı göstermez.
