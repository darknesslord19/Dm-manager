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
# GitHub sekmesi: listele, tek kur, kaldır, tümünü kur; simgeler ve tercihler
adb shell 'printf "\"merhaba\"\n" > /sdcard/Download/m.txt'
restart; tap "Menü"; shot s1-ay; tap "Tema"; sleep 4; tap "Menü"; sleep 1; shot s2-gunes
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; shot h1-bos; tap "GITHUB"; sleep 8; shot h2-liste
tap "A1Z26 Kur"; sleep 1; shot h3-uyari; tap "Yükle"; sleep 20; shot h4-kuruldu; tap "Kapat"; sleep 6; shot h5-kaldir
tap "KURULU"; sleep 2; shot h6-kurulu; tap "A1Z26 açık"; shot h7-kapali; tap "GITHUB"; tap "A1Z26 Kaldır"; tap "Kaldır"; sleep 3; shot h8-kaldirildi
tap "Tümünü kur (42)"; tap "Yükle"; sleep 170; shot h9-toplu; tap "Kapat"; sleep 6; tap "KURULU"; sleep 2; shot i1-kurulu
restart; tap "Menü"; tap "Çekmece seçenekleri"; tap "Tercihler"; sleep 2; for i in 1 2 3 4 5; do adb shell input swipe 500 1800 500 300 200; sleep 1; done; shot i2-tercih
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
