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
# geri dönüşüm kutusu
restart; tap "Download/"; tap "Download"; sleep 2; python3 .github/tap.py "K.java" uzun; sleep 1; tap "Sil"; sleep 1; shot g0-sil; tap "Sil"; sleep 3
tap "Menü"; tap "Geri dönüşüm Kutusu"; sleep 3; shot g1-kutu; tap "Seçenekler"; sleep 1; shot g2-menu; tap "Temizle"; sleep 1; shot g3-aralik; tap "Tüm dosyalar"; sleep 1; shot g4-uyari; tap "Tamam"; sleep 3; shot g5-bos
# çeviri modu: ikonlu menü, aynı APK'ya kaydetme ve imzalama
restart; tap "Download/"; tap "Download"; tap "deneme.apk"; sleep 3; tap "Göster"; sleep 3; tap "resources.arsc"; sleep 3; tap "Çeviri modu"; sleep 4; tap "[DEFAULT]"; sleep 3; tap "DM Manager"; sleep 2; tap "Tamam"; sleep 2
tap "Seçenekler"; sleep 1; shot t1-menu; tap "Sözlüğe kaydet"; sleep 1; tap "Seçenekler"; sleep 1; tap "Sözlük yöneticisi"; sleep 1; shot t2-sozluk; tap "Kapat"; tap "Seçenekler"; tap "Kontrol"; sleep 1; shot t3-kontrol; tap "Kapat"
tap "Seçenekler"; tap "Kaydet"; sleep 1; tap "[DEFAULT] üzerine yaz"; sleep 8; shot t4-kaydedildi; tap "İmzala"; sleep 2; shot t5-imzala; tap "Tamam"; sleep 15; shot t6-imzalandi; tap "Kapat"; sleep 2; shot t7-liste
adb shell ls -la /sdcard/Download > shots/dosyalar.txt
# .bak penceresi ve çeviriden çıkış sorusu
restart; tap "Download/"; tap "Download"; sleep 2; tap "deneme.apk.bak"; sleep 2; shot b1-bak; tap "İptal"
tap "deneme.apk"; sleep 3; tap "Göster"; sleep 3; tap "resources.arsc"; sleep 3; tap "Çeviri modu"; sleep 4; tap "[DEFAULT]"; sleep 3; tap "DM Düzen inceleyici"; sleep 2; tap "Tamam"; sleep 2; back; sleep 2; shot b2-cikis; tap "Doğrudan çık"; sleep 2; shot b3-diller
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
