"""V35 (27.12.2026): План — одна кнопка «Добавить пункт», без дубля масла, «Скрыть» и «Удалить» на виду."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v34.py').read()
exec(s[:s.index("OK_ = tag(")])
s = open(HERE + 'v32.py').read()
exec(s[s.index("icons.update({"):s.index("def one(")])
seg_ = '<div class="fch"><button class="c on">Регламент</button><button class="c">Бюджет</button><button class="c">Жалобы</button></div>'
ASK = '<span style="background:#E4EDFF;color:var(--pri);font-weight:700;font-size:12.5px;border-radius:8px;padding:4px 8px;white-space:nowrap">Когда делали? →</span>'
def q(i, c, a, b): return f'<div class="rec">{ico(i,c,38)}<div style="flex:1;min-width:0"><div class="nm">{a}</div><div class="sb">{b}</div></div>{ASK}</div>'
ADD = '<button class="s" style="margin:16px 16px 0;width:328px;height:52px">+ Добавить пункт</button>'
body = card(pl('oil','#D97706','Замена масла и фильтра','10 000 км или год','через 4 200 км','или до 12.09.2027'), q('cog','#E11D48','Проверка тормозных колодок','15 000 км или год'), q('cog','#7C3AED','Ремень ГРМ','60 000 км или 5 лет'), q('air','#0D9488','Салонный фильтр','15 000 км или год'), q('cog','#E11D48','Тормозная жидкость','раз в 2 года'))
def hid(n, act): return f'<div class="h" style="margin-top:20px"><b class="mut" style="font-weight:600">Скрытые ({n})</b><span class="lnk">{act}</span></div>'
s1 = phone(top('План','Октавия') + seg_ + '<div style="height:10px"></div>' + body + ADD + hid(2,'Показать') + nav('План'))
btn = 'flex:1;height:44px;border-radius:14px;background:#fff;font-weight:600;font-size:14.5px;display:flex;align-items:center;justify-content:center'
dlg = f'''<div style="position:absolute;inset:0;background:rgba(15,23,42,.55)"></div><div style="position:absolute;left:18px;right:18px;top:96px;background:#fff;border-radius:26px;padding:22px 20px 18px">
<div style="font-size:21px;font-weight:700;margin-bottom:14px">Изменить пункт</div>{fld('Работа','Топливный фильтр')}
<div style="display:flex;gap:10px;margin:14px 0 6px"><div style="{btn};border:1.5px solid #9DBEF2;color:var(--pri)">Скрыть</div><div style="{btn};border:1.5px solid #F3B7B1;color:{RED}">Удалить</div></div>
<div class="sb" style="margin:0 2px 16px;white-space:normal">Скрытый пункт не напоминает и не считается. Вернуть можно в любой момент.</div>
<div style="font-weight:600;font-size:14px;margin-bottom:8px">Интервал (что наступит раньше)</div><div class="row2" style="grid-template-columns:1.4fr 1fr">{fld('Каждые, км','40 000')}{fld('Мес.','48')}</div>
<div style="font-weight:600;font-size:14px;margin:16px 0 8px">Предупредить заранее за</div><div class="row2" style="grid-template-columns:1.4fr 1fr">{fld('км','500')}{fld('дней','7')}</div>
<div style="display:flex;align-items:center;gap:10px;margin:16px 0 4px"><div class="bx"></div>Последний раз делали</div>
<div style="display:flex;justify-content:flex-end;gap:26px;margin-top:18px;color:var(--pri);font-weight:600"><span>Отмена</span><span>Сохранить</span></div></div>'''
s2 = phone(top('План','Октавия') + seg_ + '<div style="height:10px"></div>' + body + nav('План') + dlg)
def hrow(a, b): return f'<div class="rec" style="padding:11px 14px"><div style="flex:1;min-width:0"><div class="nm mut">{a}</div><div class="sb">{b}</div></div><span class="lnk">Вернуть</span></div>'
s3 = phone(top('План','Октавия') + seg_ + '<div style="height:10px"></div>' + card(q('cog','#7C3AED','Ремень ГРМ','60 000 км или 5 лет'), q('air','#0D9488','Салонный фильтр','15 000 км или год'), q('cog','#E11D48','Тормозная жидкость','раз в 2 года')) + ADD + hid(2,'Свернуть') + card(hrow('Топливный фильтр','40 000 км или 4 года'), hrow('Масло в КПП','раз в 60 000 км')) + nav('План'))
L = [('1-plan','План · станет',s1), ('2-item','Нажали на пункт',s2), ('3-hidden','Скрытые открыты',s3)]
BH = H + 90
B = {f'V35-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34 + '.t1 .late{font-weight:600;font-size:13.5px;white-space:nowrap}')) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v35'}
c['notes']['v35t'] = {'kind': 'title1', 'maxW': 1570, 'text': 'V35: План — скрыть, удалить, без лишних кнопок', 'x': 0, 'y': -260, 'page': 'v35'}
for p in c['pages']:
    if p['id'] == 'v34': p['name'] = 'V34 · Мой гараж (сделано, 4.41.0)'
c['pages'] = [{'id': 'v35', 'name': 'V35 · План: скрыть и удалить'}] + [p for p in c['pages'] if p['id'] != 'v35']
c['launch'] = {'view': 'canvas', 'page': 'v35'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
