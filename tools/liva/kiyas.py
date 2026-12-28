# kiyas.py <model> <parca> : ayni bozuk sesler; yeni model, simdiki kulak ve ikisi birlikte
import sys,numpy as np,time,glob,re
sys.argv=[sys.argv[0]]+sys.argv[1:]; model=sys.argv[1]; part=int(sys.argv[2]); sys.path.insert(0,"gen")
import veri as V,onnxruntime as ort,sherpa_onnx
K="C:/Users/safakh/Desktop/real/yasli-asistan/speech/src/main/assets/kulak/"
import os
rec=sherpa_onnx.OfflineRecognizer.from_transducer(encoder=K+"encoder.int8.onnx",decoder=K+"decoder.int8.onnx",joiner=K+"joiner.int8.onnx",tokens=[f for f in glob.glob(K+"*tokens*")][0],num_threads=2,model_type="nemo_transducer")
def ear(c):
    p=np.abs(c).max(); 
    if p<0.004: return ""
    s=rec.create_stream(); s.accept_waveform(16000,np.concatenate([np.zeros(1600,np.float32),c*0.8/p,np.zeros(4800,np.float32)])); rec.decode_stream(s); return s.result.text
EX={"liva","livaa","liiva","livva"}; NEAR={"leva","riva","niva","lifa","livia","livah","liba","yiva","ziva"}; CALL={"hey","ey","hei","he","e","a","ee","eee","bak","alo","canim","kizim"}
def words(t): return [w for w in re.sub(r"[^\w' ]"," ",t.replace("İ","i").replace("I","ı").lower().replace("ı","i").replace("w","v")).split()]
def strict(t):
    w=words(t)
    if not w: return False
    if w[0] in EX: return True
    r=list(w)
    while r and r[0] in CALL: r.pop(0)
    return bool(r) and len(w)-len(r)<=2 and (r[0] in EX or (len(r)==1 and r[0] in NEAR))
LO=re.compile(r"(l|r|n|y|z|d|b|v|m)?[ieıüa]+(v|f|b|w|y)+[aeıo]h?$")
def loose(t): # ikinci denetim: "liva"ya benzer bir sozcuk, bas ya da son
    w=words(t); return any(x in EX or x in NEAR or (3<=len(x)<=6 and LO.fullmatch(x)) for x in w)
sess=ort.InferenceSession(f"feat/{model}.onnx"); W=sess.get_inputs()[0].shape[1]
g=np.random.default_rng(77+part); b=V.Bank("test",77+part,ntr=40,nnoise=40); F=V.Feat(2)
allp=sorted(glob.glob("tts2/pos_*.mp3")); first={}
for f in allp:
    v=V.voice(f); i=int(f[-9:-4]); a=first.get(v,(i,0)); first[v]=(min(a[0],i),a[1]+1)
def one(y,raw,e):
    E=F(y).astype(np.float32); n=len(E)-W+1
    if n<=0: return None
    p=np.concatenate([sess.run(None,{"x":E[i:i+W][None]})[0] for i in range(n)]); s=np.array([V.end_sample(k+W-1) for k in range(n)])
    if e is not None: ok=(s>e-0.35*16000)&(s<e+0.6*16000); p2=np.where(ok,p,0)
    else: p2=p
    k=int(p2.argmax()); at=int(s[k])
    c=y[max(0,at-int(1.6*16000)):at+int(0.25*16000)]; t2=ear(c)       # ikinci asama: modelin gosterdigi yer
    if e is None: t1=ear(raw[-int(2.5*16000):] if len(raw)>40000 else raw)
    else: t1=ear(raw[max(0,e-int(1.0*16000)):e+int(0.5*16000)])       # simdiki: ses parcasi (en iyi hal)
    return float(p2.max()),t1,t2
keep={}
def deg(*a,**k):
    keep["x"]=None; return real(*a,**k)
real=V.degrade; oldagc=V.agc
def agc(y): keep["x"]=y.astype(np.float32); return oldagc(y)
V.agc=agc
t0=time.time(); R=[]
P=[f for f in b.P if V.ctx_of(f,first) in(-1,0,1,2,3,4,8,9,10)]; N=b.N; g.shuffle(P); g.shuffle(N)
for i,f in enumerate(P):
    if time.time()-t0>28: break
    x=V.trim(V.load16(f)); lvl=g.uniform(-58,-16); snr=float(g.uniform(-2,22)) if g.random()<.75 else None
    y,e=V.compose(g,b,x,len(x),cond=(lvl,g.random()<.6,snr,g.choice(["tr","nz"]))); r=one(y,keep["x"],e)
    if r: R.append((1,lvl,99 if snr is None else snr)+r)
t0=time.time()
for f in N:
    if time.time()-t0>14: break
    x=V.trim(V.load16(f)); y,e=V.compose(g,b,x,len(x),cond=(g.uniform(-45,-16),g.random()<.6,float(g.uniform(3,25)),"nz")); r=one(y,keep["x"],None)
    if r: R.append((2,0,0)+r)
t0=time.time(); hrs=0
for f in g.permutation(b.tr):
    if time.time()-t0>25: break
    x=V.load16(f); y=V.degrade(g,b,x.copy(),(0,len(x)),cond=(g.uniform(-40,-16),False,None,"tr")); hrs+=len(y)/16000/3600
    r=one(y,keep["x"],None)
    if r: R.append((3,0,0)+r)
import pickle; pickle.dump((R,hrs),open(f"feat/kiyas_{model}_{part}.pkl","wb")); print(len(R),hrs)
