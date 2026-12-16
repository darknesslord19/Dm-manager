"""CI yardımcısı: uygulamanın tercihler dosyasında premium'u açar ya da kapatır.

Otomatik deneme süresi kaldırıldığı için emülatördeki testler, premium özellikleri
deneyebilmek için premium'u kendisi açmalı. Lisans anahtarı yazılmaz; böylece
uygulamanın açılıştaki lisans kontrolü (yalnızca kayıtlı anahtar varsa çalışır)
test sırasında GitHub'a gidip premium'u kapatmaz.

Kullanım: python3 premium.py on|off <dm.xml>
"""
import sys
import time
import xml.etree.ElementTree as ET

mode, path = sys.argv[1], sys.argv[2]
try:
    root = ET.parse(path).getroot()
    if root.tag != "map":
        raise ValueError
except Exception:
    root = ET.Element("map")

KEYS = {"premiumActive", "premiumLastOk", "premiumPlan", "premiumBitis", "premiumReason", "premiumSure", "lisansAnahtari"}
for el in list(root):
    if el.get("name") in KEYS:
        root.remove(el)

ET.SubElement(root, "boolean", name="premiumActive", value="true" if mode == "on" else "false")
if mode == "on":
    ET.SubElement(root, "long", name="premiumLastOk", value=str(int(time.time() * 1000)))
    ET.SubElement(root, "long", name="premiumBitis", value="0")
    ET.SubElement(root, "string", name="premiumPlan").text = "owner"

with open(path, "wb") as f:
    f.write(b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n")
    f.write(ET.tostring(root, encoding="utf-8"))
print("premium", mode)
