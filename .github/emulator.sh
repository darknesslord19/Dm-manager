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
adb shell 'printf "<html><body>\nbir body iki body\n</body></html>\n" > /sdcard/Download/t.html'
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; tap "Göster"; sleep 2; tap "resources.arsc"; tap "Çeviri modu"; sleep 5; shot a1-diller
tap "[DEFAULT]"; sleep 2; shot a2-liste
adb shell input swipe 270 600 270 600 900; sleep 1; adb shell input swipe 270 900 270 900 900; shot a3-secim
tap "Aralığı seç"; shot a4-aralik
tap "Otomatik çeviri"; shot a5-pencere; tap "Tamam"; sleep 12; shot a6-sonuc
tap "Kapat"; tap "Ekle veya seçimi bırak"; tap "DM Manager"; sleep 2; shot a7-duzenle; adb shell input text Yeni; tap "Tamam"; sleep 1; shot a8-yazildi
tap "Seçenekler"; tap "Kaydet"; sleep 2; shot a9-nereye; tap "üzerine yaz"; sleep 8; shot a10-kayit
restart; tap "Download/"; tap "Download"; tap "t.html"; sleep 3
tap "Seçenekler"; tap "Ara"; sleep 2; adb shell input text body; shot b1-bul
tap "REP"; sleep 1; adb shell input text govde; shot b2-rep
tap "SONRAKİ"; tap "REP"; shot b3-degisti
restart
adb shell input swipe 540 2130 540 900 2500 & sleep 1.6; adb exec-out screencap -p > shots/c1-surukle.png; wait; sleep 2; shot c2-acik
adb shell input swipe 540 1020 540 2200 300; sleep 2; shot c3-kapali
adb shell input swipe 540 2130 540 2070 100; sleep 2; shot c4-kisa
restart; adb shell input swipe 540 2130 540 900 300; sleep 2; tap "Panel seçenekleri"; shot c5-menu
tap "Grup ekle"; adb shell input text Filmler; tap "Tamam"; shot c6-grup
tap "Panel seçenekleri"; tap "Toplu işlemler"; tap "Camera"; shot c7-toplu; tap "Bitti"
tap "Panel seçenekleri"; tap "Yüksekliği ayarla"; adb shell input swipe 540 1170 900 1170 300; shot c8-yukseklik; tap "Tamam"
adb logcat -d -b crash > shots/cokme.txt
