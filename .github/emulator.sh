set -x
P=com.darkneslord.dmmanager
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
adb shell am start -W -n $P/.MainActivity; sleep 5; shot 01-ana
tap "Seçenekler"; shot 02-menu; adb shell input keyevent 4
tap "Menü"; shot 03-cekmece
tap "DM Manager"; shot 04-hakkinda; adb shell input keyevent 4
tap "Menü"; tap "Yüklü Uygulamalar"; shot 05-uygulamalar; adb shell input keyevent 4
tap "K.java"; shot 06-kod; adb shell input keyevent 4
tap "deneme.apk"; shot 07-apk; adb shell input keyevent 4
python3 .github/tap.py "K.java" long; shot 08-uzun-basma; adb shell input keyevent 4
tap "Seçenekler"; tap "Tercihler"; tap "Tema rengi"; shot 09-tema-rengi; adb shell input keyevent 4; adb shell input keyevent 4
tap "Projeler/"; tap "Projeler"; shot 10-800-dosya
tap "Seçenekler"; tap "Tercihler"; tap "Tema rengi"; tap "#6E57B0"; adb shell input keyevent 4; shot 11-renkli
tap "Menü"; tap "DM Manager"; tap "Kullanıcı Bilgisi"; shot 12-kullanici; adb shell input keyevent 4
adb shell dumpsys gfxinfo $P reset >/dev/null
for i in 1 2 3 4 5 6; do adb shell input swipe 200 1200 200 300 120; done
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky|percentile" > shots/akicilik.txt
adb logcat -d -b crash > shots/cokme.txt
adb logcat -d | grep -E "AndroidRuntime|$P" | tail -100 >> shots/cokme.txt
true
