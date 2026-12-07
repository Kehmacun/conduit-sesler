# Buton ses çubukları testi (Çalıyor çubuğu + "Ses ayarı" modu + ⚙ düğmesi). Depo kökünden: python3 kaynak/test_ses.py
import asyncio
from playwright.async_api import async_playwright
VOL="(id)=>JSON.parse(localStorage.getItem('conduit-lib-v1')).folders.flatMap(f=>f.pads).find(p=>p.name===id).vol"
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(args=['--autoplay-policy=no-user-gesture-required']);pg=await b.new_page(viewport={'width':400,'height':860})
        errs=[];pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('console',lambda m:m.type=='error' and errs.append(m.text))
        html=open('uygulama/index.html').read()
        await pg.route('https://conduit.local/',lambda r:r.fulfill(body=html,content_type='text/html'));await pg.route('https://api.github.com/**',lambda r:r.abort())
        await pg.goto('https://conduit.local/');await pg.evaluate('localStorage.clear()');await pg.reload();await pg.wait_for_timeout(700)
        await pg.click('.fold >> nth=0');await pg.wait_for_timeout(300)
        print('mixBtn:',await pg.text_content('#mixBtn'),'gears:',await pg.locator('.pad .gear').count())
        # Yağmur (döngü) ve Rüzgâr çal
        names=await pg.locator('.pad b').all_text_contents();print('pads:',names[:4])
        await pg.click('.pad .hit >> nth=1');await pg.click('.pad .hit >> nth=8');await pg.wait_for_timeout(500)
        print('now rows:',await pg.locator('#now .nm').all_text_contents())
        await pg.screenshot(path='/tmp/ses_play.png')
        # çalan butonda ⚙ ile durdur çakışmıyor mu
        g=await pg.locator('.pad.play .gear >> nth=0').bounding_box();s=await pg.locator('.pad.play .stop >> nth=0').bounding_box();print('gear/stop overlap:',not(g['y']>s['y']+s['height'] or s['y']>g['y']+g['height']))
        # alt çubuktan ses
        await pg.eval_on_selector('#now [data-bgv] >> nth=0',"e=>{e.value=0.3;e.dispatchEvent(new Event('input',{bubbles:true}))}")
        print('after now slider: saved',await pg.evaluate(VOL,'Rüzgâr'),'labels',await pg.locator('#now .pc').all_text_contents())
        # ses ayarı modu
        await pg.click('#mixBtn');await pg.wait_for_timeout(200);print('mix on:',await pg.text_content('#mixBtn'),await pg.locator('.pad .mix').first.is_visible(),'pad1 pct:',await pg.text_content('[data-pvl] >> nth=1'))
        await pg.eval_on_selector('.pad [data-pv] >> nth=1',"e=>{e.value=0.75;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))}")
        print('after pad slider: saved',await pg.evaluate(VOL,'Rüzgâr'),'now',await pg.locator('#now .pc').all_text_contents(),'gain',await pg.evaluate("window.__voices?window.__voices().length:0"))
        await pg.screenshot(path='/tmp/ses_mix.png')
        # mixte butona basınca çalar mı
        await pg.click('.pad .hit >> nth=0');await pg.wait_for_timeout(300);print('play in mix:',len(await pg.locator('#now .nm').all_text_contents()))
        # ⚙ ayarları açar
        await pg.click('.pad .gear >> nth=1');await pg.wait_for_timeout(200);print('editor:',await pg.text_content('.sheet h2'),await pg.text_content('#edVolV'));await pg.click('#edDone')
        await pg.reload();await pg.wait_for_timeout(600);print('mix persisted:',await pg.text_content('#mixBtn'))
        print('errors:',errs);await b.close()
asyncio.run(main())
