"""V31 (26.12.2026): порядок в тексте — «сейчас» и «станет»: Главная, Журнал, Документы. Ширина 360, как у телефона владельца (S20)."""
import os, json, base64, sys
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v30.py').read()
exec(s[:s.index('B = {}\nfor f, ti, fn')])
icons.update({
 'chip':'<path d="M15 9H9v6h6V9zm-2 4h-2v-2h2v2zm8-2V9h-2V7c0-1.1-.9-2-2-2h-2V3h-2v2h-2V3H9v2H7c-1.1 0-2 .9-2 2v2H3v2h2v2H3v2h2v2c0 1.1.9 2 2 2h2v2h2v-2h2v2h2v-2h2c1.1 0 2-.9 2-2v-2h2v-2h-2v-2h2zm-4 6H7V7h10v10z"/>',
 'rcpt':'<path d="M18 17H6v-2h12v2zm0-4H6v-2h12v2zm0-4H6V7h12v2zM3 22l1.5-1.5L6 22l1.5-1.5L9 22l1.5-1.5L12 22l1.5-1.5L15 22l1.5-1.5L18 22l1.5-1.5L21 22V2l-1.5 1.5L18 2l-1.5 1.5L15 2l-1.5 1.5L12 2l-1.5 1.5L9 2 7.5 3.5 6 2 4.500 3.5 3 2v20z"/>',
 'chk':'<path d="M22 7h-9v2h9V7zm0 8h-9v2h9v-2zM5.540 11L2 7.460l1.410-1.410 2.120 2.120 4.240-4.240 1.410 1.410L5.540 11zm0 8L2 15.460l1.410-1.410 2.120 2.120 4.240-4.240 1.410 1.410L5.540 19z"/>',
 'shield':'<path d="M12 1L3 5v6c0 5.550 3.840 10.740 9 12 5.160-1.260 9-6.450 9-12V5l-9-4zm0 10.990h7c-.530 4.120-3.280 7.790-7 8.940V12H5V6.300l7-3.110v8.800z"/>',
 'pic':'<path d="M21 19V5c0-1.100-.900-2-2-2H5c-1.100 0-2 .900-2 2v14c0 1.100.900 2 2 2h14c1.100 0 2-.900 2-2zM8.500 13.500l2.500 3.010L14.500 12l4.500 6H5l3.500-4.500z"/>',
 'find':'<path d="M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"/>',
})
H = 744
CSS31 = T1 + MIX + f'''.t1{{font-size:15.5px}}.t1 .ph{{width:360px;height:{H}px;border-radius:30px}}
.t1 .nm{{font-weight:500;font-size:15px;line-height:20px}}.t1 .nm svg{{vertical-align:-2px;margin-left:5px;color:#8393A8}}.t1 .sb{{font-size:12.5px;color:var(--mut);line-height:18px;margin-top:2px}}.t1 .sb svg{{vertical-align:-2px}}
.t1 .sum{{font-weight:700;white-space:nowrap}}.t1 .rt{{text-align:right;flex:none}}
.t1 .h{{display:flex;justify-content:space-between;align-items:baseline;margin:16px 20px 8px}}.t1 .h b{{font-size:16px;font-weight:700;letter-spacing:-.2px}}
.t1 .rec{{padding:9px 12px;gap:12px}}.t1 .rec+.rec{{border-top:1px solid #E8EEF6}}
.t1 .ar .late{{flex:none;font-weight:600;font-size:14px;white-space:nowrap;color:#B42318}}
.t1 .hero .num{{font-size:22px}}.t1 .hero{{gap:10px}}.t1 .hero{{margin-top:2px}}.t1 .ar{{padding:9px 12px;line-height:21px}}
.t1 .tile .ic{{background:#fff!important}}.t1 .tile{{padding:12px 12px 13px}}
.t1 .cp{{border-radius:8px;padding:4px 9px;font-weight:600;font-size:13px;white-space:nowrap}}
.t1 .fch{{display:flex;gap:8px;padding:4px 16px 4px;overflow:hidden}}.t1 .fch .c{{min-height:36px;border-radius:12px;padding:0 13px;flex:none}}
'''
F, W = '#15803D', '#2563EB'
def top(t, sub='', find=0):
    return (f'<div class="top"><button class="ib" aria-label="Назад">{sv("back",24)}</button><div class="ttl">{t}' + (f'<div class="mut" style="font-size:12.5px;font-weight:400;letter-spacing:0">{sub}</div>' if sub else '')
            + f'</div><div class="q" style="margin-right:{6 if find else 10}px">?</div>' + (f'<button class="ib" aria-label="Найти">{sv("find",24)}</button>' if find else '') + '</div>')
def nav(on):
    n = lambda i, a: f'<div class="nv {"on" if a==on else ""}"><b>{sv(i,22)}</b>{a}</div>'
    return f'<div class="nav">{n("home","Главная")}{n("list","Журнал")}<button class="fab" aria-label="Новая запись">{sv("plus",28)}</button>{n("cal","План")}{n("menu","Меню")}</div>'
def rec(i, c, a, b, m, m2='', ph=0):
    p = sv("pic",14) if ph else ''
    r = f'<div class="rt"><div class="sum">{m}</div>' + (f'<div class="sb">{m2}</div>' if m2 else '') + '</div>' if m else ''
    return f'<div class="rec">{ico(i,c,38)}<div style="flex:1;min-width:0"><div class="nm">{a}{p}</div><div class="sb">{b}</div></div>{r}</div>'
def phone(b): return f'<div class="R t1" style="display:flex;justify-content:center"><div class="ph">{b}</div></div>'
def row(c, a, v, vc): return f'<div class="ar"><i style="background:{c}"></i><span class="nm">{a}</span><span class="late" style="color:{vc}">{v}</span></div>'
R_, O_ = '#D92D20', '#B45309'
home1 = phone(top('Тест · Октавия') + f'''<div class="hero"><div class="av">{sv('car',30)}</div><div style="flex:1;min-width:0;font-size:12.5px;line-height:18px">Пробег<div class="num" style="white-space:nowrap;line-height:30px">~203 154 км</div>≈ 1 435 км в месяц<br>запас ~412 км ·<br>заправка ≈ 04.01</div><button class="hb" style="padding:0 11px">Обновить</button></div>
<div class="card"><div class="st" style="background:#FDEBEA"><div class="bang">!</div><div style="flex:1"><b style="color:#B42318">Просрочено: 5</b><div class="sm">Сделайте в первую очередь</div></div><b class="md" style="color:#B42318;font-weight:600">План →</b></div>
{row(R_,'Антифриз','на 22 754 км','#B42318')}{row(R_,'Масло в МКПП','на 18 154 км','#B42318')}{row(R_,'Проверить развал после ямы','на 3 654 км','#B42318')}{row(R_,'Заменить огнетушитель (срок вышел)','на 6 дн.','#B42318')}{row(R_,'Огнетушитель','на 55 дн.','#B42318')}{row('#F59E0B','Зелёная карта','ещё 5 дн.',O_)}{row('#1A66E0','Жалобы к мастеру','открыто: 1','#1A5FD0')}<div class="ar" style="padding:6px 12px 11px"><span><b class="cp" style="background:#E6F4EA;color:#1B7F3B">✓ ещё 8 в порядке</b></span><div class="sb">показать</div></div></div>''' + nav('Главная'))
home2 = phone(top('Тест · Октавия') + f'''<div class="h" style="margin-top:6px"><b>Сигналы</b></div>
<div class="card" style="padding:12px;display:flex;gap:10px"><div style="width:8px;height:8px;border-radius:4px;background:#C2410C;margin-top:7px;flex:none"></div><div><div class="nm" style="font-weight:600">Расход вырос на 12%</div><div class="sb">Последние заправки 5,85 → 6,55 л/100. Проверьте давление в шинах, воздушный фильтр, термостат, форсунки.</div></div></div>
<div class="tiles"><div class="tile"><div class="tl sm">{ico('wallet','#0284C7',26)}Декабрь</div><div class="num">7 841 ₴</div><div class="mut sm">↓ 24% к ноябрю</div></div><div class="tile"><div class="tl sm">{ico('fuel',F,26)}Расход</div><div class="num">6,1 л/100</div><div class="mut sm">в среднем</div></div></div>
<div class="h"><b>Последние записи</b><span class="md" style="color:var(--pri);font-weight:600">Все →</span></div>
<div class="card">{rec('chip','#0F766E','Диагностика: стук справа спереди','17.12.2026','300 ₴')}{rec('fuel',F,'Заправка','16.12.2026 · 47,74 л','340 lei','3 200 ₴')}{rec('rcpt','#64748B','Rovinieta (Румыния), 7&nbsp;дней','13.12.2026','35 lei','329 ₴')}</div>''' + nav('Главная'))
journal = phone(top('Тест · Октавия', find=1) + f'''<div class="fch"><button class="c">Период ▾</button><button class="c on">Все</button><button class="c">ТО</button><button class="c">Заправка</button></div>
<div class="h" style="margin-top:12px"><b>Декабрь 2026</b><span class="mut md">6 записей · 7 841 ₴</span></div>
<div class="card">{rec('chip','#0F766E','Диагностика: стук справа спереди','17.12 · 202 777 км','300 ₴')}{rec('fuel',F,'Заправка','16.12 · 47,74 л · 202 747 км','340 lei','3 200 ₴',1)}{rec('rcpt','#64748B','Rovinieta (Румыния), 7&nbsp;дней','13.12 · 202 559 км','35 lei','329 ₴')}{rec('chk','#4D7C0F','Осмотр перед дорогой — без замечаний','12.12 · 202 500 км','')}{rec('shield','#4F46E5','Зелёная карта на&nbsp;21&nbsp;день','11.12 · 202 452 км','1 380 ₴','',1)}{rec('fuel',F,'Заправка','03.12 · 44,29 л · 202 005 км','2 633 ₴','',1)}</div><div style="margin:-2px 22px;color:var(--pri);font-weight:600;font-size:14px">Итоги месяца →</div>''' + nav('Журнал'))
def doc(c, a, b, ch='', cb='', cf='', now=0):
    chip = f'<span class="cp" style="background:{cb};color:{cf}">{ch}</span>' if ch else ''
    if not now:
        return f'<div class="card" style="margin-bottom:8px"><div class="rec" style="padding:12px">{ico("doc",c,40)}<div style="flex:1;min-width:0"><div style="display:flex;align-items:center;gap:8px"><div class="nm" style="flex:1">{a}</div>{chip}</div><div class="sb">{b}</div></div></div></div>'
    return f'<div class="card" style="margin-bottom:8px"><div class="rec" style="padding:12px">{ico("doc",c,40)}<div style="flex:1;min-width:0"><div class="nm" style="{"font-weight:600" if now else ""}">{a}</div><div class="sb">{b}</div></div>{chip}</div></div>'
def docs(now):
    hs = 'style="color:#1A66E0;font-size:14px"' if now else ''
    G = ('#E6F4EA', '#1B7F3B')
    sh = '<style>.t1 .card{box-shadow:none}</style>' if now else ''
    return phone(sh + top('Документы', 'Тест · Октавия') + f'''<div class="h" style="margin-top:6px"><b {hs}>Со сроком</b></div>
{doc('#D92D20','Огнетушитель','до 01.11.2026' + ('' if now else ' · 55 дн. назад'),'истёк','#FDEBEA','#B42318',now)}{doc('#D97706','Зелёная карта','Арсенал Страхование · № UA/000/0000000 · до 31.12.2026' if now else 'до 31.12.2026 · Арсенал Страхование<br>№ UA/000/0000000','5 дн.','#FFF1DC',O_,now)}{doc('#16A34A','ОСАГО','Арсенал Страхование · № ЕР-000000000 · до 28.02.2027' if now else 'до 28.02.2027 · Арсенал Страхование<br>№ ЕР-000000000','64 дн.',*G,now)}{doc('#16A34A','Водительские права','№ ВХТ 000000 · до 12.05.2051' if now else 'до 12.05.2051 · № ВХТ 000000','до 2051',*G,now)}
<div class="h"><b {hs}>Бессрочные</b></div>{doc('#64748B','Техпаспорт','Свидетельство о регистрации · № ВХА 000000 · без срока' if now else 'Свидетельство о регистрации<br>№ ВХА 000000','бессрочный' if now else '','#EEF1F5','#475569',now)}''' + nav(''))
def photo(f): return f'<div style="display:flex;justify-content:center"><img src="./{f}" alt="Экран телефона сейчас" style="width:360px;height:{H}px;border-radius:30px;border:1px solid #CBD5E3"></div>'
L = [('V31-1-home-now','Главная · сейчас',photo('v31-now-home1.jpg')), ('V31-2-home-new','Главная · станет',home1), ('V31-3-home2-now','Главная ниже · сейчас',photo('v31-now-home2.jpg')), ('V31-4-home2-new','Главная ниже · станет',home2),
     ('V31-5-journal-now','Журнал · сейчас',photo('v31-now-journal.jpg')), ('V31-6-journal-new','Журнал · станет',journal), ('V31-7-docs-now','Документы · сейчас',docs(1)), ('V31-8-docs-new','Документы · станет',docs(0))]
BH = H + 90
B = {f + '.dc.html': (t, wrap(1, t, head(t) + b, BH, css=CSS31)) for f, t, b in L}
for f, (t, h) in B.items(): open(OUT + f, 'w').write(h)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i % 4 * 550, 'y': i // 4 * (BH + 120), 'w': 470, 'h': BH, 'title': t, 'page': 'v31'}
c['notes']['v31t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V31: порядок в тексте — сейчас и станет', 'x': 0, 'y': -260, 'page': 'v31'}
c['pages'] = [{'id': 'v31', 'name': 'V31 · Порядок в тексте (смотрим)'}] + [p for p in c['pages'] if p['id'] != 'v31']
c['launch'] = {'view': 'canvas', 'page': 'v31'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
