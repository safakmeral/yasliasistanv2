# bul.py : birkac saniyelik kayitta "Liva"nin yeri. Sayfa sesi kesmeden kaydeder (WordWindow.kt), sozcuk burada bulunur.
# Uygulamadaki modelin puani ile sesin cevresinden ne kadar yuksek oldugu birlikte bakilir: televizyonda yalniz yukseklik,
# uzakta yalniz puan yetmiyor. Donen: (basi, sonu, puan) ornek olarak; bulunamazsa None.
import glob,os
import numpy as np,onnxruntime as ort; import veri as V
SR=V.SR; GEC=int(.27*SR); BOY=int(.55*SR); EN_AZ=2.3 # puan sozcukten bu kadar sonra tepe yapar; sozcugun boyu; deger bos odada en cok 1,3, sozcukte 3,3 ve ustu
class Bul:
    def __init__(s,klasor,F=None):
        s.F=F or V.Feat(2); s.H=[ort.InferenceSession(f) for f in sorted(glob.glob(os.path.join(klasor,"bas*.onnx")))]; s.W=[h.get_inputs()[0].shape[1] for h in s.H]
        s.on=(np.random.default_rng(7).standard_normal(38400)*20/32768).astype(np.float32) # LivaSpotter.kt: sessiz oda
    def puan(s,x):
        """Her 80 ms'de ortak puan (logit, iki karenin ortalamasi) ve o adimin x icindeki sonu."""
        E=s.F(V.agc(np.concatenate([s.on,x]))).astype(np.float32); W=max(s.W); l=np.zeros(len(E)-W+1)
        for h,w in zip(s.H,s.W):
            p=np.array([h.run(None,{h.get_inputs()[0].name:E[None,i-w+1:i+1]})[0].ravel()[0] for i in range(W-1,len(E))]).clip(1e-6,1-1e-6); l+=np.log(p/(1-p))/len(s.H)
        t=np.array([V.end_sample(i) for i in range(W-1,len(E))])-len(s.on); m=np.r_[l[0],(l[1:]+l[:-1])/2]; k=t>0; return m[k],t[k]
    def __call__(s,x):
        m,t=s.puan(x); e=20*np.log10(V.env(x,480)+1e-7); taban=np.percentile(e,30); en=None
        for a,b in zip(m,t):
            son=min(b-GEC,len(x))
            if son<BOY*.6: continue
            d=e[max(0,son-BOY)//480:son//480]; yuk=float(np.mean(np.sort(d)[len(d)//2:])-taban) # sozcugun yuksek yarisi
            deger=max(a,-5)+.35*min(yuk,20)
            if en is None or deger>en[0]: en=(deger,son,a,yuk)
        if en is None or en[0]<EN_AZ: return None
        _,son,a,_=en; i0=max(0,son-int(.25*SR))//480; i1=min(len(e),(son+int(.25*SR))//480) # yakinda ses dususu varsa son orasidir
        ust=e[max(0,i0-10):i1].max(); alt=max(taban+4,ust-22); k=[i for i in range(i0,i1) if e[i]>=alt]
        son=min(len(x),(k[-1]+1)*480) if k else son
        return max(0,son-BOY),son,float(1/(1+np.exp(-a)))
