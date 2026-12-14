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
# Bütün eklentiler: bilgisayar denemesi (çeviriler gerçek ağla) ve telefonda toplu yükleme
curl -sfL -o json.jar https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar
sh eklentiler/deneme/dene.sh "$PWD/json.jar" ag > shots/eklenti.txt 2>&1
python3 eklentiler/yap.py ekl
adb push ekl/DM-Eklentiler.zip /sdcard/Download/DM-Eklentiler.zip
adb shell 'printf "\"merhaba\"\n" > /sdcard/Download/m.txt'
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "Eklenti yükle"; sleep 1; tap "Download/"; tap "DM-Eklentiler.zip"; shot g1-uyari; tap "Yükle"; sleep 150; shot g2-yuklendi; tap "Kapat"; shot g3-liste
tap "AES  v1"; tap "Ayarlar"; sleep 2; shot g4-aes; tap "Kapat"
restart; tap "Download/"; tap "Download"; tap "m.txt"; sleep 3; tap "Seçenekler"; tap "Çevir"; sleep 8; shot g5-pencere
tap "Sağlayıcı"; sleep 1; shot g6-saglayici; tap "Base58"; sleep 4; shot g7-base58
tap "Sağlayıcı"; sleep 1; tap "AES"; sleep 3; shot g8-anahtarsiz
tap "Sağlayıcı"; sleep 1; for i in 1 2 3; do adb shell input swipe 500 1500 500 500 200; sleep 1; done; shot g9-son; tap "Yandex Çeviri"; sleep 8; shot g10-yandex
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
