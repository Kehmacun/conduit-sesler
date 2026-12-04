import asyncio,json
from playwright.async_api import async_playwright
B64=open('/tmp/wa.b64').read()
BRIDGE="""window.Android={_s:[1],ready(){window.__readyCalled=true},version(){return '3.0'},cached(){return false},checkUpdate(){setTimeout(()=>window.__update('3.1'),200)},applyUpdate(){window.__applied=true},resetApp(){},
sharedCount(){return this._s.length},sharedName(){return 'PTT-20261204-WA0001.opus'},sharedMime(){return 'audio/ogg'},sharedData(){return '%s'},clearShared(){this._s=[]}};""" % B64
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(args=['--autoplay-policy=no-user-gesture-required']);pg=await b.new_page(viewport={'width':400,'height':860})
        errs=[];pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('console',lambda m:m.type=='error' and errs.append(m.text))
        html=open('uygulama/index.html').read()
        await pg.route('https://conduit.local/',lambda r:r.fulfill(body=html,content_type='text/html'))
        await pg.route('https://api.github.com/**',lambda r:r.abort())
        # legacy data migration
        await pg.goto('https://conduit.local/');await pg.evaluate("localStorage.clear();localStorage.setItem('conduit-pads-v1',JSON.stringify([{id:'old1',name:'Eski buton',color:'#b3262e',items:[{kind:'syn',s:'bell',seed:5}]}]));localStorage.setItem('conduit-view',JSON.stringify('local'))")
        await pg.add_init_script(BRIDGE)
        await pg.reload();await pg.wait_for_timeout(1200)
        print('ready:',await pg.evaluate('window.__readyCalled'),'title:',await pg.text_content('#title'))
        print('sheet (shared):',await pg.locator('#ov.open').count(),await pg.locator('.pool li span').all_text_contents())
        print('legacy pads:',await pg.locator('.pad b').all_text_contents())
        # shared file -> new folder
        await pg.select_option('#adFolder','__new');await pg.fill('#adNewName','Periferi');await pg.fill('#adBtn','Yönetmen sesi');await pg.click('#adGo');await pg.wait_for_timeout(500)
        print('after share add:',await pg.text_content('#title'),await pg.locator('.pad b').all_text_contents())
        # add multiple files as one button
        await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/uluma1.wav','/tmp/uluma2.wav'])
        await pg.click('[data-admode=one]');await pg.fill('#adBtn','Kurt uluması');await pg.click('#adGo');await pg.wait_for_timeout(500)
        await pg.click('#addPad');await pg.set_input_files('#adFile',['/tmp/kapi.wav']);await pg.click('#adGo');await pg.wait_for_timeout(500)
        print('pads:',await pg.locator('.pad b').all_text_contents(),await pg.locator('.pad small').all_text_contents())
        await pg.click('.pad .hit >> nth=1');await pg.wait_for_timeout(300);print('playing:',await pg.locator('.vo .nm').all_text_contents())
        await pg.screenshot(path='/tmp/fold.png')
        # move pad to other folder
        await pg.click('#editBtn');await pg.click('.pad .hit >> nth=2');await pg.click('#edMove');await pg.wait_for_timeout(200)
        print('after move:',await pg.locator('.pad b').all_text_contents())
        await pg.click('#editBtn')
        # tek ses silme (iki dokunuş) ve ses ayarından silme
        await pg.click('#editBtn');await pg.click('.pad .hit >> nth=1')
        await pg.click('[data-rm="0"]');print('rm armed:',await pg.text_content('[data-rm="0"]'))
        await pg.click('[data-rm="0"]');await pg.wait_for_timeout(100);print('pool after rm:',await pg.locator('.pool li span').all_text_contents())
        await pg.click('[data-snd="0"]');await pg.wait_for_timeout(400);await pg.click('#sDel');await pg.click('#sDel');await pg.wait_for_timeout(100)
        print('pool after sDel:',await pg.locator('.pool li').all_text_contents());await pg.click('#edDone');await pg.click('#editBtn')
        print('folder tiles:',await pg.locator('.add').all_text_contents())
        # home
        await pg.click('#back');print('home folders:',await pg.locator('.fold b').all_text_contents())
        await pg.screenshot(path='/tmp/home.png')
        # new folder via tile
        await pg.click('#newFolder');await pg.fill('#fName','2. perde');await pg.click('#fSave');await pg.wait_for_timeout(200)
        print('new folder view:',await pg.text_content('#title'),await pg.locator('.add').all_text_contents())
        await pg.click('#back')
        # long press folder -> delete
        box=await pg.locator('.fold >> nth=2').bounding_box()
        await pg.mouse.move(box['x']+30,box['y']+30);await pg.mouse.down();await pg.wait_for_timeout(800);await pg.mouse.up()
        print('folder sheet:',await pg.text_content('.sheet h2'));await pg.click('#fDel');await pg.click('#fDel');await pg.wait_for_timeout(200)
        print('after delete:',await pg.locator('.fold b').all_text_contents())
        # update flow
        await pg.click('#setBox summary');await pg.click('#gUpd');await pg.wait_for_timeout(500)
        print('upd banner:',await pg.text_content('#upd'));await pg.click('#updNow');print('applied:',await pg.evaluate('window.__applied'))
        # persistence
        await pg.reload();await pg.wait_for_timeout(800);print('after reload:',await pg.locator('.fold b').all_text_contents(),'sheet:',await pg.locator('#ov.open').count())
        print('errors:',errs)
        await b.close()
asyncio.run(main())
