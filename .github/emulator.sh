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
arsc(){ restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "resources.arsc"; tap "$1"; sleep 4; }
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "resources.arsc"; tap "Çeviri modu"; sleep 5
tap "[DEFAULT]"; sleep 2; tap "DM Manager"; sleep 2; adb shell input text Yonetici; tap "Tamam"; shot a1-yazildi
tap "Seçenekler"; tap "Kaydet"; sleep 2; tap "[DEFAULT] üzerine yaz"; sleep 10; shot a2-kayit
adb pull /sdcard/Download/deneme_mod.apk mod.apk
$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/aapt2 dump resources mod.apk | grep -A3 app_name > shots/ceviri.txt 2>&1
adb logcat -d -b crash > shots/cokme.txt
