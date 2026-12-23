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
adb push .github/fixtures/test-eklentiler.zip /sdcard/Download/test-eklentiler.zip
adb push .github/fixtures/Deneme.smali /sdcard/Download/Deneme.smali
adb push .github/fixtures/smngn.islevcubugu.json /sdcard/Download/smngn.islevcubugu.json
adb shell mkdir -p /sdcard/Karsi
adb shell 'printf "<html><body style=\"font-family:sans-serif\"><h1>Merhaba DM</h1><p>Önizleme testi</p></body></html>" > /sdcard/Karsi/sayfa.html'
adb shell 'printf "satir 1\nsatir 2\nesk\302\261 satir\nsatir 4\nsatir 5\n" > /sdcard/Karsi/eski.txt; printf "satir 1\nsatir 2\nyeni satir\nsatir 4\neklenen\nsatir 5\n" > /sdcard/Karsi/yeni.txt'
unzip -o -q app/build/outputs/apk/debug/app-debug.apk classes.dex classes2.dex -d /tmp/dx && adb push /tmp/dx/classes.dex /sdcard/Karsi/classes.dex && adb push /tmp/dx/classes2.dex /sdcard/Karsi/classes2.dex
adb push .github/fixtures/test-eklentiler-hatali.zip /sdcard/Download/test-eklentiler-hatali.zip
adb logcat -c
shot(){ sleep 3; adb exec-out screencap -p > shots/$1.png; }
back(){ sleep 1; adb shell input keyevent 4; }
tap(){ sleep 1; python3 .github/tap.py "$1"; }
restart(){ adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 5; }
# Otomatik deneme yok: premium özellik testleri için premium'u tercih dosyasına doğrudan yaz (on/off)
premium(){
  adb shell am force-stop $P
  adb exec-out "run-as $P cat shared_prefs/dm.xml" > /tmp/dm.xml 2>/dev/null || true
  python3 .github/premium.py $1 /tmp/dm.xml
  adb exec-in "run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/dm.xml'" < /tmp/dm.xml
}
premium on
# eklenti ekranı: bağlantı gizli, temalı düğmeler
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "PLUGIN"; sleep 8; shot p1-liste; tap "3DES KUR"; sleep 1; shot p2-onay; tap "Yükle"; sleep 15; tap "Kapat"; sleep 6; shot p3-kurulu
restart; tap "Menü"; tap "Tema"; sleep 5; restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; tap "PLUGIN"; sleep 8; shot p4-koyu
# İşlev menüsü: Xml Toplu Değiştirme, Doküman sağlayıcı, HTML şifrele (boş yol)
restart; tap "Download/"; tap "Download"; sleep 2
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1; shot h1-liste
tap "Xml Toplu Değiştirme"; sleep 1; shot h4-xml; tap "İptal"; sleep 1
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1
tap "Doküman sağlayıcı yerleştir"; sleep 1; shot h5-saglayici; tap "Ekle"; sleep 10; shot h6-sonuc; tap "Sonra"; sleep 1
# önceki adım dosyanın imzasını bozdu (yeniden imzalanmadı); bir sonraki bağımsız test için temiz kopya
restart; adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/deneme.apk; tap "Download/"; tap "Download"; sleep 2
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1
tap "HTML şifrele (AES)"; sleep 2; shot h7-htmlbos
# APK imzala: adlandırılmış anahtar, şema listesi, Yönet
restart; adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/deneme.apk; tap "Download/"; tap "Download"; sleep 2
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1
tap "APK imzala"; sleep 1; shot i1-imzala
tap "Şema"; sleep 1; shot i2-sema; tap "V1 + V2"; sleep 1; shot i3-secildi
tap "Yönet"; sleep 1; shot i4-yonet; tap "+  Anahtar içe aktar"; sleep 1; shot i5-ekle; tap "İptal"; sleep 1; tap "Kapat"; sleep 1
tap "Tamam"; sleep 8; shot i6-sonuc
# Arşive dosya yapıştırma: deneme.apk köküne K.java kopyala (sol panel arşivde, sağ panel Download'da)
restart; adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/deneme.apk
tap "Download"; sleep 1; tap "Diğer paneli eşitle"; sleep 1; shot j0-sync
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1; tap "Arşiv olarak aç"; sleep 2; shot j1-arsiv
python3 .github/tap.py "K.java" uzun; sleep 1; shot j2-menu
tap "<- Ekle •"; sleep 2; shot j3-ekle; tap "Tamam"; sleep 12; shot j4-sonuc; sleep 2; shot j5-icerik
# seçim: kaydırınca alt çubuk simgelere döner
restart; for y in 455 565 785 1115; do adb shell input swipe 100 $y 450 $y 200; sleep 1; done; shot k1-secim
# parmak satırdayken simge dışarı kaymış olmalı
adb shell input swipe 450 1335 150 1335 4000 & sleep 2; shot k2-kayarken; wait; sleep 1; shot k3-birakinca
# hex editör: notlar.txt'yi aç, bir baytı değiştir, kaydet, yeniden aç ve doğrula
restart; python3 .github/tap.py "notlar.txt" uzun; sleep 1; tap "İle aç..."; sleep 1; tap "Hex görüntüleyici"; sleep 2; shot l1-hex
python3 - <<'PY'
import re, subprocess, xml.etree.ElementTree as ET
subprocess.run(['adb', 'shell', 'uiautomator', 'dump', '/sdcard/ui.xml'], capture_output=True)
xml = subprocess.run(['adb', 'exec-out', 'cat', '/sdcard/ui.xml'], capture_output=True).stdout
for n in ET.fromstring(xml).iter('node'):
    if n.get('class', '').endswith('ListView'):
        x0, y0, x1, y1 = map(int, re.findall(r'\d+', n.get('bounds')))
        # ilk satırda, ofset sütunundan sonraki ilk hex baytın yaklaşık ortası
        x, y = str(x0 + (x1 - x0) * 2 // 5), str(y0 + 25)
        subprocess.run(['adb', 'shell', 'input', 'tap', x, y])
        break
PY
sleep 1; shot l2-secili
adb shell input text "58"; sleep 1; shot l3-deger
tap "Uygula"; sleep 1; tap "Kaydet"; sleep 1; shot l4-kaydedildi
back; python3 .github/tap.py "notlar.txt" uzun; sleep 1; tap "İle aç..."; sleep 1; tap "Hex görüntüleyici"; sleep 2; shot l5-dogrulama

scrolldrawer(){ adb shell input swipe 540 1900 540 400 300; sleep 1; adb shell input swipe 540 1900 540 400 300; sleep 1; }

# ayarları yedekleme: "Seçenekler" (üç nokta) menüsünden gerçek dokunuşla aç
restart; tap "Seçenekler"; sleep 1; shot m0-menu
tap "Tercihler"; sleep 1; shot m1-tercihler
tap "Ayarları dışa aktar"; sleep 2; shot m2-dısa-aktar
tap "Kapat"; sleep 1; tap "Ayarları içe aktar"; sleep 2; shot m3-ice-aktar
tap "dm-manager-ayarlar.json"; sleep 1; shot m4-onay; tap "Yükle"; sleep 2; shot m5-yuklendi

# XML otomatik tamamlama: manifest düzenleyicide yazarken çökme olmamalı
restart; adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/deneme.apk; tap "Download/"; tap "Download"; sleep 2
tap "deneme.apk"; sleep 3; tap "İşlev"; sleep 1; tap "Manifest düzenle"; sleep 2; shot n1-manifest
python3 .github/tap.py "#1"; sleep 1; adb shell input text "android:ex"; sleep 1; shot n2-oneri

# SFTP ve SMB istemcisi: bağlantı diyalogları açılmalı, boş/geçersiz sunucuyla bağlanma hatası çökmemeli
restart; tap "Menü"; sleep 1; scrolldrawer
tap "SFTP istemcisi"; sleep 1; shot o1-sftp
tap "Bağlan"; sleep 6; shot o2-sftp-hata
restart; tap "Menü"; sleep 1; scrolldrawer
tap "SMB istemcisi"; sleep 1; shot o3-smb
tap "Bağlan"; sleep 6; shot o4-smb-hata

# Yenileme: hem "Yinele" menüsü hem aşağı çekme, diske dışarıdan eklenen dosyayı göstermeli
restart; tap "Download/"; tap "Download"; sleep 2; shot q1-once
adb shell "echo test > /sdcard/Download/yinele_testi.txt"; sleep 1
tap "Seçenekler"; sleep 1; tap "Yinele"; sleep 2; shot q2-yinele-sonra
adb shell "echo test2 > /sdcard/Download/cekme_testi.txt"; sleep 1
adb shell input swipe 270 500 270 1700 900; sleep 1; shot q3-cekerken
sleep 2; shot q4-cektikten-sonra

# Kaydırma tutamacı / aşağı çekme çakışması: sağ panelde önce aşağı kaydırıp tutamacı görünür
# yap, sonra hemen en üstten sağ kenara yakın aşağı çek; liste zıplamamalı (üstteki öğe aynı kalmalı,
# balon görünüp geri çekilmeli), kullanıcının gerçek cihazda gösterdiği hata tam da buydu.
restart; tap "Projeler"; sleep 1; tap "Projeler"; sleep 3; shot t0-uzun-liste
python3 - <<'PY'
import subprocess
size = subprocess.run(['adb', 'shell', 'wm', 'size'], capture_output=True, text=True).stdout
print(size)
w, h = map(int, size.strip().split()[-1].split('x'))
with open('/tmp/screen.txt', 'w') as f:
    f.write(f"{w} {h}")
PY
cat /tmp/screen.txt
read W H < /tmp/screen.txt
RX=$((W * 95 / 100))
TOPY=$((H * 25 / 100))
BOTY=$((H * 75 / 100))
# sağ panelde aşağı kaydır (tutamaç görünür hale gelsin), sonra hemen en başa dön
adb shell input swipe $RX $BOTY $RX $TOPY 300; sleep 1; shot t1-kaydirildi
adb shell input swipe $RX $TOPY $RX $BOTY 150; shot t2-basa-donuldu
# tutamaç hâlâ görünürken (1.5sn içinde), en üstten sağ kenara yakın aşağı çek (pull-to-refresh denemesi)
adb shell input swipe $RX $TOPY $RX $BOTY 700; sleep 1; shot t3-cekerken
sleep 2; shot t4-cektikten-sonra

# Gerçek .mtp eklentileri (zip içinde iki adet): toplu kurulum ve çeviri listesinde görünme
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; shot r1-eklenti-bos
tap "Eklenti yükle"; sleep 1; tap "Download/"; tap "Download"; sleep 2; tap "test-eklentiler.zip"; sleep 1; shot r2-onay
tap "Yükle"; sleep 45; shot r3-kurulum-sonucu
back; sleep 1; shot r4-kurulu-liste
restart; tap "Download/"; tap "Download"; sleep 2; tap "K.java"; sleep 3
python3 .github/tap.py "#1" uzun; sleep 1; shot r5-secili; tap "Çevir"; sleep 2; shot r6-cevirmen-listesi

# Daha önce gerçek cihazda derleme hatası veren eklentiler (Baidu Translator API, Fanjian 繁简互转):
# ConfigurationBuilder / inputType eklendikten sonra kurulmalı
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2
tap "Eklenti yükle"; sleep 1; tap "Download/"; tap "Download"; sleep 2; tap "test-eklentiler-hatali.zip"; sleep 1; shot u1-onay
tap "Yükle"; sleep 30; shot u2-kurulum-sonucu
back; sleep 1; shot u3-kurulu-liste

# Klasör karşılaştırma: sağ (aktif) paneli Download'a götür, sol kökte kalsın, karşılaştır
restart; tap "Download/"; tap "Download"; sleep 2
tap "Menü"; sleep 1; scrolldrawer
tap "Klasörleri Karşılaştır"; sleep 2; shot v1-karsilastirma

# Arama filtreleri: ad girmeden yalnızca uzantıya göre filtrele, sonra filtreyi adla kaydet
restart; tap "Seçenekler"; sleep 1; tap "Ara"; sleep 1; shot w1-dialog
python3 .github/tap.py "#2"; sleep 1; adb shell input text "txt"; sleep 1; shot w2-uzanti-girildi
tap "Ara"; sleep 2; shot w3-sonuc
back; tap "Seçenekler"; sleep 1; tap "Ara"; sleep 1
python3 .github/tap.py "#2"; sleep 1; adb shell input text "txt"; sleep 1
tap "FİLTREYİ KAYDET"; sleep 1; shot w4-kaydet-dialog
adb shell input text "TxtFiltre"; sleep 1; tap "Tamam"; sleep 1; shot w5-kaydedildi
back; tap "Seçenekler"; sleep 1; tap "Ara"; sleep 1; shot w6-chip-gorunuyor

# Premium'a Geç ekranı: deneme süresi aktifken "Doğrula ve Aktifleştir" butonu gerçekten görünüyor mu?
premium off; restart; tap "Menü"; sleep 1; tap "Premium'a Geç"; sleep 2; shot x1-giris-ekrani-ust
adb shell input swipe 540 1800 540 600 400; sleep 1; shot x2-giris-ekrani-asagi-kaydirilmis
python3 .github/tap.py "Doğrula ve Aktifleştir"; sleep 2; shot x3-dokunma-sonrasi
premium on

# Premium kilitleri: deneme süresini geçmişe çekip (bitmiş say) kilitli görünümü test et
premium off
restart; tap "Menü"; sleep 1; shot y1-kilitli-cekmece
scrolldrawer; shot y2-kilitli-pro-rozetleri
tap "SFTP istemcisi"; sleep 2; shot y3-premium-penceresi
back; back; tap "Seçenekler"; sleep 1; shot y4-kilitli-secenekler
back; restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 3; shot y5-kilitli-eklentiler
restart; tap "Menü"; sleep 1; tap "Premium'a Geç"; sleep 2; shot y6-hesap-kilitli
premium on; restart; tap "Menü"; sleep 1; shot y7-premium-cekmece
tap "Premium · Sonsuz"; sleep 2; shot y8-hesap-aktif
back; tap "Menü"; sleep 1

# Çekmece ⋮ menüsü: ağ grubu, ağ depolama alanı, yerel depolama, araçlar grubu (premium açık)
restart; tap "Menü"; sleep 1; tap "Çekmece seçenekleri"; sleep 1; shot z1-cekmece-menu
tap "Ağ grubu ekle"; sleep 1; adb shell input text "Ev"; sleep 1; tap "Tamam"; sleep 2; shot z2-grup-eklendi
tap "Çekmece seçenekleri"; sleep 1; tap "Ağ depolama alanı ekle"; sleep 1; shot z3-tur-secimi
tap "SFTP"; sleep 1; shot z4-sftp-formu
python3 .github/tap.py "#1"; adb shell input text "Test%sSunucu"; sleep 1
python3 .github/tap.py "#2"; adb shell input text "127.0.0.1"; sleep 1
python3 .github/tap.py "#4"; adb shell input text "deneme"; sleep 1
python3 .github/tap.py "#5"; adb shell input text "parola"; sleep 1
tap "Grup: Ağ  ▾"; sleep 1; tap "Ev"; sleep 1; shot z5-form-dolu
tap "Kaydet"; sleep 2; shot z6-cekmecede-baglanti
tap "Test Sunucu"; sleep 6; shot z7-otomatik-baglanti
back; tap "Menü"; sleep 1; tap "Çekmece seçenekleri"; sleep 1; tap "Araçlar grubunu yönet"; sleep 1; shot z8-araclar-grubu
tap "İptal"; sleep 1; tap "Çekmece seçenekleri"; sleep 1; tap "Yerel depolama ekle"; sleep 4; shot z9-klasor-secici; adb shell am force-stop com.google.android.documentsui; adb shell am force-stop com.android.documentsui; adb shell input keyevent KEYCODE_BACK; sleep 1

# DEX/smali editörü: SMALI'den JAVA'ya (JADX) ve metot akış diyagramı (premium açık)
restart; tap "Download/"; tap "Download"; sleep 2; tap "Deneme.smali"; sleep 4; shot d1-smali
# uzun bas: yalnızca dokunulan sınıf seçilmeli, seçim çubuğunda » (Takip) simgesi
adb shell input swipe 620 796 620 796 900; sleep 2; shot d1b-uzun-bas-secim
tap "»"; sleep 2; shot d1c-takip-sonuc; back; sleep 1
tap "Seçenekler"; sleep 1; shot d2-secenekler; tap "SMALI'den JAVA'ya"; sleep 2; shot d3-java-secim
tap "Tüm sınıf"; sleep 15; shot d4-java-sonuc
back; sleep 1; tap "Seçenekler"; sleep 1; tap "Akış diyagramı"; sleep 2; shot d5-metot-secimi
tap "topla(I)I"; sleep 10; shot d6-akis-diyagrami
back; sleep 1; tap "Seçenekler"; sleep 1; tap "Talimat sorgusu"; sleep 2; shot d7-kucuk-talimatlar
adb shell input swipe 540 1700 540 500 300; sleep 1; shot d8-talimatlar-kaydirma
tap "Ara"; sleep 1; adb shell input text "if-"; sleep 2; shot d9-talimat-arama; back; back; sleep 1
# İşlev çubuğu: MT .json içe al, grup değişir, düğmeler çalışır
restart; tap "Download/"; tap "Download"; sleep 2; tap "Deneme.smali"; sleep 4; shot e1-islev-cubugu
tap "İşlev çubuğu grupları"; sleep 1; shot e2-grup-secimi; tap "İşlev çubuğunu düzenle"; sleep 2; shot e3-duzenle
tap "Seçenekler"; sleep 1; tap "İçe al"; sleep 4; shot e4-dosya-secici
tap "smngn.islevcubugu.json"; sleep 3; shot e5-ice-alindi
tap "True"; sleep 2; shot e6-dugme-duzenle; tap "İptal"; sleep 1
back; sleep 2; shot e7-editorde-yeni-grup
tap "v0"; sleep 1; tap "r-v"; sleep 1; shot e8-dugmeler-calisti
# çekmece: çubuğu yukarı çek → gruplar ve ızgara; aşağı çek → kapanır
adb shell input swipe 540 2010 540 1500 300; sleep 2; shot e9-cekmece-acik
adb shell input swipe 540 1700 540 2050 300; sleep 2; shot e10-cekmece-kapali

# Renk seçici: iki mod arasında seçim; büyüteçli seçici (ScreenColorPicker uyarlaması)
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
restart; tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; shot c0-cekmece-araclar
tap "Renk seçici"; sleep 2; shot c1-renk-secici-secim
tap "Büyüteçli renk seçici"; sleep 1; tap "Başlat"; sleep 4; shot c2-ekran-paylasimi
tap "Start now"; sleep 1; tap "Şimdi başlat"; sleep 5; shot c3-buyutec
adb shell am start -a android.settings.SETTINGS; sleep 4; shot c4-buyutec-ayarlar-uzerinde
adb shell am stopservice -n $P/.LensPickerService; sleep 2
# Geçerli etkinlik: erişilebilirlik hizmetini aç, kayan pencere, geçmiş
# önce uygulama açılır, sonra hizmet açılır (force-stop hizmeti öldürür)
restart; adb shell settings put secure enabled_accessibility_services $P/.InspectorService; adb shell settings put secure accessibility_enabled 1; sleep 6
adb shell dumpsys accessibility | grep -i "InspectorService" | head -3
tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1
tap "Geçerli etkinlik"; sleep 2; shot a1-gecerli-etkinlik
tap "Kayan pencereyi aç"; sleep 2; shot a2-pencere-acik
adb shell am start -a android.settings.SETTINGS; sleep 4; shot a3-ayarlar-etkinligi
adb shell am start -a android.settings.WIFI_SETTINGS; sleep 4; shot a4-wifi-etkinligi
adb shell am start -W -n $P/.CurrentActivityActivity; sleep 3; shot a5-gecmis
tap "Settings"; sleep 2; shot a6-gecmis-menu; back
# Düzen inceleyici: yüzen düğme uzun basınca kapanmalı
adb shell am start -W -n $P/.MainActivity; sleep 3; tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1
tap "Düzen inceleyici"; sleep 3; adb shell input keyevent 3; sleep 2; shot i1-inceleyici-dugme
adb shell input swipe 93 510 93 510 1300; sleep 2; shot i2-dugme-kapandi

# Karşılaştırma: iki dosya seç → uzun bas → Metni / Hex / Dex karşılaştır, Araçlar
restart; tap "Karsi/"; tap "Karsi"; sleep 2; shot k0-klasor
python3 .github/tap.py "eski.txt" swipe; sleep 1; tap "yeni.txt"; sleep 1; python3 .github/tap.py "yeni.txt" long; sleep 2; shot k1-iki-dosya-menu
tap "Metni karşılaştır"; sleep 2; shot k2-eski-yeni-takas; tap "Takas"; sleep 1; shot k3-takas-sonra; tap "Takas"; sleep 1; tap "Tamam"; sleep 4; shot k4-metin-farki
back; sleep 1; python3 .github/tap.py "yeni.txt" long; sleep 2; tap "Hex karşılaştır…"; sleep 2; tap "Tamam"; sleep 4; shot k5-hex-farki
back; sleep 1; python3 .github/tap.py "yeni.txt" long; sleep 2; tap "Araçlar"; sleep 2; shot k6-araclar
back; sleep 1; tap "eski.txt"; tap "yeni.txt"; sleep 1
python3 .github/tap.py "classes.dex" swipe; sleep 1; tap "classes2.dex"; sleep 1; python3 .github/tap.py "classes2.dex" long; sleep 2; shot k7-iki-dex-menu
tap "Dex karşılaştır"; sleep 2; shot k8-dex-secenekleri; tap "Tamam"; sleep 40; shot k9-dex-sonuc
tap "Eklendi (" ; sleep 1; shot k10-dex-eklenenler
back; sleep 1
# Yama yöneticisi
restart; tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; tap "Yama yöneticisi"; sleep 2; shot y9-yama-yoneticisi
# HTML: dokununca Önizle / Düzenle / Tarayıcı seçimi
restart; tap "Karsi/"; tap "Karsi"; sleep 2; tap "sayfa.html"; sleep 2; shot h5-html-secim
tap "Önizle"; sleep 4; shot h6-html-onizleme; back; sleep 1
# Hazır Regexler: kütüphane ekranı ve editördeki kitap düğmesi
restart; tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; tap "Hazır Regexler"; sleep 2; shot r1-regex-kutuphane
tap "Reklam metotlarını boşalt"; sleep 1; tap "Ayrıntılar"; sleep 1; shot r2-regex-ayrinti; tap "Kapat"; sleep 1
restart; tap "Download/"; tap "Download"; sleep 2; tap "Deneme.smali"; sleep 4; tap "Seçenekler"; sleep 1; tap "Ara"; sleep 1; tap "Hazır Regexler"; sleep 2; shot r3-bul-cubugu-kutuphane; tap "VPN"; sleep 1; shot r4-regex-kategori-acik
# Anahtar kelime tarama (DEX editörü ARA sekmesi)
restart; tap "Karsi/"; tap "Karsi"; sleep 2; tap "classes.dex"; sleep 2; tap "Dex Editör plus"; sleep 8; tap "ARA"; sleep 1; tap "Anahtar kelimeler"; sleep 8; shot s1-tarama; tap "Kapat"; sleep 1; tap "Eklenen sınıfları bul (dialog, toast…)"; sleep 8; shot s4-eklenen-siniflar
# Simge çıkar (drawer)
restart; tap "Menü"; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; adb shell input swipe 300 1900 300 500 400; sleep 1; tap "Simge çıkar"; sleep 4; shot s2-simge-liste
# Dosya oluştur: uzantı çipleri
restart; tap "Yeni"; sleep 2; shot s3-olustur-cipler
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
