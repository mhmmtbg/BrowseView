"""Emülatörde uygulamayı gezer, her adımda ekran görüntüsü alır. Kullanım: run.py tv|phone|tablet çıktı_klasörü"""
import subprocess,sys,time,re,os,html
mode,out=sys.argv[1],sys.argv[2]; os.makedirs(out,exist_ok=True)
PKG='com.mhmmtbg.browseview'; U='http://10.0.2.2:8000/'; fails=[]
def sh(c,t=60):
    try: return subprocess.run(['adb','shell',c],capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def key(*k):
    for x in k: sh(f'input keyevent {x}'); time.sleep(.35)
def shot(n):
    d=subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True,timeout=60).stdout
    open(f'{out}/{n}.png','wb').write(d); print('shot',n)
def nodes():
    for _ in range(3):
        sh('uiautomator dump /sdcard/u.xml',40); x=sh('cat /sdcard/u.xml')
        r=[]
        for m in re.finditer(r'<node [^>]*>',x):
            a=dict(re.findall(r'([\w-]+)="([^"]*)"',m.group())); b=list(map(int,re.findall(r'\d+',a.get('bounds','0,0,0,0'))))
            r.append((html.unescape(a.get('text','')),html.unescape(a.get('content-desc','')),b,a.get('focused')))
        if r: return r
        time.sleep(1)
    return []
def find(t):
    for tx,cd,b,_ in nodes():
        if t==tx or t==cd: return ((b[0]+b[2])//2,(b[1]+b[3])//2)
    for tx,cd,b,_ in nodes():
        if t in tx or t in cd: return ((b[0]+b[2])//2,(b[1]+b[3])//2)
def tap(t,w=1.5):
    p=find(t)
    if not p: fails.append('bulunamadı: '+t); print('MISSING',t); return False
    sh(f'input tap {p[0]} {p[1]}'); time.sleep(w); return True
def expect(t,why=''):
    ok=find(t) is not None; print('EXPECT',t,ok)
    if not ok: fails.append(f'beklenen yok: {t} {why}')
def start(url=None,wait=6):
    sh(f'am start -n {PKG}/.MainActivity'+(f' -a android.intent.action.VIEW -d {url}' if url else '')); time.sleep(wait)
def focused(why):
    f=[(t or c,b) for t,c,b,x in nodes() if x=='true']; print('FOCUS',why,f)
def alive():
    if not sh(f'pidof {PKG}').strip(): fails.append('uygulama çalışmıyor')
sh('settings put global hide_error_dialogs 1'); sh('settings put secure immersive_mode_confirmations confirmed'); sh('settings put global window_animation_scale 0')
if mode=='phone': sh('cmd uimode night yes'); sh('settings put secure show_ime_with_hard_keyboard 1')
sh('logcat -c'); start(wait=10); shot('01_ana'); expect('Son gezilenler','0.1.10 geçmişi korunmadı')
if '0.1.9999' not in sh(f'dumpsys package {PKG} | grep versionName'): fails.append('güncelleme kurulmadı')
if mode=='tv':
    key('DPAD_DOWN','DPAD_DOWN','DPAD_RIGHT'); shot('01b_odak'); focused('ana ekran')
start(U,9); shot('02_sayfa')
if mode=='tv':
    key('MENU'); time.sleep(1); shot('03_cubuk'); expect('Oynatıcıda aç','video yakalanmadı')
    tap('Menü'); shot('04_menu'); key('DPAD_DOWN','DPAD_DOWN'); shot('05_menu_odak'); focused('menü'); key('DPAD_LEFT','DPAD_LEFT','DPAD_LEFT'); focused('menüden kaçmamalı'); key('BACK')
    if find('Yenile'): key('BACK')
    sh('input keyevent '+' '.join(['21']*62+['19']*30),120); time.sleep(1.5); shot('06_imlec')
    sh('input keyevent --longpress 23'); time.sleep(2); shot('06b_uzun_ok'); expect('Yeni sekmede aç','OK uzun basma')
    if find('Yeni sekmede aç'): key('BACK')
else:
    shot('03_cubuk'); tap('Menü'); shot('04_menu'); key('BACK')
    p=find('İkinci sayfa bağlantısı')
    if p: sh(f'input swipe {p[0]} {p[1]} {p[0]} {p[1]} 900'); time.sleep(1.5); shot('05_baglanti_menusu'); expect('Yeni sekmede aç'); key('BACK')
    else: fails.append('bağlantı bulunamadı')
    sh('input swipe 500 1500 500 700 250'); time.sleep(1); shot('06_kaydirinca')
    sh('input swipe 500 700 500 1500 250'); time.sleep(1)
if mode=='tv': key('MENU'); time.sleep(1)
if tap('Oynatıcıda aç',2):
    if find('Bulunan videolar'): key('DPAD_CENTER') if mode=='tv' else tap('HLS')
    time.sleep(7)
    if mode!='tv':
        w=sh('wm size').split()[-1].split('x'); sh(f'input tap {int(w[0])//2} {int(w[1])//3}'); time.sleep(.6)
    else: key('DPAD_UP')
    shot('07_oynatici'); focused('oynatıcı') if mode=='tv' else None
    key('DPAD_RIGHT') if mode=='tv' else None
    if mode!='tv':
        key('127'); sh(f'input tap {int(w[0])//2} {int(w[1])//3}'); time.sleep(4)
        if not find('Ekranı çevir'): sh(f'input tap {int(w[0])//2} {int(w[1])//3}'); time.sleep(1)
        tap('Ekranı çevir',4); shot('08_oynatici_yatay'); key('126')
    if False:
        tap('Ekranı çevir',3); w=[int(x) for x in sh('wm size').split()[-1].split('x')]
        sh(f'input tap {max(w)//2} {min(w)//3}'); time.sleep(.6); shot('08_oynatici_yatay')
    time.sleep(22)
    key('BACK'); time.sleep(2.5)
    if 'PlayerActivity' in sh('dumpsys activity activities | grep -E "ResumedActivity"'): fails.append('oynatıcı tek Geri ile kapanmadı'); key('BACK'); time.sleep(1.5)
    shot('09_donus')
start(U+'ikinci.html',7); shot('10_yonlendirme')
start('http://yok.browseview.invalid/',6); shot('11_hata'); expect('Yeniden dene','hata sayfası')
tap('Ana ekran',2); shot('12_ana_dolu'); expect('İzlemeye devam et','konum kaydedilmedi')
tap('Ara veya adres yaz',3); sh('input text hava'); time.sleep(3); shot('13_arama'); key('BACK','BACK') 
if find('Vazgeç'): key('BACK')
if not find('Siteler'): start(wait=2)
tap('sekme') if False else None
tap('Menü'); tap('Ayarlar',2); shot('14_ayarlar')
if mode=='tv': key('DPAD_DOWN','DPAD_DOWN','DPAD_CENTER','DPAD_RIGHT'); shot('14b_ayar_odak'); focused('ayarlar')
if mode=='phone': tap('Video ve oynatıcı')
else: tap('Video ve oynatıcı')
tap('Video bulununca'); shot('15_ayar_secenek'); key('BACK')
if find('Reklam engelleme'): key('BACK')
tap('Menü'); tap('Geçmiş',2); shot('16_gecmis'); key('BACK')
start(U,6)
if mode=='tv': key('MENU'); time.sleep(1)
ns=[(b,tx) for tx,cd,b,_ in nodes() if re.fullmatch(r'\d+',tx)]
if ns:
    b=ns[-1][0]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); shot('17_sekmeler'); key('BACK')
# Sayfa işleyicisi bellek için öldürülürse uygulama ayakta kalmalı
start(U,5); pid=sh(f'pidof {PKG}').strip()
sh('su 0 pkill -9 -f sandboxed_process'); subprocess.run(['adb','root'],capture_output=True); time.sleep(3); sh('pkill -9 -f sandboxed_process'); time.sleep(6)
shot('18_isleyici_oldu')
if sh(f'pidof {PKG}').strip()!=pid: fails.append('işleyici ölünce uygulama kapandı')
# Süreç ölümü: sekmeler geri gelmeli
key('HOME'); time.sleep(2); sh(f'am kill {PKG}'); time.sleep(2); start(wait=8); shot('19_geri_yukleme'); alive()
sh('cmd uimode night '+('no' if mode=='phone' else 'yes')); time.sleep(2)
if mode!='tv': start(wait=3); key('BACK') ; shot('20_acik_tema')
g=sh(f'dumpsys gfxinfo {PKG} | head -25'); m=sh(f'dumpsys meminfo {PKG} | grep -E "TOTAL|Graphics|Java Heap|Native Heap"')
lc=subprocess.run(['adb','logcat','-d','-v','time'],capture_output=True,text=True,errors='replace').stdout
crash='\n'.join(l for l in lc.splitlines() if 'AndroidRuntime' in l or 'FATAL' in l or 'ANR in com.mhmmtbg' in l)
if 'FATAL' in crash and PKG in crash: fails.append('ÇÖKME')
open(f'{out}/rapor.txt','w').write('BASARISIZ:\n'+'\n'.join(fails)+'\n\n'+g+'\n'+m+'\n\n'+crash[:12000]+'\n\n'+'\n'.join(l for l in lc.splitlines() if 'browseview' in l.lower())[-6000:])
print('FAILS',fails)
