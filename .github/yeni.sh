# 3.5 özellikleri
restart(){ adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5; }
restart
tap "Seçenekler"; tap "Sırala"; shot 70-sirala; tap "İptal"
python3 .github/tap.py "K.java" long; tap "Özellik"; shot 71-ozellik; adb shell input keyevent 4
tap "Download/"; tap "Download"; python3 .github/tap.py "K.java" long; tap "Özellik"; shot 71-ozellik; tap "Kapat"
tap "deneme.apk"; tap "İmzalandı"; sleep 3; shot 72-imza-bilgi; tap "Kapat"; adb shell input keyevent 4
tap "deneme.apk"; tap "Göster"; sleep 2; tap "Seçenekler"; shot 73-arsiv-menu; tap "Test et"; sleep 5; shot 74-test-et; tap "Kapat"
restart
tap "Seçenekler"; tap "Tercihler"; shot 75-tercihler
for i in 1 2 3; do adb shell input swipe 500 2000 500 500 250; sleep 1; shot 76-tercihler-$i; done
# Simge değiştirme
adb exec-out screencap -p > yeni.png; adb push yeni.png /sdcard/Download/yeni.png
adb shell 'rm -f /sdcard/Download/deneme_mod* /sdcard/Download/deneme_klon*; cp /sdcard/Download/deneme.apk /sdcard/Download/sm.apk'
restart; tap "Download/"; tap "Download"
tap "sm.apk"; tap "İşlev"; tap "Hızlı düzenleme (klonla)"; sleep 3; shot 77-hizli
tap "Simgeyi değiştir"; tap "yeni.png"; sleep 2; shot 78-yeni-simge
tap "Kaydet"; sleep 8; tap "Tamam"; sleep 10; shot 79-simge-imzali; tap "Kapat"; shot 80-simge-liste
AAPT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/aapt2
adb pull /sdcard/Download/sm_mod_sign.apk sm.apk
{ $AAPT dump badging sm.apk | grep -E "^application|icon"; $AAPT dump resources sm.apk | grep -A2 dm_icon; } > shots/yenisimge.txt 2>&1
# MCP ve FTP
tap "Menü"; shot 81-cekmece; adb shell input swipe 300 2000 300 600 300; shot 81-cekmece-alt
tap "MCP Hizmeti"; tap "Başlat"; sleep 3; shot 82-mcp
TOKEN=$(adb shell run-as $P cat shared_prefs/dm.xml | grep mcpToken | sed 's/.*>\(.*\)<.*/\1/')
adb forward tcp:8765 tcp:8765
rpc(){ curl -sS -m 40 -X POST "http://127.0.0.1:8765/mcp" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d "$1" | head -c 600; echo; }
call(){ rpc "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"$1\",\"arguments\":$2}}"; }
{
  echo "anahtarsız: $(curl -s -o /dev/null -w '%{http_code}' -X POST http://127.0.0.1:8765/mcp -d '{}')"
  echo "adresteki anahtar: $(curl -s -o /dev/null -w '%{http_code}' -X POST http://127.0.0.1:8765/mcp/$TOKEN -d '{"jsonrpc":"2.0","id":1,"method":"ping"}')"
  rpc '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}'
  rpc '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
  call device_info '{}'
  call write_file '{"path":"/sdcard/Download/mcp.txt","content":"selam"}'
  call read_file '{"path":"/sdcard/Download/mcp.txt"}'
  call list_dir '{"path":"/storage/emulated/0/Download"}'
  call run_shell '{"command":"echo $((6*7))"}'
  call delete '{"path":"/storage/emulated/0/Download/mcp.txt"}'
  call apk_info '{"path":"/storage/emulated/0/Download/deneme.apk"}'
  call apk_edit '{"path":"/storage/emulated/0/Download/deneme.apk","output":"/storage/emulated/0/Download/mcp_mod.apk","label":"MCP"}'
  call apk_sign '{"path":"/storage/emulated/0/Download/mcp_mod.apk","output":"/storage/emulated/0/Download/mcp_sign.apk"}'
  call dex_classes '{"path":"/storage/emulated/0/Download/deneme.apk","filter":"dmmanager/ApkInfo"}'
} > shots/mcp.txt 2>&1
tap "Durdur"; sleep 2
adb shell input keyevent 4
tap "Menü"; adb shell input swipe 300 2000 300 600 300; tap "FTP sunucusu"; tap "Başlat"; sleep 3; shot 83-ftp
PASS=$(adb shell run-as $P cat shared_prefs/dm.xml | grep ftpPass | sed 's/.*>\(.*\)<.*/\1/')
for p in 2121 2300 2301 2302 2303 2304 2305 2306 2307 2308 2309; do adb forward tcp:$p tcp:$p; done
python3 - "$PASS" > shots/ftp.txt 2>&1 <<'PY'
import ftplib, io, sys
f = ftplib.FTP(); f.encoding = 'utf-8'; f.connect('127.0.0.1', 2121, 20); print(f.login('dm', sys.argv[1]))
f.cwd('/Download'); print(f.storbinary('STOR ftp_deneme.txt', io.BytesIO(b'merhaba ftp')))
out = io.BytesIO(); f.retrbinary('RETR ftp_deneme.txt', out.write); print(out.getvalue()); print(f.nlst()[:10])
PY
# istemci: kendi sunucusuna bağlanır
adb shell am force-stop $P
adb shell "run-as $P sed -i 's|</map>|<string name=\"cHost\">127.0.0.1</string><string name=\"cPort\">2121</string><string name=\"cUser\">dm</string></map>|' shared_prefs/dm.xml"
restart; tap "Menü"; adb shell input swipe 300 2000 300 600 300; tap "FTP sunucusu"; tap "Başlat"; sleep 3; adb shell input keyevent 4
tap "Menü"; adb shell input swipe 300 2000 300 600 300; tap "FTP istemcisi"; tap "Parola (saklanmaz)"; adb shell input text "$PASS"; tap "Bağlan"; sleep 5; shot 84-ftp-istemci
# Renk seçici
adb shell appops set $P SYSTEM_ALERT_WINDOW allow; adb shell appops set $P PROJECT_MEDIA allow
restart; tap "Menü"; adb shell input swipe 300 2000 300 600 300; tap "Renk seçici"; sleep 4; shot 85-renk-izin
tap "Start now"; tap "Start"; sleep 4; shot 86-renk
adb shell input swipe 540 1200 300 700 500; sleep 2; shot 87-renk-surukle
adb shell am force-stop $P
# Düzen inceleyici (uiautomator erişilebilirlik hizmetlerini askıya alır; burada kullanılmaz)
adb shell settings put secure enabled_accessibility_services $P/$P.InspectorService
adb shell settings put secure accessibility_enabled 1
adb shell am start -a android.settings.SETTINGS; sleep 6; shot 88-inceleyici
adb shell input tap 89 488; sleep 4; shot 89-inceleme
adb shell input tap 540 900; sleep 2; shot 90-secili
adb shell settings put secure accessibility_enabled 0
