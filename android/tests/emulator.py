"""UI smoke test on a dedicated, empty Android 15 emulator (Simplified Chinese).
Run from the repo root after installing DermAI-2.0.1-Standalone.apk. No external libraries.
Creates synthetic records. It does not clear app data or contact cloud providers.
"""
import os,re,subprocess as sp,sys,time,xml.etree.ElementTree as ET
from pathlib import Path
root=Path(__file__).resolve().parents[2]
adb=Path(os.environ.get('DERMAI_ADB',root/'runtime/android-sdk/platform-tools/adb.exe'))
serial=sys.argv[1] if len(sys.argv)>1 else 'emulator-5578'
assert re.fullmatch(r'emulator-[0-9]+',serial)
def shell(*args):
    return sp.check_output([str(adb),'-s',serial,'shell',*map(str,args)],timeout=20).decode('utf8').strip()
assert shell('getprop','ro.kernel.qemu')=='1'
pkg='cn.dermai.app'
count=0
def ui():
    shell('uiautomator','dump','/sdcard/dermai-check.xml')
    dom=ET.fromstring(shell('cat','/sdcard/dermai-check.xml'))
    return {v.attrib['text'] or v.attrib['content-desc']:v.attrib['bounds'] for v in dom.iter('node') if v.attrib['package']==pkg}
def expect(*labels):
    global count
    r=ui()
    for label in labels:
        if label not in r:raise AssertionError('not displayed: '+label)
        count+=1
        print('PASS',label,flush=True)
    return r
def tap(label,*more):
    r=expect(label,*more)
    x,y,u,v=map(int,re.findall('[0-9]+',r[label]))
    shell('input','tap',(x+u)//2,(y+v)//2)
    time.sleep(.36)
def start():
    shell('am','start','-W','-n',pkg+'/.MainActivity')
start()
tap('档案','今天，毛孩子怎么了？','相册选图','拍照','发送','语音输入','视频问诊','急症自查')
tap('问诊','0 次')
tap('频繁抓挠','局部掉毛','皮肤发红','皮屑结痂')
tap('狗狗','还需补充信息','猫咪')
tap('食欲下降','精神食欲正常')
tap('问诊小结','建议今天就诊','查找附近宠物医院')
tap('关闭','主人描述','初筛建议')
tap('急症自查')
tap('突然虚脱','呼吸困难','出血不止')
tap('查找附近宠物医院','立即急诊')
tap('档案','建议立即前往宠物急诊','用地图找 24 小时急诊','手动选择地点')
expect('1 次','立即急诊  ·  4 轮')
time.sleep(.4)
shell('am','force-stop',pkg)
start()
tap('档案')
tap('频繁抓挠','立即急诊  ·  4 轮')
tap('新建问诊','立即急诊')
tap('设置','今天，毛孩子怎么了？')
expect('本机 AI 引擎','支持离线','运行离线自检','Qwen3.5 · 0.8B','CLIP · ViT-B/32','Zipformer + MeloTTS')
print('PASS',count,'UI checks')
