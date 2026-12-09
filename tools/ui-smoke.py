"""Exercise the installed UI prototype on an Actions emulator and save real screenshots."""
import re
import subprocess
import time
from pathlib import Path
import xml.etree.ElementTree as ET

out = Path('ui-check'); out.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)])
def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/window.xml')
    return list(ET.fromstring(adb('exec-out', 'cat', '/sdcard/window.xml')).iter('node'))
def find(text):
    return next(n for n in nodes() if n.get('text') == text)
def point(n):
    x1,y1,x2,y2 = map(int, re.findall(r'\d+', n.get('bounds')))
    return (x1+x2)//2, (y1+y2)//2
def tap(text):
    adb('shell','input','tap',*point(find(text))); time.sleep(.6)
def screenshot(name):
    (out / f'{name}.png').write_bytes(adb('exec-out','screencap','-p'))
    (out / f'{name}.xml').write_bytes(adb('exec-out','cat','/sdcard/window.xml'))
def assert_text(text): find(text)

adb('shell','am','start','-W','-n','com.iqonli.ezbpm/.MainActivity')
time.sleep(2)
assert_text('TAP'); screenshot('01-tap')
tap('TAP'); assert_text('已点击 1 次 · 测速算法待接入')
tap('Normal'); assert_text('Swing')
tap('重置'); assert_text('跟随节奏，点击任意空白处')
tap('鼓机'); assert_text('卡片序列  /  4'); screenshot('02-drum')
assert_text('= 181.62 ms')
tap('AWAIT'); assert_text('BLOCK')
tap('热渲染'); tap('Play loop')
assert_text('播放状态演示 · 暂停后可编辑')
assert find('AWAIT').get('enabled') == 'false'
screenshot('03-locked')
tap('暂停'); assert find('AWAIT').get('enabled') == 'true'
# Swipe the first header, check that the model/list agree after removal.
x,y = point(find('PLAY'))
adb('shell','input','swipe',x,y, x+500,y, 450); time.sleep(1)
assert_text('卡片序列  /  3')
# Add only at the bottom.
n = next(n for n in nodes() if n.get('content-desc') == '在底部添加卡片')
adb('shell','input','tap',*point(n)); time.sleep(.5)
tap('WAIT · 等待'); assert_text('卡片序列  /  4')
# Recreate through orientation change; the modified card count survives.
adb('shell','settings','put','system','accelerometer_rotation','0')
adb('shell','settings','put','system','user_rotation','1'); time.sleep(2)
assert_text('卡片序列  /  4'); screenshot('04-landscape')
adb('shell','settings','put','system','user_rotation','0'); time.sleep(2)
assert_text('卡片序列  /  4')
screenshot('05-edited')
(out / 'result.txt').write_text('PASS: tabs, tap feedback, mode buttons, duration, playback edit lock, swipe delete, append, recreation\n')
