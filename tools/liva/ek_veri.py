# ek_veri.py <dev|test> <parca> <parcalar> <kat> : FLEURS konusmasi (yalniz olumsuz) -> ozellik
import sys,numpy as np,glob,time; sys.path.insert(0,"gen"); import veri as V
s,p,n,kat=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]); bol="egit" if s=="dev" else "test"
fs=sorted(glob.glob(f"dl/fleurs/{s}/**/*.wav",recursive=True))[p::n]; g=np.random.default_rng(900+p+(50 if s=="test" else 0)); b=V.Bank(bol,900+p,ntr=20,nnoise=60); F=V.Feat(1); E=[];Y=[];L=[];t=time.time()
for f in fs:
    x=V.load16(f)
    if len(x)<16000*2: continue
    for r in range(kat):
        q=float(g.uniform(.9,1.15)); m=int(len(x)/q); z=np.interp(np.arange(m)*q,np.arange(len(x)),x).astype(np.float32)
        c=(g.uniform(-40,-14),g.random()<.4,None if g.random()<.5 else float(g.uniform(3,25)),g.choice(["nz","tr"])); e=F(V.degrade(g,b,z,(0,len(z)),cond=c)); E.append(e);Y.append(np.zeros(len(e),np.int8));L.append((len(e),3))
np.savez(f"feat/{bol}_f{p}.npz",E=np.concatenate(E),Y=np.concatenate(Y),L=np.array(L)); print("BITTI",s,p,len(fs),"saat %.2f"%(sum(l for l,_ in L)*.08/3600),"sn",round(time.time()-t))
