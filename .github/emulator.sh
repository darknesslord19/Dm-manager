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
back(){ sleep 1; adb shell input keyevent 4; }
tap(){ sleep 1; python3 .github/tap.py "$1"; }
restart(){ adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5; }
# eklenti ekranı: bağlantı gizli, temalı düğmeler
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "GITHUB"; sleep 8; shot p1-liste; tap "3DES Kur"; sleep 1; shot p2-onay; tap "Yükle"; sleep 15; tap "Kapat"; sleep 6; shot p3-kurulu
restart; tap "Menü"; tap "Tema"; sleep 5; restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "GITHUB"; sleep 8; shot p4-koyu
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
