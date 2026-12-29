# Rapor: Xiaomi'ye ilk kurulum (29.12.2026, 19. sürüm)

Telefon: Redmi Note 12 Pro 5G, Android 13, MIUI 14. Levi bu telefona ilk kez kuruldu.

## Sonuç
Tarama önce **0** uygulama buluyordu. Şimdi 6 sayfayı ve 5 klasörü 21 saniyede geziyor: **82 kayıt, 25'i klasörlerde**. Kayıtların birkaçı araç ya da kısayol. Açılabilen 80 uygulamadan yalnız `com.xiaomi.glgm` listede görünmüyor; ayrıca adaş olduğu anlaşılan iki çift uygulama birer kayda düşüyor.

## Ne bozuktu, neden, ne yapıldı

| # | Belirti | Neden | Çözüm |
|---|---|---|---|
| 1 | 0 uygulama | Sayfa noktası "1. ekran" yazıyor, Levi "Sayfa 1 / 3" bekliyordu | Xiaomi biçimi tanıtıldı |
| 2 | 1. sayfa atlandı | Açık klasör tanınmayıp "1. sayfa" sanıldı | Açık klasör tanıtıldı; noktasız ekran sayfa sayılmıyor |
| 3 | Klasörlere girmedi | Klasör yalnız adıyla görünüyor; işareti sade görünümde gizli | Yalnız Xiaomi ana ekranında ayrıntılı görünüm |
| 4 | Her klasörden bir uygulama eksik | İlk uygulama "dokunulamaz" bildiriliyor | Yalnız Xiaomi'de yine de sayılıyor |
| 5 | "Pinterest kaynağından 1 okunmamış" diye ad | Bildirim yazısı ada karışıyordu | Bildirim kısmı atılıyor |
| 6 | Tarama bitince Levi geri gelmedi | Xiaomi arka plandan pencere açmayı engelliyor | Kurulumun pil adımına, yalnız Xiaomi'de görünen açıklama ve düğme eklendi |

Klasörü daha uzun bekleyerek okumak da denendi; sonucu değiştirmediği için geri alındı.

## Değişen yerler
- `core/.../guide/AppIconSearch.kt`: Xiaomi sayfa noktası, klasör, bildirimli ad; Xiaomi'de yukarı kaydırma yok
- `core/.../guide/LauncherTour.kt`: noktasız ekran sayfa sayılmaz
- `core/.../screen/XiaomiHome.kt` (yeni), `ScreenCompressor.kt`, `ScreenModel.kt`: Xiaomi'ye özel okuma kuralları
- `app/.../accessibility/ScreenReader.kt`: ayrıntılı görünümü açıp kapatma
- `app/.../device/HomeScan.kt`: adım günlüğü (yalnız sayılar)
- `app/.../setup/BatteryGuide.kt`, `ui/WizardScreen.kt`, `strings_ui.xml`: Xiaomi izin hatırlatması
- `app/src/debug/.../ScreenProbeReceiver.kt`: taramayı bilgisayardan başlatma (yalnız debug)
- `core/src/test/.../LauncherXiaomiTest.kt` (yeni)

## Denendi / denenmedi
- **Denendi:** birim testleri (core 901, speech 163, app 220, hepsi geçti); tarama Xiaomi'de baştan sona.
- **Denenmedi:** bu sürüm **Samsung telefonda yeniden denenmedi**; Samsung kurallarının değişmediğini yalnız birim testleri gösteriyor. Xiaomi'de "Liva", sesli komutlar, "öğret" ve yeni izin düğmesinin görünümü de denenmedi.

## Geri dönmek gerekirse
Önceki sürümün son commit'i `5b0c9ff`. Kullanıcının en sevdiği sürüm `kontrol-noktasi-1` etiketi, ona dokunulmadı.

Tarama kurallarının tamamı: [ANA-EKRAN-TARAMASI.md](ANA-EKRAN-TARAMASI.md). Kurulum rehberi: [ILK-KURULUM-XIAOMI.md](ILK-KURULUM-XIAOMI.md).
