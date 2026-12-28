# train.py <pencere> <gizli> <ad> [hepsi] : gomme dizilerinden "Liva" siniflandiricisi; test ayri ses/oda/konusma
import numpy as np,torch,glob,sys,time
W=int(sys.argv[1]);H=int(sys.argv[2]);name=sys.argv[3];full=len(sys.argv)>4; import os; SEED=int(os.environ.get("SEED","0")); torch.manual_seed(SEED); torch.set_num_threads(3)
def read(fs):
    E=[];Y=[];K=[];S=[];o=0
    for f in fs:
        d=np.load(f); E.append(d["E"]);Y.append(d["Y"])
        for l,k in d["L"]: S.append((o,l,k)); o+=l
    E=np.concatenate(E);Y=np.concatenate(Y); idx=[];kind=[]
    for s,l,k in S:
        if l>=W: idx.append(np.arange(s+W-1,s+l)); kind.append(np.full(l-W+1,k,np.int8))
    return E,Y,np.concatenate(idx),np.concatenate(kind),S
tr=sorted(glob.glob("feat/egit_*.npz"))+(sorted(glob.glob("feat/test_*.npz")) if full else [])
E,Y,I,K,_=read(tr); y=Y[I]; print("adim",len(E),"olumlu",int((y==1).sum()),"olumsuz",int((y==0).sum()),flush=True)
mu=E[::20].astype(np.float32).mean(0); sd=E[::20].astype(np.float32).std(0)+1e-3
Et=torch.from_numpy(E)
class Net(torch.nn.Module):
    def __init__(s):
        super().__init__(); s.register_buffer("mu",torch.tensor(mu)); s.register_buffer("sd",torch.tensor(sd)); n=torch.nn
        s.c=n.Sequential(n.Conv1d(96,H,1),n.ReLU(),n.Dropout(.2),n.Conv1d(H,H,3,padding=1),n.BatchNorm1d(H),n.ReLU(),n.Dropout(.2),n.Conv1d(H,H//2,3,padding=1),n.ReLU())
        s.f=n.Sequential(n.Flatten(),n.Dropout(.3),n.Linear(H//2*W,64),n.ReLU(),n.Linear(64,1))
    def forward(s,x): return s.f(s.c(((x-s.mu)/s.sd).transpose(1,2)))[:,0]
net=Net(); opt=torch.optim.AdamW(net.parameters(),2e-3,weight_decay=1e-3)
P=I[y==1]; Nh=I[(y==0)&(K==2)]; No=I[(y==0)&(K!=2)]; rng=np.random.default_rng(SEED); off=np.arange(-W+1,1)
steps=int(os.environ.get("STEPS","3200")); B=768; sch=torch.optim.lr_scheduler.OneCycleLR(opt,3e-3,total_steps=steps); hard=No[:0]; t=time.time()
def score(ix,bs=8192):
    net.eval(); o=[]
    with torch.no_grad():
        for i in range(0,len(ix),bs): o.append(torch.sigmoid(net(Et[torch.from_numpy(ix[i:i+bs,None]+off)].float())).numpy())
    net.train(); return np.concatenate(o) if o else np.zeros(0)
for s in range(steps):
    if s in(800,1500,2200,3000,3800,4600): # yanildigi konusma parcalari daha sik gosterilir
        c=rng.choice(No,min(300000,len(No)),False); q=score(c); hard=c[np.argsort(-q)[:9000]]
    nh=B//4; a=[rng.choice(P,B//4),rng.choice(Nh,nh)]
    a+= [rng.choice(hard,B//8),rng.choice(No,B*3//8)] if len(hard) else [rng.choice(No,B//2)]
    ix=np.concatenate(a); x=Et[torch.from_numpy(ix[:,None]+off)].float(); x=x+torch.randn_like(x)*0.6
    t_=torch.zeros(len(ix)); t_[:B//4]=0.98; w=torch.ones(len(ix)); w[B//4:]=1.5
    loss=torch.nn.functional.binary_cross_entropy_with_logits(net(x),t_,w); opt.zero_grad(); loss.backward(); opt.step(); sch.step()
    if s%800==0: print(s,round(float(loss.detach()),4),round(time.time()-t),flush=True)
net.eval(); torch.save({"s":net.state_dict(),"W":W,"H":H},f"feat/{name}.pt")
class Out(torch.nn.Module):
    def __init__(s,n): super().__init__(); s.n=n
    def forward(s,x): return torch.sigmoid(s.n(x))
torch.onnx.export(Out(net),torch.zeros(1,W,96),f"feat/{name}.onnx",input_names=["x"],output_names=["p"],opset_version=17,dynamo=False)
if full: sys.exit()
E,Y,I,K,S=read(sorted(glob.glob("feat/test_*.npz"))); Et=torch.from_numpy(E); q=np.zeros(len(E),np.float32); q[I]=score(I)
def events(p,th,gap=12):
    n=0;last=-99
    for i in np.where(p>=th)[0]:
        if i-last>gap: n+=1
        last=i
    return n
hrs=sum(l for _,l,k in S if k==3)*0.08/3600; hn=sum(l for _,l,k in S if k==4)*0.08/3600
print("test: konusma",round(hrs,2),"saat gurultu",round(hn,2),"saat")
for th in(.3,.5,.7,.8,.9,.95,.98):
    pos=[(q[s:s+l][Y[s:s+l]!=0].max()>=th) for s,l,k in S if k==1]; nr=[(q[s:s+l].max()>=th) for s,l,k in S if k==2]
    print(th,"yakalama %.3f"%np.mean(pos),"benzer sozde yanlis %.3f"%np.mean(nr),"konusmada/saat %.2f"%(sum(events(q[s:s+l],th) for s,l,k in S if k==3)/hrs),"gurultu/saat %.2f"%(sum(events(q[s:s+l],th) for s,l,k in S if k==4)/hn),flush=True)
