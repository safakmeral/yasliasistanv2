# sesim.py [--klasor K] [--koy] : "Sesimi tanit" kayitlariyla egitim, eski ve yeni modelin ayni ayrilmis kayitlarda kiyasi
# Kayitlar telefondan (adb run-as) alinir; --klasor verilirse o klasorden. Her ucuncu kayit egitime girmez, yalniz sinamadir.
# --koy : yeni basliklari, yalniz olcumde daha iyiyse, uygulamanin assets/liva klasorune koyar.
import sys,os,glob,subprocess,tarfile,io,shutil,time,argparse
BURA=os.path.dirname(os.path.abspath(__file__)); DEPO=os.path.dirname(os.path.dirname(BURA)); VERI=os.environ.get("LIVA_VERI",os.path.join(os.path.dirname(DEPO),"liva-egitim"))
a=argparse.ArgumentParser(); a.add_argument("--klasor"); a.add_argument("--koy",action="store_true"); a=a.parse_args(); K=a.klasor and os.path.abspath(a.klasor)
os.chdir(VERI); sys.path.insert(0,BURA)
import numpy as np,torch; import veri as V; from bul import Bul
torch.set_num_threads(max(1,os.cpu_count()//2)); torch.manual_seed(0); SR=V.SR
t0=time.time(); say=lambda *x:print(*x,flush=True)

def al():
    adb=shutil.which("adb") or os.path.join(os.environ.get("LOCALAPPDATA",""),"Android/Sdk/platform-tools/adb.exe")
    r=subprocess.run([adb,"exec-out","run-as","tr.yasliasistan.app","tar","-c","-C","no_backup","liva"],capture_output=True)
    d=os.path.join(VERI,"kayitlar"); shutil.rmtree(d,ignore_errors=True); os.makedirs(d)
    try:
        with tarfile.open(fileobj=io.BytesIO(r.stdout)) as t:
            for m in t.getmembers():
                n=os.path.basename(m.name)
                if m.isfile() and n.endswith(".wav"): open(os.path.join(d,n),"wb").write(t.extractfile(m).read())
    except tarfile.TarError: sys.exit("Telefonda kayit bulunamadi: once uygulamada 'Sesimi tanit'.")
    return d

K=K or al(); fs=sorted(glob.glob(os.path.join(K,"*.wav"))); kendi=[];baska=[];yok=[]; F=V.Feat(4); bul=Bul(os.path.join(DEPO,"app/src/main/assets/liva"),F)
for f in fs: # her kaydin yaninda sozcugun basi ve sonu durur
    n=os.path.basename(f)[:-4]; p,i=n.rsplit("-",1); x=V.load16(f)
    if p=="baska": e=V.env(x,480); k=np.where(e>max(np.percentile(e,20)*2.5,e.max()*.08))[0]; baska.append((p,int(i)%3==0,x,(k[0]*480,(k[-1]+1)*480))); continue
    r=bul(x); kendi.append((p,int(i)%3==0,x,r[:2])) if r else yok.append(n)
if yok: say("sozcuk bulunamadi, kullanilmadi (yeniden alinmali):",*yok)
eg=[r for r in kendi if not r[1]]; si=[r for r in kendi if r[1]]; beg=[r for r in baska if not r[1]]; bsi=[r for r in baska if r[1]]
say("kayit: Liva",len(kendi),"(egitim",len(eg),"sinama",len(si),") baska",len(baska))
if len(eg)<8 or len(si)<4: sys.exit("Egitim icin kayit az.")

g=np.random.default_rng(7)
def bozuk(b,p,x,yer,ham,word=True):
    """Bir kaydin baska bir hali: hiz, duzey, oda, gurultu. ham: yalniz oldugu gibi. Sozcugun bittigi yer de doner."""
    a,e=yer; f=1. if ham else float(g.uniform(.88,1.14))
    if f!=1.: n=int(len(x)/f); x=np.interp(np.arange(n)*f,np.arange(len(x)),x).astype(np.float32); a,e=int(a/f),int(e/f)
    lead=x[:max(int(a*.9),SR//4)]; pre=np.concatenate([lead[::-1],lead,lead[::-1]]) # odanin kendi sesiyle uzatilir
    if ham: y=np.concatenate([pre,x]); return V.agc(y),len(pre)+e
    s=x[a:e]; l=20*np.log10(V.rms(s)+1e-6)
    if word and p=="yakin" and g.random()<.6: # temiz kayit: baska odalar, uzaklik, televizyon
        return V.compose(g,b,s.copy(),len(s))
    y=np.concatenate([pre,x]); snr=float(g.uniform(3,22)) if p!="tv" and g.random()<.6 else None
    return V.degrade(g,b,y,(len(pre)+a,len(pre)+e),cond=(float(np.clip(l+g.uniform(-14,6),-60,-14)),p=="yakin" and g.random()<.5,snr,g.choice(["tr","nz"]))),len(pre)+e
class Dizi:
    def __init__(s): s.E=[];s.Y=[];s.S=[];s.o=0
    def ekle(s,y,e,k):
        E=F(y); q=np.zeros(len(E),np.int8)
        if e is not None: d=(np.array([V.end_sample(i) for i in range(len(E))])-e)/SR; q[:]=np.where((d>=-.02)&(d<=.34),1,np.where((d>-.35)&(d<.9),-1,0))
        s.E.append(E);s.Y.append(q);s.S.append((s.o,len(E),k));s.o+=len(E)
    def son(s): return np.concatenate(s.E),np.concatenate(s.Y),s.S
b=V.Bank("egit",7,ntr=60,nnoise=60); d=Dizi()
for p,_,x,yer in eg:
    for i in range(60): d.ekle(*bozuk(b,p,x,yer,i<4),p)
for p,_,x,yer in beg:
    for i in range(40): d.ekle(bozuk(b,p,x,yer,i<4,False)[0],None,p)
UE,UY,US=d.son(); b=V.Bank("test",8,ntr=40,nnoise=40); d=Dizi()
for p,_,x,yer in si:
    for i in range(12): d.ekle(*bozuk(b,p,x,yer,i==0),(p,i==0))
for p,_,x,yer in bsi:
    for i in range(12): d.ekle(bozuk(b,p,x,yer,i==0,False)[0],None,("baska",i==0))
TE,TY,TS=d.son(); say("ornekler hazir",len(UE),"adim, sn",round(time.time()-t0))

def oku(ad):
    E=[];Y=[];S=[];o=0
    for f in sorted(glob.glob(f"feat/{ad}_*.npz")):
        z=np.load(f);E.append(z["E"]);Y.append(z["Y"])
        for l,k in z["L"]: S.append((o,l,k));o+=l
    return np.concatenate(E),np.concatenate(Y),S
def adimlar(S): # on alti adimlik gecmisi olanlar ve hangi diziden geldikleri
    return np.concatenate([np.arange(s+15,s+l) for s,l,k in S if l>=16]),np.concatenate([np.full(l-15,i) for i,(s,l,k) in enumerate(S) if l>=16])
class Net(torch.nn.Module): # train.py'deki ag
    def __init__(s,ad):
        super().__init__(); m=torch.load(f"feat/{ad}.pt"); s.W,H=m["W"],m["H"]; n=torch.nn; s.register_buffer("mu",m["s"]["mu"]); s.register_buffer("sd",m["s"]["sd"])
        s.c=n.Sequential(n.Conv1d(96,H,1),n.ReLU(),n.Dropout(.2),n.Conv1d(H,H,3,padding=1),n.BatchNorm1d(H),n.ReLU(),n.Dropout(.2),n.Conv1d(H,H//2,3,padding=1),n.ReLU())
        s.f=n.Sequential(n.Flatten(),n.Dropout(.3),n.Linear(H//2*s.W,64),n.ReLU(),n.Linear(64,1)); s.load_state_dict(m["s"]); s.eval()
    def forward(s,x): return s.f(s.c(((x-s.mu)/s.sd).transpose(1,2)))[:,0]
def puan(n,E,I):
    n.eval(); off=np.arange(-n.W+1,1)
    with torch.no_grad(): return np.concatenate([n(torch.from_numpy(E[I[i:i+16384,None]+off].astype(np.float32))).numpy() for i in range(0,len(I),16384)])

E,Y,S=oku("egit"); I,D=adimlar(S); y=Y[I]; kk=np.array([k for *_,k in S])[D]; P=I[y==1]; Nh=I[(y==0)&(kk==2)]; No=I[(y==0)&(kk!=2)]
J,_=adimlar(US); J=J+len(E); uy=UY[J-len(E)]; UP=J[uy==1]; UN=J[uy==0]; E=np.concatenate([E,UE])
def ayarla(ad):
    """Var olan baslik, kullanicinin sesi de katilarak biraz daha egitilir."""
    n=Net(ad); r=np.random.default_rng(1); off=np.arange(-n.W+1,1); N=int(os.environ.get("STEPS","1000")); B=768
    opt=torch.optim.AdamW(n.parameters(),4e-4,weight_decay=1e-3); sch=torch.optim.lr_scheduler.OneCycleLR(opt,6e-4,total_steps=N)
    for s in range(N):
        if s%(N//3)==0: c=r.choice(No,300000,False); zor=c[np.argsort(-puan(n,E,c))[:9000]]; n.train() # yanildigi konusmalar
        ix=np.concatenate([r.choice(UP,B//8),r.choice(P,B//8),r.choice(UN,B//16),r.choice(Nh,B*3//16),r.choice(zor,B//8),r.choice(No,B*3//8)])
        x=torch.from_numpy(E[ix[:,None]+off].astype(np.float32)); x=x+torch.randn_like(x)*.6; h=torch.zeros(len(ix)); h[:B//4]=.98; w=torch.ones(len(ix)); w[B//4:]=1.5
        l=torch.nn.functional.binary_cross_entropy_with_logits(n(x),h,w); opt.zero_grad(); l.backward(); opt.step(); sch.step()
    return n.eval()
def toplu(ns,E,S): # uygulamadaki gibi: basliklarin ortalamasi, iki kare
    I,D=adimlar(S); m=np.mean([puan(n,E,I) for n in ns],0); q=np.full(len(E),-9.,np.float32); q[I]=m; ilk=np.r_[True,D[1:]!=D[:-1]]; q[I[~ilk]]=((m[1:]+m[:-1])/2)[~ilk[1:]]; return q
def olc(ns):
    T=np.log(.8/.2); q=toplu(ns,TE,TS); r={}
    tut=[(k,q[s:s+l][TY[s:s+l]!=0].max()>=T) for s,l,k in TS if k[0]!="baska"]
    r["kayit, oldugu gibi"]=np.mean([v for k,v in tut if k[1]])
    for p in("yakin","uzak","tv"):
        v=[v for k,v in tut if k[0]==p]
        if v: r[p]=np.mean(v)
    r["hepsi"]=np.mean([v for _,v in tut]); v=[q[s:s+l].max()>=T for s,l,k in TS if k[0]=="baska"]
    if v: r["baska sozde yanlis"]=np.mean(v)
    q=toplu(ns,GE,GS); r["baska seslerin Liva'si"]=np.mean([q[s:s+l][GY[s:s+l]!=0].max()>=T for s,l,k in GS if k==1]); r["benzer sozde yanlis"]=np.mean([q[s:s+l].max()>=T for s,l,k in GS if k==2]); n=0
    for s,l,k in GS:
        if k!=3: continue
        w=np.where(q[s:s+l]>=T)[0]; n+=len(w) and 1+int((np.diff(w)>12).sum())
    r["yanlis/saat"]=n/(sum(l for _,l,k in GS if k==3)*.08/3600); return r
GE,GY,GS=oku("test"); say("veri okundu, sn",round(time.time()-t0))
# f*: sinama seslerini hic gormemis basliklar (durust olcum), s*: uygulamadakiler. Ikisi de ayni bicimde egitilir.
R={}; yeni={}
for ad,adlar in(("olcum",("f10","f13","f16")),("uygulama",("s10","s13","s16"))):
    R[ad,"eski"]=olc([Net(x) for x in adlar]); yeni[ad]=[ayarla(x) for x in adlar]; R[ad,"yeni"]=olc(yeni[ad]); say(ad,"bitti, sn",round(time.time()-t0))
say("\n%-24s%10s%10s   |%10s%10s"%("","eski","yeni","uygulama","yenisi"))
for k in R["olcum","eski"]: say("%-24s%10.3f%10.3f   |%10.3f%10.3f"%(k,*(R[q][k] for q in R)))
o,n=R["olcum","eski"],R["olcum","yeni"]; iyi=n["hepsi"]>o["hepsi"]+.02 and n["yanlis/saat"]<=o["yanlis/saat"]*1.05 and n["baska seslerin Liva'si"]>=o["baska seslerin Liva'si"]-.03 and R["uygulama","yeni"]["hepsi"]>R["uygulama","eski"]["hepsi"]
os.makedirs("yeni",exist_ok=True)
class Out(torch.nn.Module):
    def __init__(s,n): super().__init__(); s.n=n
    def forward(s,x): return torch.sigmoid(s.n(x))
for i,m in enumerate(yeni["uygulama"]): torch.onnx.export(Out(m),torch.zeros(1,m.W,96),f"yeni/bas{i+1}.onnx",input_names=["x"],output_names=["p"],opset_version=17,dynamo=False)
say("\nSONUC:","yeni model DAHA IYI" if iyi else "yeni model daha iyi DEGIL, uygulamadaki kalsin","| dosyalar:",os.path.join(VERI,"yeni"))
if a.koy and iyi:
    for i in(1,2,3): shutil.copy(f"yeni/bas{i}.onnx",os.path.join(DEPO,"app/src/main/assets/liva"))
    say("Uygulamaya kondu; derleyip telefona kurun.")
