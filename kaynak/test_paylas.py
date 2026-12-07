# Klasör paylaşma / içe alma / yedek / bağlantıdan indirme testi. Depo kökünden: python3 kaynak/test_paylas.py
# A) Android'siz (tarayıcı): yedek indir → klasörü sil → dosyadan içe al
# B) Sahte Android API 2: klasörü paylaş → paylaşılan paket olarak geri gelsin → "yenisiyle değiştir"; ses paylaşımı; bağlantı
import asyncio,base64,json
from playwright.async_api import async_playwright
WAV=base64.b64encode(open('/tmp/kapi.wav','rb').read()).decode()
NATIVE="""window.__out={};window.__blobs={};window.__ka=[];window.__wav=Uint8Array.from(atob('%s'),c=>c.charCodeAt(0));
const b64=u=>{let s='';for(let i=0;i<u.length;i++)s+=String.fromCharCode(u[i]);return btoa(s)};
window.Android={_sh:[],_txt:'',api(){return 2},ready(){},version(){return '3'},cached(){return false},checkUpdate(){},pendingUpdate(){return ''},applyUpdate(){},resetApp(){},
 sharedCount(){return 0},sharedIds(){return JSON.stringify(this._sh)},sharedText(){return this._txt},clearShared(){this._sh.forEach(id=>delete __blobs[id]);this._sh=[];this._txt='';window.__cleared=(window.__cleared||0)+1},
 blobInfo(id){const b=__blobs[id];return b?JSON.stringify({name:b.name,mime:b.mime,size:b.data.length}):''},
 blobRead(id,off,len){const b=__blobs[id];if(!b)return 'ERR';return b64(b.data.subarray(off,off+len))},
 blobDrop(id){delete __blobs[id]},
 outBegin(n){const id='o'+Object.keys(__out).length;__out[id]={name:n,parts:[]};return id},
 outWrite(id,b){__out[id].parts.push(Uint8Array.from(atob(b),c=>c.charCodeAt(0)));return true},
 outShare(id){__out[id].shared=true;window.__lastOut=id;return true},
 outSaveAs(id){setTimeout(()=>__native({type:'saved',id,ok:true}),50);return true},
 httpStart(j){const r=JSON.parse(j),id='h'+Math.random();window.__lastUrl=r.url;setTimeout(()=>{__blobs[id]={name:'gok.wav',mime:'audio/wav',data:__wav};__native({type:'progress',id,done:10,total:100});__native({type:'http',id,ok:true,status:200,mime:'audio/wav',name:'gok.wav',size:__wav.length})},100);return id},
 vibrate(){},keepAlive(on){__ka.push(on)}};
window.__reshare=(name)=>{const o=__out[window.__lastOut],n=o.parts.reduce((a,p)=>a+p.length,0),u=new Uint8Array(n);let k=0;for(const p of o.parts){u.set(p,k);k+=p.length}
 __blobs.s1={name:name||o.name,mime:'application/octet-stream',data:u};Android._sh=['s1'];return n};""" % WAV
LIB="JSON.parse(localStorage.getItem('conduit-lib-v1')).folders.map(f=>[f.name,f.pads.map(p=>[p.name,p.bg,p.vol,p.duck,p.items.length])])"
async def setup(pg,errs):
    pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('console',lambda m:m.type=='error' and errs.append(m.text))
    html=open('uygulama/index.html').read()
    await pg.route('https://conduit.local/',lambda r:r.fulfill(body=html,content_type='text/html'))
    await pg.route('https://api.github.com/**',lambda r:r.abort())
async def build(pg):
    await pg.click('#newFolder');await pg.fill('#fName','Periferi');await pg.click('#fSave');await pg.wait_for_timeout(200)
    await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/uluma1.wav','/tmp/uluma2.wav']);await pg.click('[data-admode=one]');await pg.fill('#adBtn','Orman');await pg.click('#adGo');await pg.wait_for_timeout(400)
    await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/kapi.wav']);await pg.click('#adGo');await pg.wait_for_timeout(400)
    await pg.click('#editBtn');await pg.click('.pad .hit >> nth=0');await pg.click('[data-set=bg][data-v=true]')
    await pg.eval_on_selector('#edVol',"e=>{e.value=0.55;e.dispatchEvent(new Event('input',{bubbles:true}))}")
    await pg.click('[data-snd="0"]');await pg.wait_for_timeout(300)
    await pg.eval_on_selector('#sVol',"e=>{e.value=0.4;e.dispatchEvent(new Event('input',{bubbles:true}))}")
    await pg.click('#sBack');await pg.click('#edDone');await pg.click('#editBtn');await pg.click('#back')
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(args=['--autoplay-policy=no-user-gesture-required'])
        # ---------- A: tarayıcı ----------
        errs=[];ctx=await b.new_context(viewport={'width':400,'height':860},accept_downloads=True);pg=await ctx.new_page();await setup(pg,errs)
        await pg.goto('https://conduit.local/');await pg.evaluate('localStorage.clear()');await pg.reload();await pg.wait_for_timeout(700)
        await build(pg);print('A lib:',await pg.evaluate(LIB));sset0=await pg.evaluate("Object.values(JSON.parse(localStorage.getItem('conduit-sset')||'{}'))");print('A sset:',sset0)
        await pg.click('#setBox summary')
        async with pg.expect_download() as d: await pg.click('#bkShare')
        dl=await d.value;path='/tmp/yedek.conduit';await dl.save_as(path);print('A download:',dl.suggested_filename,open(path,'rb').read(8))
        # Periferi'yi sil
        await pg.evaluate('window.scrollTo(0,0)');await pg.wait_for_timeout(300);box=await pg.locator('.fold >> nth=1').bounding_box();await pg.mouse.move(box['x']+30,box['y']+30);await pg.mouse.down();await pg.wait_for_timeout(800);await pg.mouse.up()
        print('A folder sheet buttons:',await pg.locator('.sheet .foot button').all_text_contents())
        await pg.click('#fDel');await pg.click('#fDel');await pg.wait_for_timeout(200);print('A after delete:',await pg.locator('.fold b').all_text_contents())
        await pg.click('#setBox summary');await pg.set_input_files('#bkFile',path);await pg.wait_for_timeout(400)
        print('A import sheet:',await pg.text_content('.sheet h2'),await pg.locator('.sheet .pool li').all_text_contents(),await pg.locator('[data-impmode]').count())
        await pg.screenshot(path='/tmp/imp.png')
        await pg.click('[data-impmode=new]');await pg.click('#impGo');await pg.wait_for_timeout(800)
        print('A after import:',await pg.evaluate(LIB))
        print('A sset after:',await pg.evaluate("Object.values(JSON.parse(localStorage.getItem('conduit-sset')||'{}'))"))
        print('A folders:',await pg.locator('.fold b').all_text_contents())
        # içe alınan sesler çalıyor mu
        await pg.click('.fold >> nth=2');await pg.click('.pad .hit >> nth=1');await pg.wait_for_timeout(400);print('A playing:',await pg.locator('#now .nm').all_text_contents())
        # paket olmayan dosya
        await pg.click('#back');await pg.click('#setBox summary');await pg.set_input_files('#bkFile','/tmp/kapi.wav');await pg.wait_for_timeout(300);print('A non-bundle toast:',await pg.text_content('#toast'))
        print('A errors:',errs);await ctx.close()
        # ---------- B: sahte Android API 2 ----------
        errs=[];ctx=await b.new_context(viewport={'width':400,'height':860});pg=await ctx.new_page();await setup(pg,errs);await ctx.add_init_script(NATIVE)
        await pg.goto('https://conduit.local/');await pg.evaluate('localStorage.clear()');await pg.reload();await pg.wait_for_timeout(700)
        await build(pg)
        await pg.evaluate('window.scrollTo(0,0)');await pg.wait_for_timeout(300);box=await pg.locator('.fold >> nth=1').bounding_box();await pg.mouse.move(box['x']+30,box['y']+30);await pg.mouse.down();await pg.wait_for_timeout(800);await pg.mouse.up()
        print('B folder buttons:',await pg.locator('.sheet .foot button').all_text_contents())
        await pg.click('#fShare');await pg.wait_for_timeout(800);print('B out:',await pg.evaluate("Object.values(__out).map(o=>[o.name,o.shared,o.parts.reduce((a,p)=>a+p.length,0)])"),await pg.text_content('#toast'))
        # Butonu yeniden adlandır (yerel değişiklik), sonra paketi "paylaşılmış" gibi geri gönder → yenisiyle değiştir
        print('B reshare bytes:',await pg.evaluate("__reshare('Periferi.conduit')"))
        await pg.evaluate("window.__shared()");await pg.wait_for_timeout(500)
        print('B import sheet:',await pg.text_content('.sheet h2'),await pg.locator('[data-impmode]').all_text_contents())
        await pg.click('#impGo');await pg.wait_for_timeout(800)
        print('B after replace:',await pg.evaluate(LIB),'cleared:',await pg.evaluate('window.__cleared'))
        print('B idb keys:',await pg.evaluate("new Promise(r=>{const q=indexedDB.open('conduit-ses',1);q.onsuccess=()=>{const t=q.result.transaction('f').objectStore('f').getAllKeys();t.onsuccess=()=>r(t.result.length)}})"))
        # ses paylaşımı (yeni API)
        await pg.evaluate("__blobs.s2={name:'PTT-WA0001.opus',mime:'audio/ogg',data:__wav};Android._sh=['s2'];window.__shared()");await pg.wait_for_timeout(500)
        print('B audio share sheet:',await pg.text_content('.sheet h2'),await pg.locator('.sheet .pool li span').all_text_contents())
        # bağlantıdan indir
        await pg.fill('#adUrl','https://ornek.com/gok.wav');await pg.click('#adUrlGo');await pg.wait_for_timeout(600)
        print('B after link:',await pg.locator('.sheet .pool li span').all_text_contents(),await pg.evaluate('window.__lastUrl'))
        await pg.fill('#adUrl','https://www.youtube.com/watch?v=x');await pg.click('#adUrlGo');await pg.wait_for_timeout(200);print('B yt toast:',await pg.text_content('#toast'))
        await pg.click('#adGo');await pg.wait_for_timeout(500);print('B pads now:',await pg.locator('.pad b').all_text_contents())
        # paylaşılan metin (bağlantı)
        await pg.evaluate("Android._txt='şuna bak https://ornek.com/a.wav';window.__shared()");await pg.wait_for_timeout(600);print('B text share sheet:',await pg.text_content('.sheet h2'),await pg.locator('.sheet .pool li span').all_text_contents())
        await pg.click('#adCancel')
        # çalarken keepAlive
        await pg.click('.pad .hit >> nth=0');await pg.wait_for_timeout(300);await pg.click('#stopAll');await pg.click('#stopAll');await pg.wait_for_timeout(400);print('B keepAlive calls:',await pg.evaluate('__ka'))
        # ayarlarda yedek kaydet
        await pg.click('#back');await pg.click('#setBox summary');print('B settings has:',await pg.locator('#bkShare,#bkSave,#bkFile').count(),await pg.locator('[data-g-bgPlay]').count())
        await pg.click('#bkSave');await pg.wait_for_timeout(800);print('B save toast:',await pg.text_content('#toast'))
        print('B errors:',errs);await ctx.close()
        await b.close()
asyncio.run(main())
