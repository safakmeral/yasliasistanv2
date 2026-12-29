# Ana ekran taraması: Samsung ve Xiaomi

Levi kurulumun 7. adımında ("Şimdi bak") uygulamaların yerini öğrenir. Bu bilgi yalnız **"öğret"** denince uygulamanın yerini göstermek için kullanılır. "WhatsApp'ı aç" gibi komutlar buna bakmaz.

**Ortak kurallar**
- Yalnız ana ekran sayfaları, klasörlerin içi ve varsa uygulama listesi gezilir. **Ayarlar gezilmez**; ayar sayfaları telefonun kendi listesindeki adlarla bulunur.
- Hiçbir simge taşınmaz, silinmez, uzun basılmaz.
- Uygulama, telefonda görünen adıyla kaydedilir (bir telefonda "Hesap Makinesi", ötekinde "Hesaplayıcı").
- Liste telefonda kalır; "Yaptığım işleri hatırlayayım" izni yoksa saklanmaz.

## İki telefonun farkı

| | Samsung (Galaxy A15, One UI) | Xiaomi (Redmi Note 12 Pro 5G, MIUI 14) |
|---|---|---|
| Sayfa noktası | "Sayfa 1 / 3" | "1. ekran", "2. ekran"; bulunulan sayfa "seçili" |
| Kapalı klasör | `folder_icon_container`, "Oyunlar, Klasör" | Yalnız klasörün adı. İçindeki `preview_icons_container` ile tanınır |
| Açık klasör | `folder_title`, `add_apps` | `folder_cling`, adı `title` içinde |
| Klasördeki ilk uygulama | Öbürleri gibi | "Dokunulamaz" diye bildirilir, yine de sayılır |
| Bildirimli simge | "WhatsApp, 3 bildirim" | "WhatsApp kaynağından 3 okunmamış" |
| Yukarı kaydırınca | Bütün uygulamalar açılır, orası da taranır | Google açılır; tarama yukarı kaydırmaz |
| 1. sayfanın solu | - | Haber sayfası; Levi oraya düşerse ana ekrana döner |

## Xiaomi'de tarama sırası
1. Ana ekrana dön, seçili noktadan sayfayı oku.
2. Sayfadaki simgeleri kaydet, klasörleri tek tek aç, içini kaydet, kapat.
3. Görülmemiş en yakın sayfaya geç, 2'yi yinele.
4. Bütün sayfalar bitince başlanan sayfaya, sonra Levi'ye dön.

Klasör işareti Android'in sade görünümünde yoktur. Bu yüzden ayrıntılı görünüm **yalnız Xiaomi ana ekranı öndeyken** açılır, başka ekran okununca kapanır (`ScreenReader.setDetail`).

## Kuralların birbirini bozmaması
- Xiaomi sayfa kuralı, ekranda "Sayfa i / n" yazısı varsa hiç çalışmaz.
- Klasör önizlemesi, ilk uygulama ve ayrıntılı görünüm yalnız `XiaomiHome.PACKAGES` içindeki ana ekranlarda çalışır.
- `LauncherXiaomiTest` Samsung biçimli ekranda sonucun değişmediğini denetler; eski Samsung testleri de duruyor.

## Xiaomi'de gereken izinler
- **Arka planda çalışırken yeni pencereler açın**: yoksa Xiaomi, arka plandaki Levi'nin sayfa açmasını engeller.
- **Arka planda otomatik başlatma** ve pil için **Kısıtlama yok**.

## Bilinen sınırlar
- Aynı adlı iki uygulamadan yalnız biri kaydedilir (iki "Mesajlar", iki "Güvenlik").
- Saat, arama kutusu gibi bazı araçlar da uygulama gibi kaydedilir; zararı yok.
- Çok sayfalı ya da kaydırılan büyük klasörlerin devamı gezilmez.
- Xiaomi'de "uygulama çekmecesi" açık kullanılıyorsa çekmece taranmaz; bu ayar denenmedi. POCO da denenmedi.

## Başka bir marka tanınmazsa
Debug sürümde taramayı başlat: `adb shell am broadcast -n tr.yasliasistan.app/.device.ScreenProbeReceiver --ez scan true`, sonra `adb logcat -s HomeScan`. Her adımda sayfa, simge ve klasör **sayısı** yazar, ad yazmaz. `page=0/0` ise sayfa noktası, `folders=0` ise klasör tanınmıyordur. Yapıyı `uiautomator dump` ile, Levi'nin gördüğü hâlini `--compressed` ile karşılaştır.
