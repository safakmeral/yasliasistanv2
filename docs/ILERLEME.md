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

## Biten
- B1 klon, dal, `:core:test` geçti.

## Süren
- B1 tam test + assembleDebug

## Sıradaki
- B2 ... B9, Doğrulama

## Bilinen hata
- (yok)
