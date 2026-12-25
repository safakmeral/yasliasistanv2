# "Hey yardımcı" ölçümü

Durum: isteğe bağlı, varsayılan **kapalı**, "deneysel". Plandaki ölçüt gerçek sesle henüz sınanmadı.

| Ölçüt (plan) | Sonuç | Nasıl |
|---|---|---|
| Arka planda mikrofon | Çalışıyor, ses kesilmiyor | Galaxy A15, erişilebilirlik servisi; ayrı ön plan servisi gerekmedi |
| 20 söyleyişte en az 16 algılama | 19/20 ve 19/20 | Bilgisayarda üretilmiş Türkçe ses, dosyadan verildi |
| Yanlış açılma | 48 başka cümlede 0 (2 x 51 sn) | Aynı yöntem. Plandaki 10 dakikalık konuşma denenmedi |
| Çözme süresi | yaklaşık 0,45 sn | Whisper tiny, 2 iş parçacığı |
| Bellek | uygulama RSS 290 MB (model yüklü) | `dumpsys meminfo` |

## Sınırlar
- İlk denemeler 3/20 ve 15/20 idi. Eşleştirme ve pencere ayarı kısmen **aynı örneklere bakılarak** düzeltildi; 19/20 iyimserdir.
- Gerçek insan sesi, oda gürültüsü, televizyon ve uzaklık denenmedi (test sırasında ses çıkarılamıyordu).
- Pil ve ısınma ölçülmedi.
- Gerçek sınama adımları: `docs/SENIN-TESTLERIN.md`, bölüm 7. Ölçüt tutmazsa kapalı kalmalıdır.
