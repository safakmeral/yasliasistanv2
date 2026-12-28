import json,sys,glob
for n in sys.argv[1:]:
    print("=====",n); end=0; said="";heard=""
    for l in open(n+".out",encoding="utf8"):
        d=json.loads(l);e=d["e"];t=d["t"]
        if e=="speech-end": end=t
        if e in("heard","said"):
            if e=="heard": heard+=d["x"]
            else: said+=d["x"]
            continue
        if heard and e!="speech-begin" : print("   DUYDU:",heard.strip()); heard=""
        if said and e in("turn-complete","speech-begin","interrupted","end","step-limit"): print("   DEDI :",said.strip()); said=""
        if e=="usage": last=d["total"]; continue
        print(f"{t:6d} {e}",f"(+{t-end})" if e in("voice","tool","turn-complete","interrupted") else "",{k:v for k,v in d.items() if k not in("t","e","bytes")} or "")
