# kos.sh ad,ad,... : gonder, calistir, bekle, sonuclari al
export MSYS_NO_PATHCONV=1; A="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"; P=tr.yasliasistan.app
tar cf y.tar *.pcm $(echo $1 | tr ',' '\n' | sed 's/$/.json/')
"$A" push y.tar /data/local/tmp/lv.tar >/dev/null; "$A" shell "run-as $P sh -c 'mkdir -p files/live && cd files/live && rm -f *.out && tar xf /data/local/tmp/lv.tar'"; "$A" shell rm /data/local/tmp/lv.tar
"$A" logcat -c; "$A" shell am broadcast -n $P/.live.LiveLineProbe --es s "$1" >/dev/null
N=$(echo $1 | tr ',' '\n' | wc -l)
for i in $(seq 1 45); do sleep 2; D=$("$A" logcat -d -s LiveProbe:I | grep -cE "done|failed"); [ "$D" -ge "$N" ] && break; done
for s in $(echo $1 | tr ',' ' '); do "$A" exec-out "run-as $P cat files/live/$s.out" > $s.out; done
"$A" logcat -d | grep -E "LiveProbe|closed 1" | tail -5
