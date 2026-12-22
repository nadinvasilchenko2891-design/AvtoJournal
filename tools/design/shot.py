import re,sys,asyncio
from playwright.async_api import async_playwright
import os
os.makedirs('/tmp/prev',exist_ok=True)  # сюда кладём картинки
files=sys.argv[1:]
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
        pg=await b.new_page(viewport={'width':470,'height':1180})
        for f in files:
            h=open(f).read()
            body=h[h.index('<x-dc>')+6:h.index('</x-dc>')]
            body=re.sub(r'<helmet>|</helmet>','',body)
            await pg.set_content('<html><body style="margin:0">'+body+'</body></html>')
            await pg.screenshot(path='/tmp/prev/'+f.split('/')[-1].replace('.dc.html','.png'))
        await b.close()
asyncio.run(main())
