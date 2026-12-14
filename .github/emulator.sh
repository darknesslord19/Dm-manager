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
# Deneme eklentisi (kütüphane jar'lı, ayar ekranlı)
mkdir -p ek/src/deneme ek/assets ek/libs lib/x
cat > lib/x/Ters.java <<'J'
package x; public class Ters { public static String cevir(String s){ return new StringBuilder(s).reverse().toString(); } }
J
javac --release 8 -d lib/out lib/x/Ters.java && (cd lib/out && zip -qr ../../ek/libs/ters.jar .)
cat > ek/manifest.json <<'J'
{
  // açıklama satırı
  pluginSdkVersion: 2,
  pluginID: "deneme.kodlayici",
  versionName: "v1",
  name: "{plugin_name}",
  description: "Metni ters çevirir ya da Base64 yapar",
  interfaces: [ "deneme.Motor" ],
  mainPreference: "deneme.Ayar"
}
J
printf 'plugin_name: Deneme Kodlayici\n' > ek/assets/String.mtl
cat > ek/src/deneme/Motor.java <<'J'
package deneme;
import android.support.annotation.NonNull;
import android.util.Base64;
import bin.mt.plugin.api.LocalString;
import bin.mt.plugin.api.translation.BaseTranslationEngine;
import java.io.IOException;
import java.util.*;
public class Motor extends BaseTranslationEngine {
    private LocalString s;
    @Override protected void init() { s = getContext().getAssetLocalString("String"); }
    @NonNull @Override public String name() { return s.get("plugin_name"); }
    @NonNull @Override public List<String> loadSourceLanguages() { return Arrays.asList("Ters", "Base64"); }
    @NonNull @Override public List<String> loadTargetLanguages(String k) { return Collections.singletonList("Encode"); }
    @NonNull @Override public String translate(String t, String a, String b) throws IOException {
        return a.equals("Ters") ? x.Ters.cevir(t) : Base64.encodeToString(t.getBytes("UTF-8"), Base64.NO_WRAP);
    }
}
J
cat > ek/src/deneme/Ayar.java <<'J'
package deneme;
import bin.mt.plugin.api.MTPluginContext;
import bin.mt.plugin.api.preference.PluginPreference;
public class Ayar implements PluginPreference {
    @Override public void onBuild(MTPluginContext c, Builder b) {
        b.setLocalString(c.getLocalString());
        b.addHeader("Ayarlar");
        b.addInput("Anahtar", "anahtar").defaultValue("abc");
        b.addSwitch("Büyük harf", "buyuk").defaultValue(true);
        b.addList("Biçim", "bicim").defaultValue("a").addItem("Birinci", "a").addItem("İkinci", "b");
    }
}
J
(cd ek && zip -qr ../deneme.mtp .)
adb push deneme.mtp /sdcard/Download/deneme.mtp
adb shell 'printf "\"merhaba\"\n" > /sdcard/Download/m.txt'
restart; tap "Download/"; tap "Download"; tap "deneme.mtp"; shot p1-uyari; tap "Yükle"; sleep 25; shot p2-yuklendi
restart; tap "Menü"; tap "Eklenti Yöneticisi"; sleep 2; shot p3-yonetici; tap "Deneme Kodlayici  v1"; tap "Ayarlar"; sleep 2; shot p4-ayarlar
restart; tap "Download/"; tap "Download"; tap "m.txt"; sleep 3; tap "Seçenekler"; tap "Çevir"; sleep 6; shot p5-pencere
tap "Sağlayıcı"; sleep 1; shot p6-liste; tap "Deneme Kodlayici"; sleep 4; shot p7-sonuc; tap "Daha fazla"; sleep 1; shot p8-menu; tap "Orijinali değiştirin"; sleep 1; shot p9-degisti
restart; tap "Menü"; tap "Tema"; sleep 4; shot d1-gece; tap "Menü"; sleep 1; shot d2-gece
restart; tap "Menü"; tap "DM Manager"; sleep 1; shot a0-hakkinda
# Küçük deneme dex'i: a.A sınıfı a.B'yi kullanır
mkdir -p kd/src/a kd/out
printf 'package a; public class A { public String f(){ return new B().g(); } }\n' > kd/src/a/A.java
printf 'package a; public class B { public String g(){ return "merhaba"; } }\n' > kd/src/a/B.java
BT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)
javac --release 8 -d kd/out kd/src/a/*.java && $BT/d8 --min-api 26 --output kd kd/out/a/*.class
adb push kd/classes.dex /sdcard/Download/kucuk.dex
printf '.class public La/Ice;\n.super Ljava/lang/Object;\n' > Ice.smali
adb shell mkdir -p /sdcard/Ice && adb push Ice.smali /sdcard/Ice/Ice.smali
restart; tap "Download/"; tap "Download"; tap "kucuk.dex"; sleep 4; tap "Dex Editör"; sleep 3
tap "a"; python3 .github/tap.py "a" long; tap "Ekle"; sleep 1; tap "#2"; adb shell input text Cccc; tap "Tamam"; sleep 4
python3 .github/tap.py "Cccc  •" long; tap "Sil"; sleep 1; shot e1-silsor; tap "Sil"; sleep 4; shot e2-silindi
adb logcat -d > log.txt; grep -E "AndroidRuntime|dmmanager.*(Error|Exception)|dalvik.*Verif" log.txt | head -60 > shots/log.txt
adb logcat -d -b crash > shots/cokme.txt
