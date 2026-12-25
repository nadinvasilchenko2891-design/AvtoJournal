"""V29 (25.12.2026): вид кнопок и букв — «сейчас» и 3 варианта. Главная, форма заправки и сравнение кнопок."""
import os, json, re
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
OUT = '/home/claude/design/project/'
src = open(HERE + 'v25_base.py').read()
exec(src[src.index('icons={'):src.index('def ic(')])
icons.update({
 'fuel':'<path d="M19.77 7.23l.01-.01-3.72-3.72L15 4.56l2.11 2.11c-.94.36-1.61 1.26-1.61 2.33 0 1.38 1.12 2.5 2.5 2.5.36 0 .69-.08 1-.21v7.21c0 .55-.45 1-1 1s-1-.45-1-1V14c0-1.1-.9-2-2-2h-1V5c0-1.1-.9-2-2-2H6c-1.1 0-2 .9-2 2v16h10v-7.5h1.5v5c0 1.38 1.12 2.5 2.5 2.5s2.5-1.12 2.5-2.5V9c0-.69-.28-1.32-.73-1.77zM12 10H6V5h6v5z"/>',
 'wrench':'<path d="M22.7 19l-9.1-9.1c.9-2.3.4-5-1.5-6.9-2-2-5-2.4-7.4-1.3L9 6 6 9 1.6 4.7C.4 7.1.9 10.1 2.9 12.1c1.9 1.9 4.6 2.4 6.9 1.5l9.1 9.1c.4.4 1 .4 1.4 0l2.3-2.3c.5-.4.5-1.1.1-1.4z"/>',
 'wallet':'<path d="M21 18v1c0 1.1-.9 2-2 2H5c-1.11 0-2-.9-2-2V5c0-1.1.89-2 2-2h14c1.1 0 2 .9 2 2v1h-9c-1.11 0-2 .9-2 2v8c0 1.1.89 2 2 2h9zm-9-2h10V8H12v8zm4-2.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z"/>',
 'menu':'<path d="M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z"/>',
 'back':'<path d="M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"/>',
 'mic':'<path d="M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5-3c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z"/>',
 'cam':'<path d="M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z"/>',
 'plus':'<path d="M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"/>',
 'check':'<path d="M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z"/>',
 'drop':'<path d="M7 10l5 5 5-5z"/>',
})
def sv(n, s=20): return f'<svg width="{s}" height="{s}" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" style="flex:none">{icons[n]}</svg>'

COMMON = '''.R{color:var(--ink);font-family:var(--f);-webkit-font-smoothing:antialiased}
.R *{box-sizing:border-box}
.R button{font-family:var(--f);cursor:pointer;border:0;display:inline-flex;align-items:center;justify-content:center;gap:8px;min-height:44px}
.R .ph{width:390px;height:844px;border-radius:36px;overflow:hidden;border:1px solid #CBD5E3;background:var(--bg);position:relative}
.R .top{display:flex;align-items:center;height:60px;padding:0 6px}
.R .ib{width:44px;background:none;color:inherit;padding:0}
.R .ttl{flex:1;font-family:var(--fh)}
.R .q{width:30px;height:30px;border-radius:15px;border:1px solid var(--line);display:flex;align-items:center;justify-content:center;font-weight:700;color:var(--pri)}
.R .hero{margin:4px 16px 12px;display:flex;align-items:center;gap:12px;padding:14px}
.R .av{width:52px;height:52px;flex:none;display:flex;align-items:center;justify-content:center}
.R .num{font-family:var(--fh)}
.R .card{margin:0 16px 12px;background:#fff;overflow:hidden}
.R .st{display:flex;align-items:center;gap:10px;padding:11px 12px}
.R .bang{width:30px;height:30px;border-radius:15px;background:#D92D20;color:#fff;font-weight:800;display:flex;align-items:center;justify-content:center;flex:none}
.R .ar{display:flex;align-items:center;padding:9px 12px;gap:10px}
.R .ar i{width:4px;height:22px;border-radius:2px;flex:none}
.R .ar span{flex:1}
.R .tiles{display:grid;grid-template-columns:1fr 1fr;margin:0 16px 12px}
.R .tile{background:#fff;padding:11px 12px}
.R .tl{display:flex;align-items:center;gap:8px;color:var(--mut)}
.R .mut{color:var(--mut)}
.R .sec{display:flex;justify-content:space-between;align-items:baseline;margin:0 20px 8px}
.R .rec{display:flex;align-items:center;gap:11px;padding:8px 12px}
.R .ic{display:flex;align-items:center;justify-content:center;flex:none;color:#fff}
.R .nav{position:absolute;left:0;right:0;bottom:0;height:78px;background:#fff;display:flex;align-items:center;justify-content:space-around;padding:0 4px}
.R .nv{display:flex;flex-direction:column;align-items:center;gap:3px;width:68px;color:var(--mut)}
.R .nv b{display:flex;padding:4px 14px;border-radius:14px}
.R .nv.on{color:var(--pri)}
.R .fld{position:relative;display:flex;align-items:center;height:56px;padding:0 14px;background:#fff}
.R .fld small{position:absolute;color:var(--mut)}
.R .fld b{flex:1}
.R .form{padding:4px 16px;display:flex;flex-direction:column;gap:12px}
.R .bot{position:absolute;left:0;right:0;bottom:0;padding:10px 16px 20px}
.R .big{width:100%;height:56px}
.R .row2{display:grid;grid-template-columns:1.25fr 1fr;gap:10px}
.R .seg{display:flex}
'''
# ---------- сейчас ----------
T0 = '''.t0{--f:Roboto,sans-serif;--fh:Roboto,sans-serif;--ink:#14213D;--mut:#526071;--pri:#1565C0;--bg:#F5F8FC;--line:#E3E8F0;font-size:16px}
.t0 .ttl{font-size:22px}.t0 .sm{font-size:12px}.t0 .md{font-size:14px}
.t0 .hero{background:#1565C0;color:#fff;border-radius:20px}.t0 .hero .num{font-size:24px;font-weight:700}
.t0 .av{border-radius:12px;background:#ffffff2e}
.t0 .card{border-radius:16px}.t0 .tiles{gap:8px}.t0 .tile{border-radius:14px}.t0 .tile .num{font-size:22px;font-weight:700;margin-top:3px}
.t0 .sec b{font-weight:500;font-size:14px;color:#1565C0}
.t0 .ic{border-radius:29%}.t0 .nav{border-top:1px solid #E3E8F0}.t0 .nv{font-size:12px}.t0 .nv.on b{background:#DCE8FB}
.t0 .fab{width:54px;height:54px;border-radius:27px;background:#1565C0;color:#fff}
.t0 .hb{background:#ffffff2e;color:#fff;border-radius:12px;padding:0 12px;font-size:14px;font-weight:600}
.t0 .p{background:#1565C0;color:#fff;border-radius:16px;font-size:16px;font-weight:600}
.t0 .s{background:none;border:1px solid #9AA8BA;color:#1565C0;border-radius:22px;font-size:14px;font-weight:500;padding:0 20px}
.t0 .x{background:none;color:#1565C0;font-size:14px;font-weight:500;padding:0 12px}
.t0 .d{background:none;color:#B3261E;font-size:14px;font-weight:500;padding:0 12px}
.t0 .off{background:#14213D1f;color:#14213D61;border-radius:16px;font-size:16px;font-weight:600}
.t0 .fld{background:none;border:1px solid #9AA8BA;border-radius:4px}.t0 .fld b{font-weight:400}.t0 .fld small{top:-8px;left:10px;background:#F5F8FC;padding:0 4px;font-size:12px}
.t0 .c{background:none;border:1px solid #9AA8BA;border-radius:8px;color:#526071;font-size:14px;font-weight:500;padding:0 14px}.t0 .c.on{background:#E6F2FB;border-color:#E6F2FB;color:#14213D}
.t0 .ty{background:#16A34A;color:#fff;border-radius:12px;font-size:16px;font-weight:700;padding:0 14px}
'''
# ---------- 1. Чистый и светлый ----------
T1 = '''.t1{--f:Inter,sans-serif;--fh:Inter,sans-serif;--ink:#0F1B33;--mut:#5A6B82;--pri:#1A66E0;--bg:#F2F6FC;--line:#D9E3F1;font-size:15.5px}
.t1 .ttl{font-size:21px;font-weight:700;letter-spacing:-.3px}.t1 .sm{font-size:12.5px}.t1 .md{font-size:14px}
.t1 .hero{background:#1A66E0;color:#fff;border-radius:22px;box-shadow:0 10px 22px -8px #1A66E080;padding:16px}.t1 .hero .num{font-size:27px;font-weight:800;letter-spacing:-.6px}
.t1 .av{border-radius:16px;background:#ffffff2b}
.t1 .card,.t1 .tile{border-radius:18px;box-shadow:0 1px 2px #1d345a14,0 6px 16px -6px #1d345a24}.t1 .tiles{gap:10px}
.t1 .tile .num{font-size:22px;font-weight:800;letter-spacing:-.5px;margin-top:6px}
.t1 .sec b{font-weight:700;font-size:16px;letter-spacing:-.2px}
.t1 .ic{border-radius:32%;background:color-mix(in srgb,var(--c) 15%,white)!important;color:var(--c)}
.t1 .nav{box-shadow:0 -6px 18px -8px #1d345a2e}.t1 .nv{font-size:12px;font-weight:600}.t1 .nv.on b{background:#E3EDFF}
.t1 .fab{width:56px;height:56px;border-radius:20px;background:#1A66E0;color:#fff;box-shadow:0 8px 16px -4px #1A66E08c}
.t1 .hb{background:#fff;color:#1A5FD0;border-radius:14px;padding:0 14px;font-size:14px;font-weight:700}
.t1 .p{background:#1A66E0;color:#fff;border-radius:18px;font-size:17px;font-weight:700;box-shadow:0 8px 18px -6px #1A66E099}
.t1 .s{background:#E3EDFF;color:#1A5FD0;border-radius:14px;font-size:14.5px;font-weight:700;padding:0 18px}
.t1 .x{background:none;color:#1A5FD0;font-size:14.5px;font-weight:700;padding:0 12px}
.t1 .d{background:#FDEBEA;color:#B42318;border-radius:14px;font-size:14.5px;font-weight:700;padding:0 18px}
.t1 .off{background:#DFE6F0;color:#5A6B82;border-radius:18px;font-size:17px;font-weight:700}
.t1 .fld{border:1.5px solid #D3DEED;border-radius:16px;height:62px;padding-top:17px}.t1 .fld b{font-weight:700;font-size:17px}.t1 .fld small{top:9px;left:14px;font-size:12px;font-weight:500}
.t1 .c{background:#fff;border:1.5px solid #D3DEED;border-radius:14px;color:#44546A;font-size:14px;font-weight:600;padding:0 14px}.t1 .c.on{background:#1A66E0;border-color:#1A66E0;color:#fff}
.t1 .ty{background:#D9F2E1;color:#11692F;border-radius:14px;font-size:16px;font-weight:700;padding:0 16px}
'''
# ---------- 2. Сочный ----------
T2 = '''.t2{--f:Rubik,Montserrat,sans-serif;--fh:Rubik,Montserrat,sans-serif;--ink:#10204A;--mut:#55658A;--pri:#0A5BD6;--bg:#EAF3FF;--line:#C9DDF8;font-size:15.5px}
.t2 .ttl{font-size:21px;font-weight:600}.t2 .sm{font-size:12.5px}.t2 .md{font-size:14px}
.t2 .hero{background:linear-gradient(120deg,#0A4FC4,#0B6FC2);color:#fff;border-radius:26px;padding:16px;border-bottom:5px solid #073B94}.t2 .hero .num{font-size:27px;font-weight:700}
.t2 .av{border-radius:18px;background:#ffffff2e}
.t2 .card,.t2 .tile{border-radius:22px;border:1.5px solid #D5E5FB}.t2 .tiles{gap:10px}
.t2 .tile:first-child{background:#DDF3FF;border-color:#B9E4FB}.t2 .tile:last-child{background:#DDF8E6;border-color:#B7EBC8}
.t2 .tile .mut,.t2 .tile .tl{color:#3D4D70}
.t2 .tile .num{font-size:22px;font-weight:700;margin-top:6px}
.t2 .sec b{font-weight:600;font-size:17px}
.t2 .ic{border-radius:36%;background:linear-gradient(160deg,color-mix(in srgb,var(--c) 78%,white),var(--c))!important}
.t2 .nav{border-radius:26px 26px 0 0;border-top:1.5px solid #D5E5FB}.t2 .nv{font-size:12px;font-weight:500}.t2 .nv.on b{background:#D3E6FF}
.t2 .fab{width:58px;height:58px;border-radius:29px;background:#FF8A1E;color:#3A1B00;border-bottom:5px solid #D96A05}
.t2 .hb{background:#FFC53D;color:#3A2600;border-radius:22px;padding:0 15px;font-size:14px;font-weight:600;border-bottom:4px solid #DB9A0B}
.t2 .p{background:#0A5BD6;color:#fff;border-radius:22px;font-size:17.5px;font-weight:600;border-bottom:5px solid #07409A}
.t2 .s{background:#fff;color:#0A5BD6;border-radius:18px;font-size:14.5px;font-weight:600;padding:0 18px;border:1.5px solid #B9D5FA;border-bottom:4px solid #B9D5FA}
.t2 .x{background:none;color:#0A5BD6;font-size:14.5px;font-weight:600;padding:0 12px}
.t2 .d{background:#FFE4E1;color:#A81C12;border-radius:18px;font-size:14.5px;font-weight:600;padding:0 18px;border-bottom:4px solid #F5B8B2}
.t2 .off{background:#D3DEEE;color:#55658A;border-radius:22px;font-size:17.5px;font-weight:600}
.t2 .fld{border:2px solid #BFD8F8;border-radius:18px;height:62px;padding-top:17px}.t2 .fld b{font-weight:600;font-size:17px}.t2 .fld small{top:8px;left:14px;font-size:12px}
.t2 .c{background:#fff;border:2px solid #BFD8F8;border-radius:22px;color:#3D4D70;font-size:14px;font-weight:500;padding:0 14px}.t2 .c.on{background:#FFC53D;border-color:#FFC53D;color:#3A2600;font-weight:600}
.t2 .ty{background:#137A38;color:#fff;border-radius:20px;font-size:16px;font-weight:600;padding:0 16px;border-bottom:4px solid #0B5526}
'''
# ---------- 3. Приборная панель ----------
T3 = '''.t3{--f:Inter,sans-serif;--fh:Montserrat,sans-serif;--ink:#0C1A33;--mut:#56657C;--pri:#0A5BD6;--bg:#EEF2F7;--line:#D3DBE6;font-size:15.5px}
.t3 .ttl{font-size:20px;font-weight:700}.t3 .sm{font-size:12.5px}.t3 .md{font-size:14px}
.t3 .top{background:#0C1A33;color:#fff}.t3 .q{border-color:#3A4C70;color:#8FC4FF}
.t3 .hero{background:#0C1A33;color:#fff;margin:0 0 14px;padding:8px 18px 20px;border-radius:0 0 26px 26px}.t3 .hero .num{font-size:29px;font-weight:800;letter-spacing:-.6px}
.t3 .hero .mut2{color:#A9C0E4}.t3 .av{border-radius:14px;background:#1B2D52;color:#5CB8FF}
.t3 .card,.t3 .tile{border-radius:14px;border:1px solid #DCE3EC}.t3 .tiles{gap:10px}
.t3 .tile .num{font-size:22px;font-weight:800;letter-spacing:-.5px;margin-top:6px}
.t3 .sec b{font-family:Montserrat,sans-serif;font-weight:700;font-size:16px}
.t3 .ic{border-radius:28%;background:#0C1A33!important;color:color-mix(in srgb,var(--c) 45%,white)}
.t3 .nav{background:#0C1A33;color:#A9C0E4}.t3 .nv{font-size:12px;font-weight:500;color:#A9C0E4}.t3 .nv.on{color:#fff}.t3 .nv.on b{background:#1F3A6E;color:#7CC4FF}
.t3 .fab{width:56px;height:56px;border-radius:18px;background:#2E9BFF;color:#06142B;box-shadow:0 0 18px #2E9BFF80}
.t3 .hb{background:#2E9BFF;color:#06142B;border-radius:12px;padding:0 14px;font-size:14px;font-weight:700}
.t3 .p{background:#0C1A33;color:#fff;border-radius:14px;font-size:17px;font-weight:700}
.t3 .p svg{color:#5CB8FF}
.t3 .s{background:#fff;color:#0C1A33;border-radius:12px;font-size:14.5px;font-weight:700;padding:0 18px;border:2px solid #0C1A33}
.t3 .x{background:none;color:#0A5BD6;font-size:14.5px;font-weight:700;padding:0 12px}
.t3 .d{background:#fff;color:#B42318;border-radius:12px;font-size:14.5px;font-weight:700;padding:0 18px;border:2px solid #D92D20}
.t3 .off{background:#D5DCE6;color:#56657C;border-radius:14px;font-size:17px;font-weight:700}
.t3 .fld{border:1.5px solid #B9C4D4;border-radius:12px;height:62px;padding-top:17px}.t3 .fld b{font-family:Montserrat,sans-serif;font-weight:700;font-size:17px}.t3 .fld small{top:9px;left:14px;font-size:12px;font-weight:500}
.t3 .c{background:#fff;border:1.5px solid #B9C4D4;border-radius:12px;color:#44546A;font-size:14px;font-weight:600;padding:0 14px}.t3 .c.on{background:#0C1A33;border-color:#0C1A33;color:#fff}
.t3 .ty{background:#0C1A33;color:#fff;border-radius:12px;font-size:16px;font-weight:700;padding:0 16px}.t3 .ty svg{color:#7FE0A0}
'''
CSS = [T0, T1, T2, T3]
FONT = ['Roboto:wght@400;500;600;700;800', 'Inter:wght@400;500;600;700;800', 'Rubik:wght@400;500;600;700', 'Inter:wght@400;500;600;700&amp;family=Montserrat:wght@700;800']

def ico(n, c, s): return f'<div class="ic" style="--c:{c};background:{c};width:{s}px;height:{s}px">{sv(n, round(s*.58))}</div>'
def home(t):
    sub = 'mut2' if t == 3 else ''
    def rec(n, c, a, b, m): return f'<div class="rec">{ico(n,c,38)}<div style="flex:1"><div style="font-weight:{400 if t==0 else 600}">{a}</div><div class="mut sm">{b}</div></div><b style="font-weight:{600 if t==0 else 700}">{m}</b></div>'
    def nv(n, a, on=0): return f'<div class="nv {"on" if on else ""}"><b>{sv(n,22)}</b>{a}</div>'
    return f'''<div class="ph"><div class="top"><button class="ib" aria-label="Назад">{sv('back',24)}</button><div class="ttl">Skoda Octavia</div><div class="q">?</div><button class="ib" aria-label="Ещё">{sv('menu',24)}</button></div>
<div class="hero"><div class="av">{sv('car',30)}</div><div style="flex:1;min-width:0"><div class="{sub} sm">Пробег</div><div class="num" style="white-space:nowrap">197 380 км</div><div class="{sub} sm">≈ 1 240 км в месяц<br>запас ~540 км</div></div><button class="hb">Обновить</button></div>
<div class="card"><div class="st" style="background:#FDE7E7"><div class="bang">!</div><div style="flex:1"><b style="color:#B42318">Просрочено: 1</b><div class="sm">Сделайте в первую очередь</div></div><b class="md" style="color:#B42318">План →</b></div>
<div class="ar"><i style="background:#D92D20"></i><span>Масло в двигателе</span><b style="color:#B42318">−380 км</b></div><div class="ar"><i style="background:#F59E0B"></i><span>Страховка</span><b style="color:#B45309">через 12 дн.</b></div></div>
<div class="tiles"><div class="tile"><div class="tl sm">{ico('wallet','#0EA5E9' if t!=1 else '#0284C7',26)}Декабрь</div><div class="num">4 870 ₴</div><div class="mut sm">↓ 14% к ноябрю</div></div><div class="tile"><div class="tl sm">{ico('fuel','#16A34A' if t!=1 else '#15803D',26)}Расход</div><div class="num">5,9 л/100</div><div class="mut sm">в среднем</div></div></div>
<div class="sec"><b>Последние записи</b><span class="md" style="color:var(--pri);font-weight:600">Все →</span></div>
<div class="card">{rec('fuel','#16A34A' if t!=1 else '#15803D','Заправка','21.12.2026 · 40 л','2 260 ₴')}{rec('wrench','#2563EB','ТО: масло и фильтры','02.12.2026','3 150 ₴')}</div>
<div class="nav">{nv('home','Главная',1)}{nv('list','Журнал')}<button class="fab" aria-label="Новая запись">{sv('plus',28)}</button>{nv('cal','План')}{nv('menu','Ещё')}</div></div>'''
def fld(l, v, extra=''): return f'<div class="fld"><small>{l}</small><b>{v}</b>{extra}</div>'
def form(t):
    m = 'margin-top:4px;' if t == 0 else ''
    return f'''<div class="ph"><div class="top"><button class="ib" aria-label="Назад">{sv('back',24)}</button><div class="ttl">Новая запись</div><button class="ib" aria-label="Сказать голосом">{sv('mic',24)}</button></div>
<div class="form" style="padding-top:12px"><div><button class="ty">{sv("fuel",20)}Заправка ▾</button></div>
<div class="row2" style="{m}">{fld('Сумма','2 260','<span class="mut md">₴ ▾</span>')}{fld('Литры','40','<span class="mut md">л</span>')}</div>
<div class="sm" style="margin:-4px 4px 0">= 56,50 ₴/л · в прошлый раз 55,90 ₴</div>
<div><button class="{'x' if t==0 else 's'}">{sv('cam',18)}Колонка или чек — по фото</button></div>
<div style="{m}">{fld('Пробег','197 380',f'<span class="mut" style="display:flex;gap:10px;align-items:center">км{sv("cam",22)}</span>')}</div>
<div style="{m}">{fld('АЗС','ОККО, Измаил',f'<span class="mut" style="display:flex">{sv("drop",24)}</span>')}</div>
<div class="card" style="margin:0;padding:14px;display:flex;align-items:center"><span style="flex:1">Бак</span><b style="color:#1B7F3B;display:flex;gap:5px;align-items:center">{sv('check',18)}до полного</b></div>
<div><button class="x">+ Заметка</button></div></div>
<div class="bot"><button class="p big">{sv('check',22) if t==3 else ''}Сохранить запись</button></div></div>'''
def wrap(t, title, body, h, w=470, css=None, fonts=None):
    css = css or CSS[t]; fonts = fonts or FONT[t]
    return f'''<!doctype html>
<html lang="ru"><head><meta charset="utf-8"><title>{title}</title><script src="./support.js"></script></head>
<body><x-dc><helmet><link href="https://fonts.googleapis.com/css2?family={fonts}&amp;display=swap" rel="stylesheet"><style>
body{{margin:0}}
{COMMON}{css}</style></helmet>
<div style="width:{w}px;height:{h}px;box-sizing:border-box;padding:26px 40px;background:#DDE6F1;font-family:Inter,Roboto,sans-serif;color:#14213D">{body}</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":{w},"height":{h}}}}}'>
class Component extends DCLogic {{ renderVals() {{ return {{}}; }} }}
</script>
</body></html>'''
NAMES = ['Сейчас', 'Вариант 1. Чистый и светлый', 'Вариант 2. Сочный', 'Вариант 3. Приборная панель']
KEY = ['now', 'clean', 'juicy', 'dash']
def head(n): return f'<div style="font-size:18px;font-weight:700;margin-bottom:14px">{n}</div>'
B = {}
# сравнение кнопок
def kit(t):
    return f'''<div class="R t{t}" style="background:var(--bg);border-radius:22px;padding:16px;margin-bottom:16px"><div style="font:700 15px Inter,sans-serif;color:#14213D;margin-bottom:10px">{NAMES[t]}</div>
<div class="num" style="font-size:{[24,27,27,29][t]}px;font-weight:{[700,800,700,800][t]};margin-bottom:10px">197 380 км</div>
<div style="display:flex;flex-direction:column;gap:10px"><button class="p big">Сохранить запись</button>
<div style="display:flex;gap:10px"><button class="s" style="flex:1">По фото</button><button class="d" style="flex:1">Удалить</button><button class="fab" aria-label="Новая запись" style="flex:none">{sv('plus',28)}</button></div>
<div style="display:flex;gap:8px"><button class="c on">Заправка</button><button class="c">ТО</button><button class="c">Ремонт</button></div></div></div>'''
H1 = 1260
B['V29-1-compare.dc.html'] = ('Кнопки и цифры рядом', H1, wrap(0, 'Кнопки и цифры рядом', head('Кнопки и цифры рядом') + ''.join(kit(t) for t in range(4)), H1, css=''.join(CSS),
    fonts='Inter:wght@400;500;600;700;800&amp;family=Roboto:wght@400;500;600;700;800&amp;family=Rubik:wght@400;500;600;700&amp;family=Montserrat:wght@700;800'))
for t in range(4):
    for s, (nm, fn) in enumerate((('Главная', home), ('Заправка', form))):
        ti = f'{NAMES[t]} · {nm}'
        B[f'V29-{t+2}{"ab"[s]}-{KEY[t]}-{["home","form"][s]}.dc.html'] = (ti, 940, wrap(t, ti, head(ti) + f'<div class="R t{t}">{fn(t)}</div>', 940))
for f, (ti, h, html) in B.items(): open(OUT + f, 'w').write(html)
c = json.load(open(OUT + 'canvas.json'))
for k in [k for k in c['boards'] if k.startswith('V29-')]: del c['boards'][k]
c['order'] = list(B) + [k for k in c['order'] if not k.startswith('V29-')]
for f, (ti, h, _) in B.items():
    m = re.match(r'V29-(\d)([ab]?)', f); t = int(m[1]) - 2
    x, y = (0, 0) if t < 0 else ((t + 1) * 550, 0 if m[2] == 'a' else 1060)
    c['boards'][f] = {'x': x, 'y': y, 'w': 470, 'h': h, 'title': ti, 'page': 'v29'}
c['notes']['v29t'] = {'kind': 'title1', 'maxW': 2670, 'text': 'V29: кнопки, буквы и яркость — 3 варианта', 'x': 0, 'y': -260, 'page': 'v29'}
if c['pages'][0]['id'] != 'v29':
    for p in c['pages']:
        if p['id'] == 'v28': p['name'] = 'V28 · Обучение (сделано, 4.34.0)'
    c['pages'].insert(0, {'id': 'v29', 'name': 'V29 · Кнопки и буквы (выбираем)'})
c['launch'] = {'view': 'canvas', 'page': 'v29'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
