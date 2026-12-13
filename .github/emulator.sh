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
restart; tap "Download/"; tap "Download"; sleep 1
adb shell input swipe 270 500 290 1500 3000 & sleep 2; adb exec-out screencap -p > shots/a1-balon.png; wait; shot a2-yenilendi
arsc(){ restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "resources.arsc"; shot a3-ile-ac; tap "$1"; sleep 4; }
arsc "Arsc Editör plus"; shot a4-gezgin; tap "string  [02]"; tap "string  [03]"; shot a5-agac
tap "DİZE"; shot a6-dize; tap "ARA"; tap "Yeni bir arama başlat"; adb shell input text DM; shot a7-arama-kutu; tap "Tamam"; shot a8-sonuc
tap "Seçenekler"; shot a9-menu; adb shell input keyevent 4
arsc "Arsc Editör"; shot b1-basit; tap "com.darkneslord.dmmanager"; shot b2-paket
arsc "Kaynak sorgulayıcı"; adb shell input text app; tap "Tamam"; shot b3-sorgu
arsc "Çeviri modu"; shot b4-ceviri; tap "Otomatik çeviri"; shot b5-oto; tap "Tamam"; sleep 20; shot b6-cevrildi; tap "Kapat"; shot b7-liste
tap "Seçenekler"; tap "Kaydet"; sleep 8; shot b8-kayit
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "classes4.dex"; tap "Dex Editör plus"; sleep 2; tap "Tamam"; sleep 8; shot c1-dex
tap "com"; tap "darkneslord"; tap "dmmanager"; tap "About"; sleep 6; shot c2-smali; tap "Menü"; shot c3-proje
tap "Arsc Editör plus"; sleep 4; shot c4-arsc
adb logcat -d -b crash > shots/cokme.txt
