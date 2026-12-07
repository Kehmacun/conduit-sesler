# Arka plan (ambiyans) butonu testi. Depo kökünden çalıştır: python3 kaynak/test_ambiyans.py
import asyncio
from playwright.async_api import async_playwright
BRIDGE="window.Android={ready(){},version(){return '3.0'},cached(){return false},checkUpdate(){},applyUpdate(){},resetApp(){},sharedCount(){return 0},sharedName(){return ''},sharedMime(){return ''},sharedData(){return ''},clearShared(){}};"
J="()=>window.__voices()"
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(args=['--autoplay-policy=no-user-gesture-required']);pg=await b.new_page(viewport={'width':400,'height':860})
        errs=[];pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('console',lambda m:m.type=='error' and errs.append(m.text))
        html=open('uygulama/index.html').read()
        await pg.route('https://conduit.local/',lambda r:r.fulfill(body=html,content_type='text/html'))
        await pg.route('https://api.github.com/**',lambda r:r.abort())
        await pg.add_init_script(BRIDGE)
        await pg.goto('https://conduit.local/');await pg.evaluate("localStorage.clear()");await pg.reload();await pg.wait_for_timeout(800)
        await pg.click('#newFolder');await pg.fill('#fName','Sahne');await pg.click('#fSave');await pg.wait_for_timeout(200)
        await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/uluma1.wav','/tmp/uluma2.wav']);await pg.click('[data-admode=one]');await pg.fill('#adBtn','Orman');await pg.click('#adGo');await pg.wait_for_timeout(400)
        await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/kapi.wav']);await pg.click('#adGo');await pg.wait_for_timeout(400)
        # Orman -> ambiyans
        await pg.click('#editBtn');await pg.click('.pad .hit >> nth=0')
        await pg.click('[data-set=bg][data-v=true]');await pg.wait_for_timeout(100)
        await pg.eval_on_selector('#edDuck',"e=>{e.value=0.5;e.dispatchEvent(new Event('input',{bubbles:true}))}")
        await pg.click('[data-set=bgNext][data-v=true]')
        await pg.screenshot(path='/tmp/amb_ed.png',full_page=False)
        await pg.click('#edDone');await pg.click('#editBtn')
        print('meta:',await pg.locator('.pad small').all_text_contents())
        # kapi solo yap
        await pg.click('#editBtn');await pg.click('.pad .hit >> nth=1');await pg.click('[data-set=solo][data-v=true]');await pg.click('#edDone');await pg.click('#editBtn')
        await pg.click('.pad .hit >> nth=0');await pg.wait_for_timeout(500);print('amb only:',await pg.evaluate(J))
        await pg.click('.pad .hit >> nth=1');await pg.wait_for_timeout(700);print('with fx (solo):',await pg.evaluate(J))
        await pg.screenshot(path='/tmp/amb_play.png')
        await pg.click('#stopAll');await pg.wait_for_timeout(300);print('after stop1:',await pg.evaluate(J),await pg.text_content('#toast'))
        await pg.click('#back');await pg.wait_for_timeout(200);print('home now bar:',await pg.locator('#now h4').all_text_contents(),await pg.locator('#now .nm').all_text_contents())
        await pg.eval_on_selector('[data-bgv]',"e=>{e.value=0.4;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))}")
        print('vol saved:',await pg.evaluate("JSON.parse(localStorage.getItem('conduit-lib-v1')).folders.find(f=>f.name==='Sahne').pads[0].vol"),await pg.locator('[data-bgp]').all_text_contents())
        await pg.screenshot(path='/tmp/amb_home.png')
        # zincir: ses bitmeden sıradakine geçiş
        await pg.wait_for_timeout(4000);print('chain after 4s:',await pg.evaluate(J),"")
        await pg.click('#stopAll');await pg.wait_for_timeout(400);print('after stop2:',await pg.evaluate(J),'now hidden:',await pg.locator('#now').is_hidden())
        # yeniden aç-kapa
        await pg.click('.fold >> nth=1');await pg.click('.pad .hit >> nth=0');await pg.wait_for_timeout(300);await pg.click('.pad .hit >> nth=0');await pg.wait_for_timeout(300);print('toggle off:',await pg.evaluate(J))
        await pg.reload();await pg.wait_for_timeout(600);print('persist:',await pg.evaluate("(()=>{const p=JSON.parse(localStorage.getItem('conduit-lib-v1')).folders.find(f=>f.name==='Sahne').pads[0];return [p.bg,p.duck,p.bgNext,p.vol]})()"))
        print('errors:',errs);await b.close()
asyncio.run(main())
