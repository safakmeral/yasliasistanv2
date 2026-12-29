import json,vaka,statistics as st,sys
for i,m in enumerate(vaka.M):
    ok=0;ms=[];bad=[];err=0
    try: L=[json.loads(l) for l in open(f"g{i}.out",encoding="utf8")]
    except Exception: continue
    for r in L:
        n,_,chk=vaka.C[r["i"]]
        if r["code"]!=200: err+=1; bad.append(n+":"+str(r["code"])+r["body"][:70]); continue
        e=json.loads(r["body"])["result"]; ms.append(r["ms"])
        try: g=chk(e["eylemler"])
        except Exception as x: g=False
        ok+=g
        if not g: bad.append(n+" ["+str(json.loads(r["body"]).get("model"))+"]: "+e["durum"][:110]+" → "+str([(x["ne"],x["no"],x["metin"]) for x in e["eylemler"]]))
    print(f"\n## {m}: {ok}/{len(L)} dogru, hata {err}, ortanca {st.median(ms) if ms else '-'} ms, en uzun {max(ms) if ms else '-'}")
    for b in bad[:6]: print("   ",b)
