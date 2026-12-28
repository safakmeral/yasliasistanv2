# Üçüncü taraf lisans notları

Uygulamada kullanılan ya da uygulamayla birlikte dağıtılan dış kod ve modeller. Hepsi ücretsiz ve açık lisanslıdır.

| Bileşen | Sürüm | Nerede | Lisans | Kaynak |
|---|---|---|---|---|
| whisper.cpp (ggml dahil) | v1.9.5 (`d1be6fd`) | `speech/third_party/whisper.cpp/` (kaynak, uygulamaya derlenir) | MIT, Copyright (c) 2023-2026 The ggml authors | https://github.com/ggml-org/whisper.cpp |
| Whisper model ağırlıkları (ggml biçimi: tiny/base/small) | - | Kaynak ağacında yok; ölçüm için `adb` ile, sonra G-15'e göre APK içinde ya da ilk kurulumda indirilerek | MIT, Copyright (c) 2022 OpenAI | https://huggingface.co/ggerganov/whisper.cpp (dönüştürülmüş), https://github.com/openai/whisper (asıl) |
| ONNX Runtime Android (`com.microsoft.onnxruntime:onnxruntime-android`) | 1.31.1 | Maven Central'dan, uygulamaya bağlanır (G-43, görev belleği gömme modeli) | MIT, Copyright (c) Microsoft Corporation | https://github.com/microsoft/onnxruntime (içindeki üçüncü taraf notları: `ThirdPartyNotices.txt`) |
| multilingual-e5-small gömme modeli (int8 ONNX `model_qint8_avx512_vnni.onnx` + `sentencepiece.bpe.model`) | commit `614241f6` | Kaynak ağacında ve APK'da yok; ilk gerektiğinde huggingface.co'dan indirilir (G-43), geliştirmede `tools/gomme-model-indir.ps1` ile `models/gomme/` (git dışı) | MIT (model kartı), Liang Wang ve ark. (intfloat), Microsoft; belirteçleyici sözlüğü XLM-RoBERTa'dan (MIT) | https://huggingface.co/intfloat/multilingual-e5-small |
| Melspektrogram modeli (`app/src/main/assets/liva/ton.onnx`) ve konuşma gömmesi (`tanim.onnx`) | openWakeWord v0.5.1 sürüm dosyaları | APK içinde ("Liva" uyandırma) | Apache-2.0; gömme modeli Google'ın `speech_embedding` modelinin ONNX hâlidir (Apache-2.0) | https://github.com/dscripka/openWakeWord , https://www.kaggle.com/models/google/speech-embedding |
| "Liva" başlıkları (`bas*.onnx`) | bu depo | APK içinde | Bu projede eğitildi (`tools/liva/`) | - |

MIT lisansı, kodun ve modelin ücretsiz kullanımına, değiştirilmesine ve dağıtılmasına izin verir; tek koşul telif ve lisans metninin dağıtımda korunmasıdır. Lisans metni: `speech/third_party/whisper.cpp/LICENSE` (ggml de aynı lisansla bu depodadır). Model dağıtıldığında (G-15) OpenAI Whisper MIT metni de uygulamanın "Lisanslar" bölümüne eklenmelidir. Aynı biçimde ONNX Runtime ve multilingual-e5-small MIT metinleri de (G-43) "Lisanslar" bölümüne eklenmelidir.

## "Liva" modelinin eğitiminde kullanılan sesler

Bu sesler uygulamada ve depoda yoktur; yalnız eğitimde ve ölçümde kullanıldı.

| Veri | Ne için | Lisans | Kaynak |
|---|---|---|---|
| FLEURS, Türkçe bölümü | Olumsuz örnek (gerçek konuşma) | CC BY 4.0, Google | https://huggingface.co/datasets/google/fleurs |
| MediaSpeech, Türkçe bölümü (OpenSLR 108) | Arka plan ve olumsuz örnek | CC BY 4.0 | https://www.openslr.org/108/ |
| RIRS_NOISES (OpenSLR 28) | Oda yankısı ve gürültü | Apache-2.0 | https://www.openslr.org/28/ |
| Microsoft Edge okuma sesleri (`edge-tts`) | Sentetik "Liva" ve benzer sözler | Hizmetin kendi koşulları; açık bir model eğitimi izni **yoktur**. Uygulama satılacak ya da mağazaya konacaksa bu örnekler açık lisanslı seslerle değiştirilip model yeniden eğitilmelidir | https://github.com/rany2/edge-tts |
