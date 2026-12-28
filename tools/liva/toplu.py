# toplu.py ad1 ad2 ... : basliklarin ortalamasi, yumusatma ve esikler (gorulmemis sesler)
import numpy as np,glob,sys,onnxruntime as ort
E=[];Y=[];S=[];o=0
for f in sorted(glob.glob("feat/test_*.npz")):
    d=np.load(f);E.append(d["E"]);Y.append(d["Y"])
    for l,k in d["L"]: S.append((o,l,k)); o+=l
E=np.concatenate(E).astype(np.float32);Y=np.concatenate(Y); Q={}
so=ort.SessionOptions();so.intra_op_num_threads=2
for n in sys.argv[1:]:
    s=ort.InferenceSession(f"feat/{n}.onnx",so);W=s.get_inputs()[0].shape[1];q=np.zeros(len(E),np.float32);one=s.get_inputs()[0].shape[0]==1
    I=np.concatenate([np.arange(a+W-1,a+l) for a,l,k in S if l>=W]);off=np.arange(-W+1,1)
    import torch
    m=torch.load(f"feat/{n}.pt");sd=m["s"];H=m["H"];nn=torch.nn
    c=nn.Sequential(nn.Conv1d(96,H,1),nn.ReLU(),nn.Dropout(.2),nn.Conv1d(H,H,3,padding=1),nn.BatchNorm1d(H),nn.ReLU(),nn.Dropout(.2),nn.Conv1d(H,H//2,3,padding=1),nn.ReLU());f=nn.Sequential(nn.Flatten(),nn.Dropout(.3),nn.Linear(H//2*W,64),nn.ReLU(),nn.Linear(64,1))
    c.load_state_dict({k[2:]:v for k,v in sd.items() if k.startswith("c.")});f.load_state_dict({k[2:]:v for k,v in sd.items() if k.startswith("f.")});c.eval();f.eval()
    with torch.no_grad():
        for i in range(0,len(I),16384): j=I[i:i+16384]; q[j]=f(c(((torch.from_numpy(E[j[:,None]+off])-sd["mu"])/sd["sd"]).transpose(1,2)))[:,0].numpy()
    Q[n]=q
sg=lambda x:1/(1+np.exp(-x))
def ev(p,name,ths=(.5,.6,.7,.8,.85,.9,.93,.95)):
    hrs=sum(l for _,l,k in S if k==3)*.08/3600;hn=sum(l for _,l,k in S if k==4)*.08/3600;print(name)
    for th in ths:
        P=np.mean([p[a:a+l][Y[a:a+l]!=0].max()>=th for a,l,k in S if k==1]);N=np.mean([p[a:a+l].max()>=th for a,l,k in S if k==2])
        def cnt(kk):
            n=0
            for a,l,k in S:
                if k!=kk: continue
                last=-99
                for i in np.where(p[a:a+l]>=th)[0]:
                    if i-last>12:n+=1
                    last=i
            return n
        print(" %.2f yakalama %.3f benzer %.3f konusma/saat %.2f gurultu/saat %.2f"%(th,P,N,cnt(3)/hrs,cnt(4)/hn))
m=np.mean(list(Q.values()),0); ev(sg(m),"ortalama")
s2=np.concatenate([[0],(m[1:]+m[:-1])/2]); ev(sg(s2),"ortalama, 2 kare")
s3=np.concatenate([[0,0],(m[2:]+m[1:-1]+m[:-2])/3]); ev(sg(s3),"ortalama, 3 kare")
