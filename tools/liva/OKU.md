# "Liva" uyandırma modeli

Uygulamadaki dosyalar: `app/src/main/assets/liva/` (`ton.onnx`: melspektrogram, `tanim.onnx`: Google konuşma gömmesi, `bas*.onnx`: burada eğitilen küçük başlıklar). İlk ikisi openWakeWord projesinden olduğu gibi alınır, yalnız başlıklar eğitilir.

1. `edge.py`, `edge2.py`: sentetik "Liva" ve benzer söz örnekleri (Microsoft Edge sesleri; piper sesleri de aynı klasöre konur).
2. `veri.py <parça> <parçalar> egit|test`: oda yankısı, gürültü, uzaklık ve müzik ekler, ses düzeyini `LevelKeeper.kt` ile **aynı sayılarla** eşitler, gömmeleri yazar.
3. `ek_veri.py`: gerçek Türkçe konuşma (FLEURS) olumsuz örnek olarak eklenir.
4. `train.py <pencere> <gizli> <ad> [hepsi]` (SEED, STEPS ortam değişkenleri): bir başlık eğitir ve ayrı tutulan sesler, odalar ve konuşmalarla sınar.
5. `toplu.py ad1 ad2 …`: birkaç başlığın ortalamasını iki kareyle birlikte sınar (uygulamadaki `CallGate` ile aynı).
6. `kiyas.py`, `kiyas_oku.py`: uygulamadaki eski kulakla karşılaştırır. `akis2.py`: akarken çıkan puanlar toptan çıkanlarla aynı mı. `ornek.py`: telefonda denenecek ses dosyaları (`FileProbeActivity --ez spot true`).

## Kendi kendine açılmanın nedeni

Uygulamada "Liva" ayarı → "Beni açan sesleri sakla" açıkken biriken sesleri `acilis.py` alır ve her birinin düzeyini, puanını, ikinci kulağın yazdığını gösterir. İş bitince `acilis.py --sil`.

## Kullanıcının kendi sesiyle

Uygulamada "Liva" ayarı → "Sesimi tanıt" sayfasında kayıtlar alındıktan sonra, telefon bağlıyken depo klasöründe tek komut (yaklaşık 10 dk):

`..\liva-egitim\venv\Scripts\python tools\liva\sesim.py`

Kayıtları telefondan alır, "Liva"nın yerini bulur (`bul.py`; bulamadığını söyler ve kullanmaz), her üçüncüsünü yalnız sınamaya ayırır, kalanını çoğaltıp var olan başlıkları biraz daha eğitir ve eskisiyle yenisini aynı ayrılmış kayıtlarda karşılaştırır. `--koy` eklenirse yeni başlıklar yalnız daha iyi çıktıysa uygulamaya konur. Eğitim verisi `..\liva-egitim` klasöründedir (başka yer: `LIVA_VERI`); kayıtlar da orada kalır, depoya girmez.

Ses dosyaları ve gömmeler depoya konmaz (büyük, lisansları ayrı); kaynakları `THIRD_PARTY_NOTICES.md` içindedir. Ölçüm sonuçları: `docs/olcum/liva-2026-12-28.md`.
