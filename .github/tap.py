"""Ekranda verilen metne/etikete sahip öğeye dokunur."""
import re, subprocess, sys
import xml.etree.ElementTree as ET
want, long = sys.argv[1], len(sys.argv) > 2
subprocess.run(['adb', 'shell', 'uiautomator', 'dump', '/sdcard/ui.xml'], capture_output=True)
xml = subprocess.run(['adb', 'exec-out', 'cat', '/sdcard/ui.xml'], capture_output=True).stdout
nodes = list(ET.fromstring(xml).iter('node'))
# "#2": ekrandaki ikinci metin kutusu
if want.startswith('#'):
    nodes = [[n for n in nodes if n.get('class', '').endswith('EditText')][int(want[1:]) - 1]]
    want = nodes[0].get('text')
# düğme yazıları büyük harfe çevrilebildiği için ikinci turda harf durumuna bakılmaz
exact = [n for n in nodes if want in (n.get('text'), n.get('content-desc'))]
for n in exact or [n for n in nodes if (n.get('text') or '').upper() == want.upper()]:
    if True:
        x0, y0, x1, y1 = map(int, re.findall(r'\d+', n.get('bounds')))
        x, y = str((x0 + x1) // 2), str((y0 + y1) // 2)
        if long and sys.argv[2] == 'swipe':
            cmd = ['swipe', str(x0 + 20), y, str(x0 + 360), y, '250']
        else:
            cmd = ['swipe', x, y, x, y, '900'] if long else ['tap', x, y]
        subprocess.run(['adb', 'shell', 'input', *cmd])
        sys.exit(0)
print('bulunamadı:', want)
