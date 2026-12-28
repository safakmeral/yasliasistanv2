# veri.py <parca> <parcalar> <bolum: egit|test> : sesleri bozar, kazanci ayarlar, gomme dizileri uretir
import numpy as np,sys,glob,os,re,hashlib,time,soundfile as sf
from scipy.signal import fftconvolve,resample_poly
import onnxruntime as ort
SR=16000
def split(name): return "test" if int(hashlib.md5(name.encode()).hexdigest(),16)%5==0 else "egit"
def voice(f): return re.sub(r"^(pos|neg)_(.*)_\d+\.mp3$",r"\2",os.path.basename(f))
def vsplit(v):
    if v=="tr-TR-EmelNeural": return "test"
    if v=="tr-TR-AhmetNeural": return "egit"
    return split(v)
def rms(x): return float(np.sqrt(np.mean(x**2)+1e-12))
def load16(f):
    x,sr=sf.read(f,dtype="float32",always_2d=True); x=x[:,0]
    if sr!=SR: g=np.gcd(sr,SR); x=resample_poly(x,SR//g,sr//g).astype(np.float32)
    return x
def env(x,F=160): n=len(x)//F; return np.sqrt((x[:n*F].reshape(n,F)**2).mean(1)+1e-12)
def trim(x):
    e=env(x); m=np.where(e>max(e.max()*0.03,1e-4))[0]
    return x[m[0]*160:(m[-1]+1)*160] if len(m) else x
def word_end(x,ctx):
    # "Liva, feneri ac": sozcukten sonraki ilk duraksama; digerlerinde ses sonu
    if ctx not in (5,6): return len(x)
    e=env(x); low=e<e.max()*0.08; run=0
    for i in range(18,len(e)):
        run=run+1 if low[i] else 0
        if run>=5: return (i-4)*160
    return None
def agc(y,target=0.1,maxg=100.):
    F=480; o=y.copy(); ev=0.003
    for i in range(0,len(y),F):
        r=rms(y[i:i+F]); ev=max(r,ev*0.985) if r<ev else ev+(r-ev)*0.6
        o[i:i+F]=y[i:i+F]*min(maxg,target/max(ev,1e-4))
    return np.clip(o,-1,1).astype(np.float32)
class Feat:
    def __init__(s,th=1):
        so=ort.SessionOptions(); so.intra_op_num_threads=th; so.inter_op_num_threads=1
        s.m=ort.InferenceSession("oww/melspectrogram.onnx",so); s.e=ort.InferenceSession("oww/embedding_model.onnx",so)
    def __call__(s,y):
        mel=s.m.run(None,{"input":(y[None]*32767).astype(np.float32)})[0].reshape(-1,32)/10+2
        n=(len(mel)-76)//8+1
        if n<=0: return np.zeros((0,96),np.float16)
        w=np.stack([mel[8*i:8*i+76] for i in range(n)])[...,None].astype(np.float32)
        return np.concatenate([s.e.run(None,{"input_1":w[i:i+64]})[0].reshape(-1,96) for i in range(0,n,64)]).astype(np.float16)
def end_sample(k): return (8*k+76)*160+240
class Bank:
    def __init__(s,part,seed,ntr=90,nnoise=90):
        g=np.random.default_rng(seed)
        P=[f for f in sorted(glob.glob("tts2/pos_*.mp3")) if vsplit(voice(f))==part and os.path.getsize(f)]
        N=[f for f in sorted(glob.glob("tts2/neg_*.mp3")) if vsplit(voice(f))==part and os.path.getsize(f)]
        s.P=P; s.N=N
        s.rir=[f for f in sorted(glob.glob("dl/rir/RIRS_NOISES/real_rirs_isotropic_noises/*.wav")) if "noise" not in os.path.basename(f).lower() and split(re.sub(r"_\d.*","",os.path.basename(f)))==part]
        s.nz=[f for f in sorted(glob.glob("dl/rir/RIRS_NOISES/pointsource_noises/*.wav")) if split(os.path.basename(f))==part]
        s.tr=[f for f in sorted(glob.glob("dl/tr/TR/*.flac")) if split(os.path.basename(f))==part]
        s.NZ=[load16(f) for f in g.choice(s.nz,min(nnoise,len(s.nz)),False)]
        s.TR=[load16(f) for f in g.choice(s.tr,min(ntr,len(s.tr)),False)]
        s.RI=[]
        for f in g.choice(s.rir,min(120,len(s.rir)),False):
            h=load16(f); i=int(np.abs(h).argmax()); h=h[max(0,i-16):i+int(0.9*SR)]; s.RI.append(h/np.sqrt((h**2).sum()))
def fill(g,src,n):
    o=np.zeros(n,np.float32); i=0
    while i<n:
        c=src[g.integers(len(src))]; c=c[g.integers(0,max(1,len(c)-n)):] if len(c)>n else c
        if rms(c)<1e-5: continue
        c=c/rms(c); m=min(len(c),n-i); o[i:i+m]=c[:m]; i+=m
    return o
def degrade(g,b,y,ref,p_rir=0.6,cond=None):
    # cond: (duzey dB, oda var mi, SNR ya da None, gurultu turu)
    if cond is None:
        lvl=g.uniform(-60,-14); rir=g.random()<p_rir; snr=g.uniform(-3,22) if g.random()<0.75 else None; kind=g.choice(["tr","nz","pembe"],p=[.45,.45,.1])
    else: lvl,rir,snr,kind=cond
    if rir and b.RI:
        h=b.RI[g.integers(len(b.RI))]; y=fftconvolve(y,h)[:len(y)].astype(np.float32)
    y=y*(10**(lvl/20)/max(rms(y[ref[0]:ref[1]]),1e-6))
    if snr is not None:
        if kind=="pembe": w=np.fft.rfft(g.standard_normal(len(y))); n=np.fft.irfft(w/np.sqrt(np.arange(len(w))+1),len(y)).astype(np.float32); n/=rms(n)
        else: n=fill(g,b.TR if kind=="tr" else b.NZ,len(y))
        y=y+n*10**((lvl-snr)/20)
    y=y+g.standard_normal(len(y)).astype(np.float32)*10**(g.uniform(-68,-56)/20)
    return agc(np.round(np.clip(y,-1,1)*32767)/32768)
def ctx_of(f,first):
    # tts2 sirasi: ana seslerde 11 baglam x 4 hiz
    v=voice(f); k=int(f[-9:-4])-first[v][0]
    return (k//4)%11 if first[v][1]>10 else -1
def compose(g,b,x,e,cond=None):
    f=float(g.uniform(0.9,1.13)) if cond is None else 1.0
    if f!=1.0:
        n=int(len(x)/f); x=np.interp(np.arange(n)*f,np.arange(len(x)),x).astype(np.float32); e=min(int(e/f),n)
    pre=int(g.uniform(1.3,2.6)*SR); post=int(g.uniform(0.6,1.2)*SR); y=np.zeros(pre+len(x)+post,np.float32); x=x/max(rms(x),1e-6)
    if cond is None and g.random()<0.3 : # az once birisi konusuyordu
        gap=int(g.uniform(0.02,0.5)*SR); y[:pre-gap]=fill(g,b.TR,pre-gap)*g.uniform(0.3,1.2)
    y[pre:pre+len(x)]=x
    return degrade(g,b,y,(pre,pre+len(x)),cond=cond),pre+e
def main():
    part,parts,bol=int(sys.argv[1]),int(sys.argv[2]),sys.argv[3]; seed=1000+part+(500 if bol=="test" else 0); g=np.random.default_rng(seed)
    b=Bank(bol,seed); F=Feat(); t0=time.time(); lim=float(sys.argv[4]) if len(sys.argv)>4 else 1e9
    allp=sorted(glob.glob("tts2/pos_*.mp3")); first={}
    for f in allp:
        v=voice(f); i=int(f[-9:-4]); a=first.get(v,(i,0)); first[v]=(min(a[0],i),a[1]+1)
    pos=[]
    for f in b.P[part::parts]:
        x=trim(load16(f)); c=ctx_of(f,first)
        if c==7: continue
        r=word_end(x,c)
        if r: pos.append((x,r,first[voice(f)][1]>10,voice(f).startswith("tr-")))
    neg=[trim(load16(f)) for f in b.N[part::parts]]
    E=[];Y=[];L=[]
    def add(y,ends,kind):
        e=F(y); lab=np.zeros(len(e),np.int8)
        if ends is not None:
            s=np.array([end_sample(k) for k in range(len(e))]); d=(s-ends)/SR
            lab[:]=np.where((d>=-0.02)&(d<=0.34),1,np.where((d>-0.35)&(d<0.9),-1,0))
        E.append(e);Y.append(lab);L.append((len(e),kind))
    for x,r,m,tr in pos:
        for _ in range(40 if tr else 14 if m else 12):
            if time.time()-t0>lim: break
            y,e=compose(g,b,x,r); add(y,e,1)
    n1=len(L)
    for x in neg:
        for _ in range(6):
            if time.time()-t0>lim*2: break
            y,_e=compose(g,b,x,len(x)); add(y,None,2)
    n2=len(L)
    for f in b.tr[part::parts]:
        x=load16(f)
        for r in range(2):
            if time.time()-t0>lim*3: break
            add(degrade(g,b,x.copy(),(0,len(x)),p_rir=0.5,cond=None if r else (g.uniform(-35,-15),False,None,"tr")),None,3)
    for f in b.nz[part::parts]:
        x=load16(f)[:30*SR]
        if len(x)>2*SR and rms(x)>1e-5: add(degrade(g,b,x,(0,len(x)),p_rir=0.2,cond=(g.uniform(-55,-15),False,None,"nz")),None,4)
    np.savez(f"feat/{bol}_{part}.npz",E=np.concatenate(E),Y=np.concatenate(Y),L=np.array(L))
    print(bol,part,"olumlu",n1,"benzer",n2-n1,"diger",len(L)-n2,"adim",sum(l for l,_ in L),"sn",round(time.time()-t0),flush=True)
if __name__=="__main__": main()
