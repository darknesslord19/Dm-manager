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
adb shell 'printf "<html><head><title>Deneme Sayfa</title></head><body>\n<h1 id=a>bekliyor</h1>\n<a href=\"#x\">bag</a>\n<script>document.getElementById(\"a\").textContent=\"JS calisti \"+(6*7)</script>\n</body></html>\n" > /sdcard/t.html'
adb shell 'mkdir -p /sdcard/Android/data/deneme.paket && echo gizli > /sdcard/Android/data/deneme.paket/gizli.txt'
gh release download -R RikkaApps/Shizuku -p '*.apk' -O shizuku.apk && adb install -g shizuku.apk
restart; shot d1-iki-panel
tap "t.html"; sleep 3; shot d2-editor
tap "Seçenekler"; tap "Ara"; sleep 2; adb shell input text body; shot d3-bul
tap "SONRAKİ"; shot d4-sonraki; tap "×"; adb shell input keyevent 4
tap "Çalıştır"; sleep 4; shot d5-calistir
restart; tap "Android"; tap "data"; sleep 3; shot e1-izinsiz
adb shell 'd=$(dirname $(pm path moe.shizuku.privileged.api | head -1 | cut -d: -f2)); $d/lib/x86_64/libshizuku.so'
sleep 8
restart; tap "Android"; tap "data"; sleep 3; shot e2-izin
tap "Allow all the time"; sleep 8; shot e3-data
tap "deneme.paket"; sleep 3; shot e4-paket
tap "gizli.txt"; sleep 3; shot e5-dosya
adb logcat -d -b crash > shots/cokme.txt
