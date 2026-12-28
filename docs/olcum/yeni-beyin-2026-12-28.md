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
