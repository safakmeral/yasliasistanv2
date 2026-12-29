# acilis.py [--sil] : Levi'yi acan saklanmis sesler (uygulamada "Beni acan sesleri sakla") kabloyla alinir, her birinin nedeni yazilir
# Kayit sessizse sorun koddadir, hafif ses varsa modelde. Dogru acilislar "Liva degil" diye egitime girmesin: sonucu "konusuldu" olanlar dinlenmeden kullanilmaz.
# --sil : is bitince bilgisayardaki kopyalari siler; telefondakini uygulamada "Saklamayi birak ve sil" siler.
import sys,os,glob,subprocess,tarfile,io,shutil
BURA=os.path.dirname(os.path.abspath(__file__)); DEPO=os.path.dirname(os.path.dirname(BURA)); VERI=os.environ.get("LIVA_VERI",os.path.join(os.path.dirname(DEPO),"liva-egitim")); K=os.path.join(VERI,"acilislar")
if "--sil" in sys.argv: shutil.rmtree(K,ignore_errors=True); sys.exit("Bilgisayardaki kopyalar silindi.")
adb=shutil.which("adb") or os.path.join(os.environ.get("LOCALAPPDATA",""),"Android/Sdk/platform-tools/adb.exe")
r=subprocess.run([adb,"exec-out","run-as","tr.yasliasistan.app","tar","-c","-C","no_backup","acilis"],capture_output=True); os.makedirs(K,exist_ok=True)
try:
    with tarfile.open(fileobj=io.BytesIO(r.stdout)) as t:
        for m in t.getmembers():
            n=os.path.basename(m.name)
            if m.isfile() and n.endswith((".wav",".txt")): open(os.path.join(K,n),"wb").write(t.extractfile(m).read())
except tarfile.TarError: sys.exit("Telefonda saklanmis acilis yok.")
os.chdir(VERI); sys.path.insert(0,BURA); sys.stdout.reconfigure(encoding="utf-8")
import numpy as np,veri as V; from bul import Bul
bul=Bul(os.path.join(DEPO,"app/src/main/assets/liva"))
try:
    import sherpa_onnx; k=os.path.join(DEPO,"speech/src/main/assets/kulak/")
    kulak=sherpa_onnx.OfflineRecognizer.from_transducer(encoder=k+"encoder.int8.onnx",decoder=k+"decoder.int8.onnx",joiner=k+"joiner.int8.onnx",tokens=k+"tokens.txt",num_threads=2,model_type="nemo_transducer")
except ImportError: kulak=None
print("%-19s %-9s %5s %-10s %7s %7s  %s"%("zaman","yol","puan","sonra","oda dB","ses dB","ikinci kulagin yazdigi"))
for f in sorted(glob.glob(os.path.join(K,"*"))):
    p=os.path.basename(f).rsplit(".",1)[0].split("_"); z=p[0]; z=f"{z[6:8]}.{z[4:6]} {z[9:11]}:{z[11:13]}:{z[13:15]}"
    if f.endswith(".txt"): print("%-19s %-9s dokunmayla acildi"%(z,p[1])); continue
    x=V.load16(f); e=20*np.log10(V.env(x,480)+1e-7); oda=np.percentile(e,20); ses=np.convolve(e,np.ones(10)/10,"valid").max(); m,_=bul.puan(x); y=""
    if kulak and abs(x).max()>.004: s=kulak.create_stream(); s.accept_waveform(16000,x*.8/abs(x).max()); kulak.decode_stream(s); y=s.result.text.strip()
    print("%-19s %-9s %5s %-10s %7.0f %7.0f  %s"%(z,p[1],p[2],p[3] if len(p)>3 else "?",oda,ses,(y or "-")+("  << SESSIZ: koda bak" if ses<oda+6 or ses<-68 else "")+f"  (yeniden puan {1/(1+np.exp(-m.max())):.2f})"))
