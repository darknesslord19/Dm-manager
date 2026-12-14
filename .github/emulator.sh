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
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "PLUGIN"; sleep 8; shot p1-liste; tap "3DES KUR"; sleep 1; shot p2-onay; tap "Yükle"; sleep 15; tap "Kapat"; sleep 6; shot p3-kurulu
restart; tap "Menü"; tap "Tema"; sleep 5; restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "PLUGIN"; sleep 8; shot p4-koyu
# APK Araçları: Dex Anti-Karıştırma, Xml Toplu Değiştirme, Doküman sağlayıcı
restart; tap "Download/"; tap "Download"; sleep 2
python3 .github/tap.py "deneme.apk" uzun; sleep 1; tap "Araçlar"; sleep 1; tap "APK Araçları"; sleep 1; shot h1-liste
tap "Dex Anti-Karıştırma (ad çözme)"; sleep 1; shot h2-onay; tap "Başlat"; sleep 15; shot h3-sonuc; tap "Kapat"
python3 .github/tap.py "deneme.apk" uzun; sleep 1; tap "Araçlar"; sleep 1; tap "APK Araçları"; sleep 1
tap "Xml Toplu Değiştirme"; sleep 1; shot h4-xml; tap "İptal"
python3 .github/tap.py "deneme.apk" uzun; sleep 1; tap "Araçlar"; sleep 1; tap "APK Araçları"; sleep 1
tap "Doküman sağlayıcı yerleştir"; sleep 1; shot h5-saglayici; tap "Ekle"; sleep 8; shot h6-sonuc
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
