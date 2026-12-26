# Senin testlerin (Şafak)

Bunlar otomatik denenmedi: ya gerçek bir kişiye ulaşıyor, ya ses çıkarıyor, ya da telefonun internetini kesiyor.
Başlamadan: uygulama kurulu ve ayarlı. Medya sesi **0'da bırakıldı**; ses tuşuyla aç. Test için bir yakınının haberi olsun.
Her madde için sonucu yanına yaz: oldu / olmadı / ne dedi.

Önce kurulum sayfalarını bitir (26.12 sürümünde yeni sayfalar var, bir kez yeniden çıkar). "Hey yardımcı" açıksa ona seslen,
değilse "Konuş" düğmesine dokun; üstte "Dinliyorum" yazınca konuş.

## 1. Sesle konuşma
| No | Yap | Beklenen |
|---|---|---|
| 1.1 | "Saat kaç?" | Üstte küçük bir etiket çıkar (kutu yok), saati sesli söyler, etiket kaybolur |
| 1.2 | "Feneri aç", bitince hemen "Feneri kapat" (yeniden seslenmeden) | İkisini de yapar; "Dinliyorum"da kalır, 8 sn sessizlikte kendiliğinden kapanır |
| 1.3 | Olmayan bir iş iste, "yapamadım" dedikten sonra 8 sn içinde yeni bir şey söyle | Yeniden seslenmeden dinler |
| 1.4 | Cevaptan sonra "Teşekkürler" | Kapanır |
| 1.5 | "Yazıları büyüt", iş sürerken "Dur" | Hemen durur (yazı büyüdüyse "yazıları küçült" de) |
| 1.7 | "Neler yapabilirsin?", cevap sürerken "Dur" (kulaklıkla ve kulaklıksız) | Anında susar |
| 1.8 | Kulaklıkla cevapların ilk hecesini dinle | Baştan eksiksiz duyulur |
| 1.9 | "Akşam beşe alarm kurmayı öğret", ders sürerken "Dur" | Ders biter ("Hey yardımcı" açık olmalı) |
| 1.6 | Gürültülü bir yerde "Feneri aç", sonra "Feneri kapat" | Fener açılır, kapanır |

## 2. Arama
| No | Yap | Beklenen |
|---|---|---|
| 2.1 | "(rehberdeki ad)'ı ara", sorunca **"Hayır"** | Arama yapılmaz |
| 2.2 | Aynısı, bu kez **"Evet"** | Kişinin adını okur, onaydan sonra arama başlar |
| 2.3 | "Ozan'ı ara" (Ozan ve Ozan Site kayıtlı) | Hangisi diye sormaz, "Ozan"ı sorar |
| 2.7 | İlk aramada çıkan telefon izni | İzin ver; bundan sonra "evet" deyince doğrudan arar |
| 2.4 | "0 5.. ... .. .. numarasını ara" (yakınının numarası) | Numarayı okur, "evet" sonrası arar |
| 2.5 | "Cevapsız aramalarımı göster" | Telefon uygulamasında aramalar açılır |
| 2.6 | "İmdat" | 112 **aranmaz**; 112 hazır ekran açılır. **Arama düğmesine basma**, geri çık |

## 3. SMS
| No | Yap | Beklenen |
|---|---|---|
| 3.1 | "(ad)'a mesaj yaz, deneme", **"Hayır"** | Gönderilmez |
| 3.2 | Aynısı, **"Evet"** | Kişiyi ve metni okur, onaydan sonra gönderir |

## 4. WhatsApp
| No | Yap | Beklenen |
|---|---|---|
| 4.1 | "(ad)'a WhatsApp'tan mesaj yaz, deneme", **"Hayır"** | Gönderilmez |
| 4.2 | Aynısı, **"Evet"** | Doğru kişide, doğru metinle gönderir |
| 4.8 | "WhatsApp'tan Helenim'e merhaba yaz", **"Evet"** | Metni okur, onaydan sonra **kendisi** gönderir |
| 4.3 | "(ad)'a WhatsApp'tan fotoğraf gönder" | Fotoğrafı sen seçersin; göndermeden önce **iki kez** onay ister |
| 4.4 | 4.3'te ikinci soruda **"Hayır"** | Gönderilmez |
| 4.5 | "(ad)'ı görüntülü ara", **"Hayır"** | "WhatsApp üzerinden görüntülü arayayım mı?" diye sorar, aramaz |
| 4.6 | Aynısı, **"Evet"** (haberi olan bir yakınla) | Kişinin sohbetini açar ve kamera düğmesine basar. **Bu düğme gerçek WhatsApp'ta hiç denenmedi** |
| 4.7 | "(ad)'ı WhatsApp'tan ara", **"Evet"** | Aynısı, sesli arama |

## 5. İnternet anahtarları (bilgisayar telefonun internetini kullanmıyorken)
| No | Yap | Beklenen |
|---|---|---|
| 5.1 | "Wi-Fi'yi aç", sonra "Wi-Fi'yi kapat" | Ayar sayfasında anahtarı değiştirir ve sonucu söyler |
| 5.2 | Wi-Fi açıkken yeniden "Wi-Fi'yi aç" | Dokunmaz, "zaten açık" der |
| 5.3 | "Mobil veriyi kapat", sonra "aç" | Aynı |
| 5.4 | "Uçak modunu aç", sonra "kapat" | Aynı |
| 5.5 | Uçak modundayken "Saat kaç", "Feneri aç", "Yarın sabah yediye alarm kur" | Üçü de internetsiz çalışır |
| 5.6 | Uçak modundayken "Klavye ayarlarının olduğu sayfayı aç" | İnternet olmadığını sade bir cümleyle söyler, çökmez |

## 6. Ses çıkaran işler
| No | Yap | Beklenen |
|---|---|---|
| 6.1 | "Sesi aç", "Sesi kıs" | Ses değişir |
| 6.2 | "Telefonu sessize al", "Sessizden çıkar" | Zil kipi değişir |
| 6.3 | "1 dakikalık zamanlayıcı kur" | Süre bitince çalar |
| 6.4 | "2 dakika sonra ilacımı hatırlat" | O saatte alarm çalar |
| 6.0 | Ayarlar → Konuşma: "1. ses" … "6. ses" arasından seç, "Sesi dene" | Ses değişir; en güzel geleni bırak |
| 6.5 | "Müslüm Gürses dinlemek istiyorum" | YouTube açılır, uygun ilk video çalar (reklam, kanal, karışık liste değil) |

## 7. "Hey yardımcı"
Kurulumdaki "Bana seslenin" sayfasından ya da Ayarlar → "Hey yardımcı" sayfasından aç. Açıkken yüzen düğme görünmez.
1. Ekran açıkken normal sesle 20 kez "Hey yardımcı" de. En az 16'sında dinlemeye başlamalı.
2. 10 dakika başka şeyler konuş ya da televizyon açık kalsın. En çok 1 kez yanlış açılmalı.
3. Telefon belirgin ısınırsa ya da takılırsa yaz. Bu sayılar tutmazsa kapalı bırak.

## 8. Başka telefon
Elinde Xiaomi, Oppo, Google ya da eski bir Samsung varsa: kur, sihirbazı bitir, "Bluetooth'u aç", "Karanlık modu aç" ve "Bluetooth açmayı öğret" dene. Bu markalar yalnız sahte ekranlarla sınandı, gerçeğinde denenmedi.
