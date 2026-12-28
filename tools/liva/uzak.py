# uzak.py : uydurma komutlari uc zorlukta bozar (yakin / uzak / uzak+TV) -> uzak/*.wav
import sys,os,asyncio,numpy as np,edge_tts,soundfile as sf; sys.path.insert(0,"gen"); import veri as V
from scipy.signal import fftconvolve
C=["feneri aç","sesi yüzde elliye getir","yarın sabah yediye alarm kur","on dakikalık zamanlayıcı kur","en yakın eczane nerede","bugün günlerden ne","müslüm gürses aç","ekran parlaklığını azalt","yarın hava nasıl olacak","alışveriş listeme süt ekle"]
async def tts():
    for i,c in enumerate(C):
        f=f"uzak/_{i}.mp3"
        if not os.path.exists(f): await edge_tts.Communicate(c,["tr-TR-EmelNeural","tr-TR-AhmetNeural"][i%2]).save(f)
asyncio.run(tts()); g=np.random.default_rng(5); b=V.Bank("test",5,ntr=15,nnoise=15)
for i,c in enumerate(C):
    x=V.trim(V.load16(f"uzak/_{i}.mp3")); x/=V.rms(x)
    for k,(lvl,rir,snr) in enumerate([(-22,False,None),(-46,True,None),(-40,True,12)]):
        y=np.concatenate([np.zeros(8000,np.float32),x,np.zeros(4800,np.float32)])
        if rir: h=b.RI[g.integers(len(b.RI))]; y=fftconvolve(y,h)[:len(y)].astype(np.float32); y/=V.rms(y[8000:-4800])
        y*=10**(lvl/20)
        if snr: y+=V.fill(g,b.TR,len(y))*10**((lvl-snr)/20)
        y+=g.standard_normal(len(y)).astype(np.float32)*10**(-66/20)
        sf.write(f"uzak/{'yub'[k]}{i}.wav",y,16000,subtype="PCM_16")
print(C)
