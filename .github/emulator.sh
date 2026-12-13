set -x
P=com.darkneslord.dmmanager
AAPT2=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/aapt2
mkdir -p shots
adb install -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/Download /sdcard/DCIM/Camera /sdcard/Projeler
adb shell 'printf "public class K {\n  // selam\n  int x = 5;\n  String s = \"merhaba\";\n}\n" > /sdcard/Download/K.java'
adb shell 'echo merhaba > /sdcard/notlar.txt; for i in $(seq 1 800); do echo $i > /sdcard/Projeler/dosya_$i.txt; done'
adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/deneme.apk
adb logcat -c
shot(){ sleep 3; adb exec-out screencap -p > shots/$1.png; }
tap(){ sleep 1; python3 .github/tap.py "$1"; }
restart(){ adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5; }
# çekmecede öğe görünene kadar kaydır
drawer(){ restart; tap "Menü"; sleep 1; for i in 1 2 3; do python3 .github/tap.py "$1" | grep -q bulunamadı || return 0; adb shell input swipe 300 1700 300 1100 500; sleep 1; done; echo "YOK: $1"; }
drawer "FTP sunucusu"; tap "Başlat"; sleep 4; shot 83-ftp
PASS=$(adb shell run-as $P cat shared_prefs/dm.xml | grep ftpPass | sed 's/.*>\(.*\)<.*/\1/')
for p in 2121 2300 2301 2302 2303 2304 2305 2306 2307 2308 2309; do adb forward tcp:$p tcp:$p; done
python3 - "$PASS" > shots/ftp.txt 2>&1 <<'PY'
import ftplib, io, sys
f = ftplib.FTP(); f.encoding = 'utf-8'; f.connect('127.0.0.1', 2121, 20); print(f.login('dm', sys.argv[1]))
f.cwd('/Download'); print(f.storbinary('STOR ftp_deneme.txt', io.BytesIO(b'merhaba ftp')))
out = io.BytesIO(); f.retrbinary('RETR ftp_deneme.txt', out.write); print(out.getvalue()); print(f.nlst()[:10])
PY
# istemci, açık sunucuya bağlanır (hizmet, ekran kapansa da sürer)
adb shell "run-as $P sed -i 's|</map>|<string name=\"cHost\">127.0.0.1</string><string name=\"cPort\">2121</string><string name=\"cUser\">dm</string></map>|' shared_prefs/dm.xml"
adb shell am force-stop $P
drawer "FTP sunucusu"; tap "Başlat"; sleep 3; adb shell input keyevent 4
tap "Menü"; sleep 1; for i in 1 2 3; do python3 .github/tap.py "FTP istemcisi" | grep -q bulunamadı || break; adb shell input swipe 300 1700 300 1100 500; sleep 1; done
sleep 2; tap "Parola (saklanmaz)"; adb shell input text "$PASS"; tap "Bağlan"; sleep 6; shot 84-ftp-istemci
# MCP ve terminal komutu
drawer "MCP Hizmeti"; tap "Başlat"; sleep 3; shot 82-mcp
TOKEN=$(adb shell run-as $P cat shared_prefs/dm.xml | grep mcpToken | sed 's/.*>\(.*\)<.*/\1/')
adb forward tcp:8765 tcp:8765
curl -sS -m 40 -X POST http://127.0.0.1:8765/mcp/$TOKEN -d '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"run_shell","arguments":{"command":"echo $((6*7)); ls /storage/emulated/0/Download | head -3"}}}' > shots/mcp.txt 2>&1
adb logcat -d -b crash > shots/cokme.txt
