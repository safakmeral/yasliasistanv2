import asyncio,edge_tts,os,random
random.seed(1); out="tts2"
LAT="af,az,bs,ca,cs,cy,da,de,en,es,et,eu,fi,fil,fr,gl,hr,hu,id,is,it,lt,lv,ms,mt,nb,nl,pl,pt,ro,sk,sl,sq,sv,sw,tr,uz,so,zu,jv,su,ga".split(",")
NEAR="Leyla|Ali|Elif|lira|hava|diva|Silva|liman|evliya|helva|ilave|leva|lava|liya|lila|Lisa|elveda|tavla|selvi|kahve|ne var|iyi var|deli var|yeni var|ileri|hali vakti|Livan|olive|sıva|yuva|tava|dava|ova|bi ver|geliver|alıver|oluver|sivil|civa|Niva|Viva|Liya|Riva|Siva|Livo|Live|Levi|silah|bıla bıla|lütfen|ilaç|filika|elma|iliva mı|liste|linda|lider|Lidya|likya|libya|limon|valide|vali|velev".split("|")
CTX=["Liva","Liva!","Liva?","Liva.","Hey Liva","Liva, feneri aç","Liva, saat kaç","Liva bak","Livaa","Liva Liva","Tamam Liva"]
async def main():
    vs=[v['ShortName'] for v in await edge_tts.list_voices()]
    vs=[v for v in vs if v.split('-')[0] in LAT]
    main_=[v for v in vs if v.startswith('tr-') or 'Multilingual' in v or v.startswith('az-')]
    jobs=[]
    def add(kind,v,t,r,p): jobs.append((f"{kind}_{v}_{len(jobs):05d}.mp3",t,v,f"{r:+d}%",f"{p:+d}Hz"))
    for v in vs:
        if v in main_: continue
        for t in ["Liva","Liva!","Hey Liva","Liva?"]: add("pos",v,t,random.choice([-25,-10,0,10,25]),random.choice([-15,0,0,15]))
        for t in random.sample(NEAR,3): add("neg",v,t,random.choice([-10,0,15]),0)
    for v in main_:
        for t in CTX:
            for r in (-30,-10,10,30): add("pos",v,t,r,random.choice([-25,-10,0,10,30]))
        for t in NEAR: add("neg",v,t,random.choice([-20,0,20]),random.choice([-15,0,15]))
    sem=asyncio.Semaphore(24); bad=[0]
    async def one(j):
        f=os.path.join(out,j[0])
        if os.path.exists(f) and os.path.getsize(f)>0: return
        async with sem:
            for a in range(4):
                try: await edge_tts.Communicate(j[1],j[2],rate=j[3],pitch=j[4]).save(f); return
                except Exception: await asyncio.sleep(1+2*a)
            bad[0]+=1
    print(len(vs),len(main_),len(jobs),flush=True)
    await asyncio.gather(*map(one,jobs)); print("bitti, eksik",bad[0])
asyncio.run(main())
