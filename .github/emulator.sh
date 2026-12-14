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
# dex editörü: beyaz kutu, soldan açılan çekmece
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; sleep 3; tap "Göster"; sleep 3; tap "classes.dex"; sleep 3; tap "Dex Editör plus"; sleep 2; tap "Tamam"; sleep 8; shot e1-dex
tap "Menü"; sleep 2; shot e2-cekmece; tap "Proje seçenekleri"; sleep 1; shot e3-menu; back; sleep 1; back; sleep 2; shot e4-kapandi
tap "ARA"; sleep 1; tap "Yeni bir arama başlat"; sleep 2; adb shell input text MainActivity; sleep 1; tap "Tamam"; sleep 1; shot e5-ariyor; sleep 12; shot e6-sonuc
# çeviri modu: sağlayıcı yokken uyarı, elle aynı metni kabul etme
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; sleep 3; tap "Göster"; sleep 3; tap "resources.arsc"; sleep 3; shot f1-ac; tap "Çeviri modu"; sleep 4; tap "[DEFAULT]"; sleep 3; shot f2-mod; tap "DM Manager"; sleep 2; shot f3-elle; tap "Tamam"; sleep 3; shot f3-liste; tap "Otomatik çeviri"; sleep 2; shot f4-saglayici
# eklenti kartlarında logo
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "GITHUB"; sleep 8; shot c4-github

# APK bilgi penceresi ve çekmecedeki güneş / ay
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; sleep 4; shot a1-apk; tap "İmzalandı"; sleep 4; shot a2-imza
# dosya seçme penceresi: eklenti yükle
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "Eklenti yükle"; sleep 2; shot c1-sec; tap "Download"; sleep 2; shot c2-download; tap "/..."; sleep 1; shot c3-yol
restart; tap "Menü"; sleep 1; shot s1-ay; tap "Tema"; sleep 5; shot s2-sonra
restart; tap "Menü"; sleep 1; shot s3-gunes
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
