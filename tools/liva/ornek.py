# telefon icin ornek dosyalar: bozuk "Liva"lar + bilgisayardaki puan
import sys,numpy as np; sys.path.insert(0,"gen"); import veri as V,onnxruntime as ort,soundfile as sf,os
F=V.Feat(2); g=np.random.default_rng(21); b=V.Bank("test",21,ntr=20,nnoise=20); ss=[ort.InferenceSession(f"feat/{n}.onnx") for n in sys.argv[1:]]; os.makedirs("tel",exist_ok=True); keep={}
old=V.agc
def agc(y): keep["x"]=y.copy(); return old(y)
V.agc=agc
for n in range(12):
    L=b.P if n<9 else b.N; f=L[g.integers(len(L))]; x=V.trim(V.load16(f)); y,e=V.compose(g,b,x,len(x),cond=((-20,-30,-38,-44,-50,-28,-28,-35,-40,-25,-30,-35)[n],n%2==1,(None,None,15,None,None,5,8,8,12,20,20,20)[n],"tr"))
    sf.write(f"tel/a{n:02d}.wav",keep["x"],16000,subtype="PCM_16"); E=F(y).astype(np.float32); q=[]
    for s in ss:
        W=s.get_inputs()[0].shape[1]; p=np.array([s.run(None,{"x":E[i-W+1:i+1][None]})[0][0] for i in range(12,len(E))]); q.append(np.log(p/(1-p+1e-7)+1e-7))
    m=1/(1+np.exp(-np.mean(q,0))); print(n,"%.3f"%m.max(),"%.2f"%(V.end_sample(12+m.argmax())/16000),"son %.2f"%(e/16000))
