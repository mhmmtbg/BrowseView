"""TV emülatöründe gerçek sitelerin yüklenme süresini "Hızlı yükleme" açık ve kapalıyken ölçer. Kullanım: speed.py tv çıktı_klasörü"""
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
    for _ in range(2):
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

SITES=['https://www.ntv.com.tr/','https://www.hurriyet.com.tr/','https://www.sozcu.com.tr/','https://onedio.com/','https://www.imdb.com/title/tt0111161/','https://www.milliyet.com.tr/']
log=[]; subprocess.run(['adb','root'],capture_output=True); time.sleep(4)
start(wait=60); shot('00')  # filtre listeleri insin
def ac(on):
    sh(f'am force-stop {PKG}'); start(wait=5); tap('Menü'); tap('Ayarlar',2); tap('Kumanda ve bellek',1.5)
    tap('Hızlı yükleme',1.5); shot('ayar_'+on); key('BACK','BACK')
def olc(ad,ilk):
    for u in SITES:
        # Her ölçüm temiz önbellekle ve ana ekrandan başlar
        sh(f'am force-stop {PKG}'); sh(f'rm -rf /data/data/{PKG}/cache/WebView "/data/data/{PKG}/app_webview/Default/Service Worker"')
        start(wait=9); sh('logcat -c'); start(u,14); r=sh('logcat -d -s BrowseView:I')
        for l in re.findall(r'yukleme: (.*)',r) or ['bitmedi']: log.append(f'{ad:7} {u[8:30]:22} {l}')
        if ilk: shot(ad+"_"+"".join(c for c in u[8:22] if c.isalnum()))
for i in range(2):
    olc('acik',i==0); ac(f'kapat{i}'); olc('kapali',i==0); ac(f'ac{i}')
open(f'{out}/hiz.txt','w').write('\n'.join(log)+'\nHATA '+str(fails)); print('\n'.join(log))
