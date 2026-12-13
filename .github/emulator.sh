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
arsc "Arsc Editör plus"; shot a4-gezgin
tap "ARA"; tap "Yeni bir arama başlat"; sleep 1; adb shell input text DM; shot a7-arama-kutu; tap "Tamam"; shot a8-sonuc
arsc "Çeviri modu"; tap "DM Manager"; sleep 2; adb shell input text Yonetici; tap "Tamam"; shot b7-liste
tap "Seçenekler"; tap "Kaydet"; sleep 8; shot b8-kayit
AAPT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/aapt2
adb pull /sdcard/Download/deneme_mod.apk mod.apk
$AAPT dump resources mod.apk | grep -A3 app_name > shots/ceviri.txt 2>&1
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "classes4.dex"; tap "Dex Editör plus"; sleep 2; tap "Hepsini seç"; tap "Tamam"; sleep 15; shot c1-dex
tap "com"; tap "darkneslord"; tap "dmmanager"; tap "About"; sleep 8; shot c2-smali; tap "Menü"; shot c3-proje
adb logcat -d -b crash > shots/cokme.txt
