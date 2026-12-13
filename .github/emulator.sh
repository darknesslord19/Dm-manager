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
adb shell am start -W -n $P/.MainActivity; sleep 5; shot 01-ana
tap "Seçenekler"; shot 02-menu; adb shell input keyevent 4
tap "Menü"; shot 03-cekmece
tap "DM Manager"; shot 04-hakkinda; adb shell input keyevent 4
tap "Menü"; tap "Yüklü Uygulamalar"; shot 05-uygulamalar; adb shell input keyevent 4
tap "K.java"; shot 06-kod; adb shell input keyevent 4
tap "deneme.apk"; shot 07-apk; adb shell input keyevent 4
python3 .github/tap.py "K.java" long; shot 08-uzun-basma; adb shell input keyevent 4
tap "Seçenekler"; tap "Tercihler"; tap "Tema rengi"; shot 09-tema-rengi; adb shell input keyevent 4; adb shell input keyevent 4
tap "Projeler/"; tap "Projeler"; shot 10-800-dosya
tap "Seçenekler"; tap "Tercihler"; tap "Tema rengi"; tap "#6E57B0"; adb shell input keyevent 4; shot 11-renkli
tap "Menü"; tap "DM Manager"; tap "Kullanıcı Bilgisi"; shot 12-kullanici; adb shell input keyevent 4
# APK imzalama: önce test anahtarı, sonra dosyadan (tek kullanımlık) anahtar
openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj "/CN=Deneme" -keyout k.pem -out deneme.x509.pem
openssl pkcs8 -topk8 -nocrypt -in k.pem -outform DER -out deneme.pk8
adb push deneme.pk8 deneme.x509.pem /sdcard/Download/
APKSIGNER=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/apksigner
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; tap "İşlev"; tap "APK imzala"; shot 13-imzala
tap "Tamam"; sleep 5; shot 14-test-imzali; tap "Kapat"
adb pull /sdcard/Download/deneme_sign.apk s1.apk && $APKSIGNER verify -v --print-certs s1.apk | head -12 > shots/imza.txt
tap "deneme.apk"; tap "İşlev"; tap "APK imzala"; tap "Anahtar: Test anahtarı  ▾"; tap "pk8 + x509.pem seç"; shot 15-anahtar
tap "deneme.pk8"; tap "deneme.x509.pem"; tap "Tamam"; sleep 5; shot 16-pk8-imzali; tap "Kapat"
adb pull "/sdcard/Download/deneme_sign (1).apk" s2.apk || adb shell ls /sdcard/Download >> shots/imza.txt
$APKSIGNER verify -v --print-certs s2.apk | head -12 >> shots/imza.txt
unzip -l s2.apk | grep META-INF/ >> shots/imza.txt
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Menü"; tap "DM Manager"; tap "Hakkında"; shot 17-hakkinda-acik
tap "Hakkında"; shot 18-hakkinda-kapali; adb shell input keyevent 4
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
adb shell input swipe 540 2130 540 1500 300; shot 19-yer-imleri; tap "/storage/emulated/0/Download"; sleep 2
adb shell input swipe 60 435 420 435 150; shot 20-secim; tap "Tür"; shot 21-tur; adb shell input keyevent 4
python3 .github/tap.py "Üst klasör" long; shot 22-yola-git; adb shell input keyevent 4; adb shell input keyevent 4
python3 .github/tap.py "Diğer paneli eşitle" long; sleep 1; adb shell input text '\!apk'; tap "Tamam"; shot 23-filtre
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
shot 24-alt-cubuk
tap "Menü"; tap "Yüklü Uygulamalar"; sleep 3; shot 25-liste
tap "DM Manager"; sleep 2; shot 26-bilgi
tap "APK çıkart"; sleep 3; shot 27-cikarildi; tap "Kapat"
tap "Seçenekler"; shot 28-liste-menu; tap "Hepsini seç"; shot 29-secili; adb shell input keyevent 4
adb shell ls -l /sdcard/ > shots/cikan.txt
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Seçenekler"; shot 30-menu-yeni; tap "Gizli dosyalar  ▸"; shot 31-gizli; adb shell input keyevent 4
adb shell am force-stop $P; adb shell rm -f "/sdcard/Download/deneme_mod*"; adb shell am start -W -n $P/.MainActivity; sleep 5
shot 32-ok-sol
tap "Download/"; tap "Download"; shot 33-ok
tap "deneme.apk"; tap "İşlev"; tap "Manifest düzenle"; sleep 6; shot 34-manifest
tap "Seçenekler"; shot 34a-menu; adb shell input keyevent 4
tap "Düzenle"; shot 34b-kalem; adb shell input keyevent 4
tap "Gezgin"; shot 34c-gezgin; adb shell input keyevent 4
tap "Kaydet"; sleep 6; shot 36-manifest-kaydedildi; tap "İmzala"; tap "Tamam"; sleep 8; shot 37-manifest-imzali; tap "Kapat"
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; tap "İşlev"; tap "Metinleri düzenle (ARSC)"; sleep 6; shot 35-metinler
tap "app_name"; sleep 2; adb shell input text "_X"; shot 39-metin-duzenle; tap "Tamam"; shot 40-metin-degisti; tap "Kaydet"; sleep 6; tap "İmzala"; tap "Tamam"; sleep 8; shot 38-metin-imzali; tap "Kapat"
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; tap "İşlev"; tap "DEX düzenle (smali)"; sleep 2; shot 41a-ile-ac
tap "Dex mülkiyeti"; sleep 3; shot 41b-mulkiyet; tap "Kapat"
tap "deneme.apk"; tap "İşlev"; tap "DEX düzenle (smali)"; tap "Dex Editör"; sleep 3; shot 41c-multidex
tap "Hepsini seç"; tap "Tamam"; sleep 8; shot 41-dex
tap "com"; shot 42-agac; tap "darkneslord.dmmanager"; shot 42-siniflar
tap "ARA"; shot 43a-ara; tap "Yeni bir arama başlat"; shot 43b-pencere; tap "Smali"; tap "Metin"; sleep 1; adb shell input text "Jiagu"; tap "Tamam"; sleep 45; shot 43-arama
tap "ApkInfo"; sleep 4; shot 44-smali
tap "Seçenekler"; shot 44a-menu; tap "Talimat sorgusu"; shot 44b-talimat; tap "Kapat"
tap "Gezgin"; shot 44c-gezgin; tap "Tercihler"; shot 44d-menu-tercih; tap "İptal"
python3 .github/tap.py "schemes" long; shot 44e-islemler; tap "Kullanımları bulun"; sleep 45; shot 44f-kullanim
tap "MainActivity"; sleep 5; shot 44g-satir; adb shell input keyevent 4; sleep 2
tap "GEÇMİŞ"; tap "com.darkneslord.dmmanager.ApkInfo"; sleep 4
tap "Seçenekler"; tap "Ara"; tap "Bul"; adb shell input text "Jiagu"; tap "Değiştir"; adb shell input text "Zzzz"; shot 45-degistir; tap "Tümünü değiştir"; sleep 2; shot 45a-degisti
tap "Kaydet"; sleep 5; shot 46-derlendi; adb shell input keyevent 4; sleep 2; shot 47-isaretli
tap "Oluştur"; sleep 15; shot 48-dex-kaydedildi; tap "İmzala"; tap "Tamam"; sleep 12; shot 49-dex-imzali; tap "Kapat"
tap "GEÇMİŞ"; shot 49a-gecmis; tap "DİZE"; sleep 5; shot 49b-dize
tap "Filtre"; adb shell input text "Zzzz"; tap "Tamam"; sleep 4; shot 49c-filtre
tap "Değiştir"; tap "Yeni metin"; adb shell input text "Yyyy"; tap "Tamam"; sleep 15; shot 49d-degisti; tap "Kapat"
tap "Oluştur"; sleep 15; tap "Sonra"
adb pull "/sdcard/Download/deneme_mod (2)_mod.apk" y.apk && mkdir -p y && unzip -oq y.apk "classes*.dex" -d y && echo "dize değişikliği: $(cat y/*.dex | grep -ac "Yyyy")" > shots/dize.txt
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; tap "İşlev"; tap "DEX düzenle (smali)"; tap "Dex2Smali"; sleep 25; shot 50-dex2smali; tap "Kapat"
# çekmece menüsü ve yer imi paneli
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Menü"; tap "Çekmece seçenekleri"; shot 57-cekmece-menu; tap "Araçlar grubunu yönet"; shot 58-araclar; tap "Tamam"
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
read W H <<< $(adb shell wm size | grep -o "[0-9]*x[0-9]*" | tr x " ")
tap "Download/"; tap "Download"
D=$(adb shell wm density | grep -o "[0-9]*$" | tail -1)
Y=$((H - 76 * D / 160))
adb shell input swipe $((W / 2)) $Y $((W / 2)) $((Y - H / 4)) 200; sleep 2; shot 59-yerimleri; tap "Geçmiş"; shot 60-gecmis
adb shell input keyevent 4
# başlatıcı simgesi
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Seçenekler"; tap "Tercihler"; tap "Başlatıcı simgesi"; shot 64-simge
tap "Koyu arka plan (uyarlanabilir)"; tap "Zümrüt"; shot 65-simge-koyu; tap "Tamam"; sleep 3
adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $P | tail -1 > shots/simge.txt
adb shell input keyevent 3; sleep 2; adb shell input swipe 500 1800 500 300 200; shot 66-uygulama-listesi
# hızlı düzenleme ve klonlama
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; shot 51-apk-bilgi; tap "Göster"; sleep 2; shot 52-apk-icerik
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Download/"; tap "Download"
tap "deneme.apk"; tap "İşlev"; tap "Hızlı düzenleme (klonla)"; sleep 4; shot 53-hizli
tap "Yeni paket adı"; shot 54-klon; tap "Kaydet"; sleep 10; tap "Tamam"; sleep 10; shot 55-klon-imzali; tap "Kapat"
adb pull /sdcard/Download/deneme_klon_sign.apk k.apk && $AAPT2 dump badging k.apk | grep -E "^package" > shots/klon.txt
echo "kurulum: $(adb install k.apk 2>&1 | tail -1)" >> shots/klon.txt
adb shell am start -W -n $P.clone1/$P.MainActivity | grep Status >> shots/klon.txt; sleep 4
echo "pid: $(adb shell pidof $P.clone1)" >> shots/klon.txt; shot 56-klon-acik
adb uninstall $P.clone1
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
# tutamaçla sona in, APK aç, geri dön: aynı yerde kalmalı
adb shell 'cp /sdcard/Download/deneme.apk /sdcard/Projeler/zz.apk'
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
tap "Projeler"; sleep 3
adb shell input swipe 200 1200 200 1100 100; adb shell input swipe $((W / 2 - 8)) 350 $((W / 2 - 8)) 2040 800
adb exec-out screencap -p > shots/61-tutamac.png
tap "zz.apk"; tap "Göster"; sleep 3; shot 62-apk-ici; tap "Üst klasör"; shot 63-geri-donus
adb shell rm /sdcard/Projeler/zz.apk
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5
adb shell dumpsys gfxinfo $P reset >/dev/null
for i in 1 2 3 4 5 6; do adb shell input swipe 200 1200 200 300 120; done
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky|percentile" > shots/akicilik.txt
. .github/yeni.sh
adb logcat -d -b crash > shots/cokme.txt
adb logcat -d | grep -E "AndroidRuntime|$P" | tail -100 >> shots/cokme.txt
# Düzenlenip imzalanan APK'lar gerçekten okunuyor ve kuruluyor mu?
AAPT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)/aapt2
adb shell ls /sdcard/Download > shots/duzenleme.txt
adb pull "/sdcard/Download/deneme_mod (2)_sign.apk" x.apk && mkdir -p x && unzip -oq x.apk "classes*.dex" -d x && echo "dex değişikliği: $(cat x/*.dex | grep -ac "360 Zzzz")" >> shots/duzenleme.txt
adb pull /sdcard/Download/deneme.apk o.apk
adb pull "/sdcard/Download/deneme_mod_sign.apk" m.apk
adb pull "/sdcard/Download/deneme_mod (1)_sign.apk" t.apk
for f in o m; do $AAPT dump xmltree --file AndroidManifest.xml $f.apk | sed 's/(line=[0-9]*)//' > $f.xml; done
echo "manifest farkı:" >> shots/duzenleme.txt; diff o.xml m.xml >> shots/duzenleme.txt
$AAPT dump badging t.apk | grep -E "application-label:|^package" >> shots/duzenleme.txt
adb uninstall $P
for f in m t x; do echo "kurulum $f: $(adb install $f.apk 2>&1 | tail -1)" >> shots/duzenleme.txt; adb shell am start -W -n $P/.MainActivity | grep Status >> shots/duzenleme.txt; sleep 4; adb shell pidof $P >> shots/duzenleme.txt; adb uninstall $P; done
adb logcat -d -b crash >> shots/cokme.txt
true
