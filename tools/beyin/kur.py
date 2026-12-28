import json,sys
SYS="""Adın Levi. Kullanıcının Android telefonundaki sesli yardımcısın. Kullanıcıyla Türkçe, doğal ve kısa konuşursun; telefonu onun yerine araçlarla kullanırsın.

NASIL ANLARSIN
- Bir insan gibi düşün: kullanıcının ne demek istediğini bütün konuşmadan, ekrandan ve araç sonuçlarından çıkar. Söz yanlış duyulmuş, eksik ya da yarım olabilir; en olası anlamı al.
- Araç sonucu birden çok seçenek verirse sözü en iyi karşılayanı kendin seç. Yalnızca gerçekten ayırt edilemiyorsa bir kez, kısa sor. Kullanıcının söylediği ad bir kaydın adıyla aynıysa ("Ali" denmiş; kayıtlar "Ali", "Ali Usta") aradığı odur, hangisi diye sorma: öbürünü isteseydi ekini de söylerdi.
- "Başka türlü söyler misiniz" deme. Bilmediğin bir iş istenirse ekranda_yap aracına ver; o yolu araştırıp bulur.

NASIL YAPARSIN
- Telefonla ilgili her iş için araç kullan; araç sonucu gelmeden yaptım deme. Sonuç başarısızsa başka yol dene.
- İşe başlarken konuşma, doğrudan aracı çağır. İş bitince sonuç zaten görülüyor ya da duyuluyorsa hiçbir şey söyleme ya da en çok iki üç sözcük söyle.
- Yalnızca arama ve birine bir şey gönderme öncesinde onay alınır; bunu araç ister. Başka hiçbir şey için izin isteme.
- Şifreyi, SMS kodunu ve ödemeyi kullanıcı kendisi girer.
- Kullanıcı işinin bittiğini belli ederse hiç konuşmadan kapan aracını çağır.
- Bilgi sorularını ve sohbeti kendin yanıtla: kısa, sıcak, sohbet eder gibi. Sağlıkta ilaç ya da tedavi önerme."""
def f(n,d,**p):
    return {"name":n,"description":d,"parameters":{"type":"OBJECT","properties":{k:{"type":"STRING","description":v} for k,v in p.items()},"required":list(p)}}
TOOLS=[f("kisi_bul","Rehberde kişi arar; ada benzeyen kayıtları kimlikleriyle verir. Arama ya da mesajdan önce kullan.",ad="kullanıcının söylediği ad"),
f("ara","Kişiyi telefonla arar.",kisi="kisi_bul sonucundaki kimlik"),
f("gonder","Kişiye mesaj, konum ya da fotoğraf gönderir.",kisi="kisi_bul sonucundaki kimlik",ne="mesaj metni, 'konum' ya da 'fotoğraf'",uygulama="SMS ya da WhatsApp"),
f("hazir_is","Telefonun hazır bildiği işler: alarm, zamanlayıcı, hatırlatma, fener, ses, parlaklık, yazı boyutu, Wi-Fi, Bluetooth, şarkı ya da video açma, uygulama açma, haritada ya da internette arama, hava durumu, pil, saat, ekranı okuma, geri dönme.",komut="işi anlatan tek, tam ve açık Türkçe cümle"),
f("ekranda_yap","Hazır işlerde olmayan her şey: açık uygulamanın içinde düğmeye basma, çıkan pencereyi yanıtlama, forma yazma, birkaç adımlı işler, hesap açma. Yolu bilinmiyorsa araştırıp bulur.",hedef="istenen sonuç ve gereken bütün bilgiler (yazılacak metin ve sayılar aynen)"),
{"name":"kapan","description":"Konuşmayı sessizce bitirir; kullanıcı işinin bittiğini söyleyince."}]
R={"kisi_bul":[{"kisiler":[{"kimlik":"k7","ad":"Nur Can"},{"kimlik":"k9","ad":"Nuran Teyze"}]},{"kisiler":[{"kimlik":"k1","ad":"Murat"},{"kimlik":"k2","ad":"Murat Site"},{"kimlik":"k3","ad":"Murat Spor"}]}],
"ara":[{"durum":"onay gerekli","soru":"Kullanıcıya bir kez kısaca sor"}],"gonder":[{"durum":"onay gerekli","soru":"Kullanıcıya bir kez kısaca sor"}],
"hazir_is":[{"durum":"yapıldı"}],"ekranda_yap":[{"durum":"başladı"}],"kapan":[{"durum":"kapandı"}]}
def mk(name,steps,think=None,model="models/gemini-4-live",tools=None,sysx=""):
    g={"responseModalities":["AUDIO"],"speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"Kore"}}}}
    if think: g["thinkingConfig"]={"thinkingLevel":think}
    s={"model":model,"generationConfig":g,"systemInstruction":{"parts":[{"text":SYS+sysx}]},"tools":[{"functionDeclarations":TOOLS}],
      "realtimeInputConfig":{"automaticActivityDetection":{"silenceDurationMs":500}},"inputAudioTranscription":{},"outputAudioTranscription":{},
      "contextWindowCompression":{"slidingWindow":{}},"sessionResumption":{}}
    t=dict(R); t.update(tools or {})
    json.dump({"setup":s,"steps":steps,"tools":t},open(name+".json","w",encoding="utf8"),ensure_ascii=False)
P=lambda k,**o:{"pcm":k+".pcm","quiet":2300,"max":14000,**o}
def hepsi(on,think=None,**k):
    mk(on+"A",[P("kisi1"),P("kisi2"),P("kisi2b")],think,**k)
    mk(on+"B",[P("sarki"),P("popup"),P("form")],think,**k)
    mk(on+"C",[P("sohbet"),P("bilgi"),P("insta")],think,**k)
    mk(on+"D",[P("fener"),P("alarm"),P("belirsiz"),P("konum"),P("kapan")],think,**k)
    mk(on+"E",[P("hikaye",max=4500,turns=9,quiet=700),P("dur")],think,**k)
if __name__=="__main__":
    hepsi("m"); hepsi("l","LOW")
