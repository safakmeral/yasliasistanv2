# Uydurma cumlelerle deneme sesi uretir (yalniz sentetik metin).
import asyncio, edge_tts, os, sys
out=sys.argv[1]
V=["tr-TR-AhmetNeural","tr-TR-EmelNeural"]
OTHERV=["az-AZ-BabekNeural","az-AZ-BanuNeural","it-IT-DiegoNeural","it-IT-ElsaNeural","es-ES-AlvaroNeural","es-ES-ElviraNeural","ro-RO-EmilNeural","ro-RO-AlinaNeural","de-DE-ConradNeural","de-DE-KatjaNeural","en-US-GuyNeural","en-US-JennyNeural","pt-BR-AntonioNeural","pt-BR-FranciscaNeural","hr-HR-SreckoNeural","hr-HR-GabrijelaNeural","tr-TR-AhmetNeural","tr-TR-EmelNeural"]
POS=["Liva","Liva!","Liva?","Hey Liva","Liva, feneri aç"]
NEG=open(sys.argv[2],encoding="utf8").read().split("\n")
jobs=[]
for v in V:
  for r in ["-30%","-10%","+0%","+20%","+40%"]:
    for p in ["-20Hz","+0Hz","+25Hz"]:
      for i,t in enumerate(POS): jobs.append((f"pos_{v[6:9]}_{r}_{p}_{i}.mp3",t,v,r,p))
for v in OTHERV:
  for r in ["-15%","+15%"]: jobs.append((f"pos_{v[:5]}{v[6:9]}_{r}_x_1.mp3","Liva!",v,r,"+0Hz"))
for k,t in enumerate(NEG):
  if t.strip():
    v=V[k%2]; jobs.append((f"neg_{k:03d}.mp3",t,v,["-10%","+0%","+20%"][k%3],["-10Hz","+0Hz","+15Hz"][(k//3)%3]))
sem=asyncio.Semaphore(16)
async def one(j):
  f=os.path.join(out,j[0].replace("%","").replace("+","p"))
  if os.path.exists(f) and os.path.getsize(f)>0: return
  async with sem:
    for a in range(4):
      try:
        await edge_tts.Communicate(j[1],j[2],rate=j[3],pitch=j[4]).save(f); return
      except Exception as e: err=e; await asyncio.sleep(1+a)
    print("HATA",j[0],type(err).__name__)
async def main(): await asyncio.gather(*map(one,jobs)); print(len(jobs),"is")
asyncio.run(main())
