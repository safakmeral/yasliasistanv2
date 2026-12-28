import asyncio, edge_tts, miniaudio, os, json
S={
"kisi1":"Nurcan'ı arar mısın?",
"kisi2":"Murat'ı ara.",
"kisi2b":"Murat.",
"sarki":"Bana bir Müslüm Gürses aç.",
"popup":"Şu çıkan pencerede evete bas, bildirimlere izin ver.",
"form":"Numaramı kutucuğa yaz ve devam ete tıkla. Beş yüz elli beş, yüz on bir, yirmi iki, otuz üç.",
"insta":"Bana bir Instagram hesabı açar mısın?",
"konum":"Ayşe'ye WhatsApp'tan konumumu gönder.",
"sohbet":"Ya bugün canım çok sıkılıyor, ne yapsam acaba?",
"bilgi":"İstanbul'u kim, ne zaman fethetti?",
"fener":"Feneri aç.",
"alarm":"Yarın sabah yediyi çeyrek geçeye alarm kursana.",
"belirsiz":"Şu yazılar çok ufak ya, okuyamıyorum.",
"kapan":"Tamam, kapan.",
"dur":"Dur dur, onu değil, spordaki Murat'ı ara.",
"hikaye":"Bana uzun bir masal anlat."}
V=["tr-TR-AhmetNeural","tr-TR-EmelNeural"]
async def one(i,k,t):
    await edge_tts.Communicate(t,V[i%2],rate="+10%").save(k+".mp3")
    d=miniaudio.decode_file(k+".mp3",output_format=miniaudio.SampleFormat.SIGNED16,nchannels=1,sample_rate=16000)
    a=d.samples
    # sondaki sessizligi at: gecikme konusmanin bittigi andan olculsun
    n=len(a)
    while n>0 and abs(a[n-1])<300: n-=1
    open(k+".pcm","wb").write(a[:n].tobytes()); print(k,round(n/16000,2))
async def m(): await asyncio.gather(*[one(i,k,t) for i,(k,t) in enumerate(S.items())])
asyncio.run(m())
