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
# Küçük deneme dex'i: a.A sınıfı a.B'yi kullanır
mkdir -p kd/src/a kd/out
printf 'package a; public class A { public String f(){ return new B().g(); } }\n' > kd/src/a/A.java
printf 'package a; public class B { public String g(){ return "merhaba"; } }\n' > kd/src/a/B.java
BT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)
javac --release 8 -d kd/out kd/src/a/*.java && $BT/d8 --min-api 26 --output kd kd/out/a/*.class
adb push kd/classes.dex /sdcard/Download/kucuk.dex
printf '.class public La/Ice;\n.super Ljava/lang/Object;\n' > Ice.smali
adb shell mkdir -p /sdcard/Ice && adb push Ice.smali /sdcard/Ice/Ice.smali
restart; tap "Menü"; shot d0-cekmece; tap "Tema"; sleep 3; tap "Menü"; shot d1-gece; tap "Tema"; sleep 3
restart; tap "Download/"; tap "Download"; tap "kucuk.dex"; sleep 4; shot e0-acilis
tap "Dex Editör"; sleep 3; shot e1-agac
tap "a"; sleep 1; python3 .github/tap.py "a" long; shot e2-menu
tap "Ekle"; sleep 1; tap "#2"; adb shell input text Cccc; shot e3-ekle; tap "Tamam"; sleep 4; shot e4-eklendi
python3 .github/tap.py "B" long; tap "Adlandır"; sleep 1; adb shell input keyevent KEYCODE_MOVE_END KEYCODE_DEL; adb shell input text Yeni; shot e5-adlandir; tap "Tamam"; sleep 4; shot e6-adlandi
tap "A"; sleep 4; shot e7-smali; adb shell input keyevent 4; sleep 2
python3 .github/tap.py "A" long; tap "İçe al"; sleep 1; shot e8-icealsec; tap ".."; sleep 1; tap "Ice/"; tap "Ice.smali"; sleep 4; shot e9-icealindi
python3 .github/tap.py "a" long; tap "Toplu işlemler"; sleep 2; shot f1-toplu; tap "A"; shot f2-kismi; tap "Dışa aktar"; sleep 4; shot f3-disa; tap "Kapat"
python3 .github/tap.py "Cccc" long; tap "Sil"; sleep 1; shot f4-silsor; tap "Sil"; sleep 4; shot f5-silindi
python3 .github/tap.py "a" long; tap "Ara"; sleep 1; shot f6-ara; adb shell input keyevent 4 4
tap "Oluştur"; sleep 8; shot f7-kaydedildi
adb shell ls -R /sdcard/Download > shots/dosyalar.txt
adb pull /sdcard/Download/kucuk_mod.dex m.dex && $BT/dexdump -d m.dex | grep -E "Class descriptor|invoke|new-instance" > shots/dex.txt
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
