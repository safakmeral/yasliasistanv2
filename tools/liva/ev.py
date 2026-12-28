import numpy as np,sys,time,re
from multiprocessing import Pool
from scipy.signal import fftconvolve
D="kws/sherpa-onnx-kws-zipformer-zh-en-3M-2025-12-20"
Z=None
def load():
    global Z
    if Z is None: Z=dict(np.load("clips.npz"))
    return Z
def rms(x): return np.sqrt(np.mean(x**2)+1e-12)
def make(k,cond,seed):
    z=load(); x=z[k]; g=np.random.default_rng(seed)
    lead=g.integers(14000,26000); y=np.zeros(lead+len(x)+20000,np.float32); y[lead:lead+len(x)]=x
    lvl,rt,snr=cond
    if rt:
        t=np.arange(int(rt*16000))/16000; h=g.standard_normal(len(t))*np.exp(-6.9*t/rt); h/=np.sqrt((h**2).sum()); h*=1.0; h[0]+=0.8
        y=fftconvolve(y,h)[:len(y)].astype(np.float32)
    s=rms(y[lead:lead+len(x)]); y*=10**(lvl/20)/s
    if snr is not None:
        negs=[q for q in z if q.startswith("neg")]; b=np.zeros(len(y),np.float32)
        for _ in range(3):
            o=0
            while o<len(b):
                c=z[negs[g.integers(len(negs))]]; m=min(len(c),len(b)-o); b[o:o+m]+=c[:m]; o+=m+800
        y+=b*10**((lvl-snr)/20)/rms(b)
    y+=g.standard_normal(len(y)).astype(np.float32)*10**(-62/20)
    return np.round(np.clip(y,-1,1)*32767)/32768
def agc(y,target=0.1,maxg=100.):
    # yavas tepe izleyen kazanc, 30 ms'lik cercevelerle (telefondaki gibi, gelecege bakmaz)
    F=480; o=y.copy(); env=0.003
    for i in range(0,len(y),F):
        r=rms(y[i:i+F]); env=max(r,env*0.985) if r<env else env+(r-env)*0.6
        o[i:i+F]=y[i:i+F]*min(maxg,target/max(env,1e-4))
    return np.clip(o,-1,1).astype(np.float32)
CONDS={"yakin":(-22,0,None),"kisik":(-45,0.3,None),"uzak":(-52,0.6,None),"cok_uzak":(-57,0.7,None),"tv10":(-28,0.3,10),"tv5":(-28,0.4,5),"tv0":(-28,0.4,0)}
def spot(a):
    name,chunk,kw,score,thr,use=a
    import sherpa_onnx,tempfile,os
    f=f"kw_{name}.txt"; open(f,"w").write("\n".join(k+" @LIVA" for k in kw))
    s=sherpa_onnx.KeywordSpotter(tokens=f"{D}/tokens.txt",encoder=f"{D}/encoder-epoch-13-avg-2-chunk-{chunk}-left-64.int8.onnx",decoder=f"{D}/decoder-epoch-13-avg-2-chunk-{chunk}-left-64.onnx",joiner=f"{D}/joiner-epoch-13-avg-2-chunk-{chunk}-left-64.int8.onnx",keywords_file=f,num_threads=1,keywords_score=score,keywords_threshold=thr,max_active_paths=4)
    z=load(); res={}
    pos=[k for k in z if k.startswith("pos")]; neg=[k for k in z if k.startswith("neg")]
    def run(y):
        if use: y=agc(y)
        st=s.create_stream(); st.accept_waveform(16000,y); st.input_finished(); n=0
        while s.is_ready(st):
            s.decode_stream(st)
            if s.get_result(st): n+=1; s.reset_stream(st)
        return n
    for c,v in CONDS.items():
        p=pos[::5] if c!="yakin" else pos[::3]
        res[c]=sum(run(make(k,v,i))>0 for i,k in enumerate(p))/len(p)
    fa=[k for i,k in enumerate(neg) for c in ("yakin","uzak") if run(make(k,CONDS[c],i))]
    return name,res,fa,len(neg)*2
if __name__=="__main__":
    A=["L IY1 V AH0"];B=["L IY1 V AH0","L IY0 V AA1","L IY1 V AA1","L IY0 V AH0"];C=B+["L IH0 V AA1","L IY1 V AA0","L IY1 V AO1","L IH1 V AH0"]
    jobs=[]
    for ch in (8,16):
        for n,k in (("A",A),("B",B),("C",C)):
            for sc,th in ((1.5,0.25),(2.5,0.12)):
                jobs.append((f"{n}{ch}_{sc}_{th}_agc",ch,k,sc,th,True))
    jobs.append(("B16_1.5_0.25_ham",16,B,1.5,0.25,False))
    t=time.time()
    with Pool(5) as p:
        for n,r,fa,m in p.imap_unordered(spot,jobs): print(n," ".join(f"{k}={v:.2f}" for k,v in r.items()),f"yanlis={len(fa)}/{m}",sorted(set(fa))[:6],flush=True)
    print(time.time()-t)
