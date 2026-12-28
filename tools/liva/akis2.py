import sys,numpy as np,time; sys.path.insert(0,"gen"); import veri as V,onnxruntime as ort
F=V.Feat(2); g=np.random.default_rng(9); b=V.Bank("test",9,ntr=20,nnoise=20); ss=[ort.InferenceSession(f"feat/{n}.onnx") for n in sys.argv[1:]]
def sc(E):
    q=[]
    for s in ss:
        W=s.get_inputs()[0].shape[1]; p=np.array([s.run(None,{"x":E[i-W+1:i+1][None].astype(np.float32)})[0][0] for i in range(16,len(E))]); q.append(np.log(p/(1-p+1e-7)+1e-7))
    m=np.mean(q,0); return 1/(1+np.exp(-m))
R=[];t=time.time()
while time.time()-t<45:
    f=b.P[g.integers(len(b.P))]; x=V.trim(V.load16(f)); y,e=V.compose(g,b,x,len(x),cond=(g.uniform(-50,-16),g.random()<.5,float(g.uniform(2,25)),"tr"))
    A=F(y); mel=[];o1=[];o2=[]
    for i in range(1760,len(y)+1,1280):
        mel+=list(F.m.run(None,{"input":(y[None,i-1760:i]*32767).astype(np.float32)})[0].reshape(-1,32)/10+2)
        if len(mel)>=76:
            w=np.array(mel[-76:],np.float32); mx=np.array(mel[-500:]).max()
            o1.append(np.maximum(w,mx-8)); o2.append(w)
    e1,e2=[F.e.run(None,{"input_1":np.array(o,np.float32)[...,None]})[0].reshape(-1,96) for o in(o1,o2)]
    if len(A)<20: continue
    R.append((sc(A).max(),sc(e1).max(),sc(e2).max()))
R=np.array(R); print(len(R),"yakalama .8 butun/duzeltmeli/duzeltmesiz",(R>=.8).mean(0),(R>=.9).mean(0),"ort fark",np.abs(R[:,0]-R[:,1]).mean(),np.abs(R[:,0]-R[:,2]).mean())
