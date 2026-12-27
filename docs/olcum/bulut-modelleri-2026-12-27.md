# Bulut modelleri ve kulak ölçümü (27.12.2026)

Komutlar ve ses örnekleri uydurma ya da herkese açık veridir; geliştiricinin kendi kayıtları yalnız telefonda ve bilgisayarda denendi, buluta gönderilmedi.

## 1. Dil modelleri (ücretsiz katman, uygulamanın kendi istemi, 10 komut)
| Model | Doğru | Ortanca süre | Not |
|---|---|---|---|
| gemini-3.5-flash-lite | 8/10 | 1,47 sn | zincirde 1. |
| gemini-3.1-flash-lite | 8/10 | 1,21 sn | zincirde 2.; kotası ayrı |
| gemini-3.7-flash, gemini-3.8-flash | kullanılamadı | | "minimal" düşünmeyi reddetti; "low" ile 12 sn'de cevap yok ya da kota dolu |
| gemini-3.6-flash | ölçülemedi | | günlük kota bitmişti; zincirin sonunda |
| openai/gpt-oss-120b (Groq) | ölçülemedi | | isteklerin çoğu kota ya da ret |

## 2. Yayındaki vekil (yeni zincirle, 18 komut)
16/18 doğru. Kaçanlar: şarkı sözü "ağlama değmez hayat" ve "Türkiye'nin başkenti" (doğrudan cevap yerine internet araması). Süre 1,0-3,4 sn.

## 3. Kulaklar
| Ölçüt | Telefondaki küçük model (ufakzeka-kulak, 43 MB) | Bulut (gemini-transcribe-live-1) | Whisper small |
|---|---|---|---|
| 20 insan kaydı, sözcük hatası | %9,7 | %4,0 | |
| Geliştiricinin 40 kaydı, tam doğru | 35/40 | gönderilmedi | 23/40 |
| Süre (Galaxy A15) | 1-3 sn'lik cümlede 34-174 ms | bağlantı 0,6-0,9 sn; cevap, telefonun tanıyıcısı bitince 3-10 ms içinde | |

"Liva" küçük modelle: 19/20 algılama, 30 başka cümlede 0 yanlış açılma (bilgisayar sesi).

## Sınırlar
- Örnek sayısı küçük; modelleri kesin sıralamaya yetmez.
- Uygulama içindeki bulut kulağı yalnız bilgisayar sesiyle ve birkaç cümleyle denendi. Bir cümlede ("rahmetli eniştemin") telefonun tanıyıcısı doğru, bulut yanlış duydu: bulut her zaman daha iyi değildir.
