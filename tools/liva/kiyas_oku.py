import pickle,glob,sys,re,numpy as np
src=open("gen/kiyas.py",encoding="utf-8").read(); exec(src[src.index('EX={'):src.index('sess=')])
R=[];h=0
for f in glob.glob(f"feat/kiyas_{sys.argv[1]}_*.pkl"): r,x=pickle.load(open(f,"rb")); R+=r; h+=x
P=[r for r in R if r[0]==1];N=[r for r in R if r[0]==2];S=[r for r in R if r[0]==3]
rules={"simdiki kulak":lambda r:strict(r[4]),"model .9":lambda r:r[3]>=.9,"model .5+gevsek":lambda r:r[3]>=.5 and loose(r[5]),"model .3+gevsek":lambda r:r[3]>=.3 and loose(r[5]),
 ".93 ya da .3+gevsek":lambda r:r[3]>=.93 or (r[3]>=.3 and loose(r[5])),".95/.5g/.1siki":lambda r:r[3]>=.95 or (r[3]>=.5 and loose(r[5])) or (r[3]>=.1 and strict(r[5])),
 ".95/.4g/simdiki":lambda r:r[3]>=.95 or (r[3]>=.4 and loose(r[5])) or strict(r[4])}
bins=[("yakin sessiz >-34dB",lambda r:r[1]>-34 and r[2]>12),("yakin gurultu",lambda r:r[1]>-34 and r[2]<=12),("uzak sessiz",lambda r:r[1]<=-34 and r[2]>12),("uzak gurultu",lambda r:r[1]<=-34 and r[2]<=12)]
print("ornek",len(P),len(N),len(S),"saat %.2f"%h)
for n,f in rules.items():
    print("%-22s"%n,"hepsi %.2f"%np.mean([f(r) for r in P])," ".join(f"{b}: %.2f"%np.mean([f(r) for r in P if c(r)]) for b,c in bins),"| benzer %.3f"%np.mean([f(r) for r in N]),"| yanlis/saat %.1f"%(sum(f(r) for r in S)/h))
print([ (round(r[3],2),r[5]) for r in P if .3<=r[3]<.93 and not loose(r[5])][:25]); print([(round(r[3],2),r[5]) for r in S if r[3]>.3 and (loose(r[5]) or r[3]>.93)][:12])
