"""V36 (27.12.2026): «Скачать мой город» — карта ради «Моих точек», без интернета. Имена и карта выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v34.py').read()
exec(s[:s.index("OK_ = tag(")])
s = open(HERE + 'v33.py').read()
exec(s[s.index("def mp(pts"):s.index("m1 = phone(")])
icons.update({'down':'<path d="M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z"/>', 'map':'<path d="M20.500 3l-.160.030L15 5.100 9 3 3.360 4.900c-.210.070-.360.250-.360.480V20.500c0 .280.220.500.500.500l.160-.030L9 18.900l6 2.100 5.640-1.900c.210-.070.360-.250.360-.480V3.500c0-.280-.220-.500-.500-.500zM15 19l-6-2.110V5l6 2.110V19z"/>'})
def btns(up=0): return (f'<div class="fl" style="right:12px;top:124px;height:38px;padding:0 13px;color:var(--pri);font-weight:600;font-size:14px">Список</div>'
  + ''.join(f'<div class="fl" style="right:12px;bottom:{b+up}px;width:46px;height:46px;color:var(--pri)">{sv(i,23)}</div>' for i, b in (('down',200),('plus',146),('me',92))))
def pill(t, up=0): return f'<div class="fl" style="left:12px;bottom:{92+up}px;padding:9px 12px;font-size:13px">{t}</div>'
P3 = [(92,96,'man','Гаражи, Болградская',3),(262,166,'man','Саша',0),(120,250,'star','Мойка самообслуж.',0)]
s1 = phone(top('Карта','Октавия') + fch('Мои') + mp(P3) + btns(600)[:btns(600).index('<div class="fl" style="right:12px;bottom')]
  + f'''<div class="fl" style="left:12px;right:12px;bottom:90px;display:block;padding:18px;border-radius:22px;box-shadow:0 8px 28px #0003">
<div style="display:flex;gap:12px;align-items:center">{ico('map',BLU,46)}<div style="font-size:18px;font-weight:700;letter-spacing:-.3px">Скачать карту Измаила?</div></div>
<div style="font-size:14.5px;line-height:21px;color:#475467;margin:12px 0 14px">Город и 30 км вокруг. Ваши точки будут на карте сразу и без интернета. Скачать нужно один раз.</div>
<div style="display:flex;gap:8px"><button class="p" style="flex:1.2;height:48px;padding:0">Скачать</button><button class="s" style="flex:1;height:48px;padding:0">Не сейчас</button></div>
<div class="lnk" style="text-align:center;margin-top:14px">Другой город</div></div>''' + nav(''))
s2 = phone(top('Карта','Октавия') + fch('Мои') + mp(PTS) + btns()
  + f'''<div class="fl" style="left:12px;top:124px;width:214px;display:block;padding:10px 14px"><div style="font-size:13.5px;font-weight:600;display:flex;justify-content:space-between"><span>Скачиваю Измаил</span><span style="color:var(--pri)">62%</span></div>
<div style="height:5px;border-radius:3px;background:#E1E8F2;margin-top:8px"><div style="width:62%;height:5px;border-radius:3px;background:var(--pri)"></div></div></div>''' + pill('Моих точек: 5') + nav(''))
s3 = phone(top('Карта','Октавия') + fch('Мои') + mp(PTS) + btns()
  + '<div class="fl" style="left:12px;top:124px;padding:9px 13px;background:#14213D;color:#fff;font-size:13px;font-weight:600">Без интернета</div>' + pill('Моих точек: 5') + nav(''))
def city(a, b, act, c=BLU): return f'<div class="rec" style="padding:13px 14px">{ico("map",c,42)}<div style="flex:1;min-width:0"><div class="nm">{a}</div><div class="sb">{b}</div></div><span class="lnk" style="{"" if act != "Удалить" else f"color:{RED}"}">{act}</span></div>'
s4 = phone(top('Карты в телефоне','открываются без интернета') + '<div style="height:4px"></div>'
  + card(city('Измаил и 30 км вокруг','скачана 27.12.2026','Удалить'), city('Одесса и 30 км вокруг','скачана 14.09.2026','Удалить'))
  + '<button class="s" style="margin:14px 16px 0;width:328px;height:52px">+ Скачать ещё город</button>'
  + h('Обновить') + card(f'<div class="rec" style="padding:13px 14px"><div style="flex:1"><div class="nm">Карта Одессы старше 3 месяцев</div><div class="sb">могли появиться новые улицы</div></div><span class="lnk">Обновить</span></div>')
  + '<div class="hint" style="margin-top:16px">Ваши точки всегда в телефоне. АЗС, СТО и другие места по-прежнему приходят через интернет.</div>' + nav(''))
L = [('1-offer','Первый раз: предложение',s1), ('2-load','Скачивается',s2), ('3-offline','Без интернета',s3), ('4-maps','Кнопка со стрелкой: карты в телефоне',s4)]
BH = H + 90
B = {f'V36-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v36'}
c['notes']['v36t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V36: скачать карту города для «Моих точек»', 'x': 0, 'y': -260, 'page': 'v36'}
for p in c['pages']:
    if p['id'] == 'v35': p['name'] = 'V35 · План: скрыть и удалить (сделано, 4.42.0)'
c['pages'] = [{'id': 'v36', 'name': 'V36 · Скачать карту города'}] + [p for p in c['pages'] if p['id'] != 'v36']
c['launch'] = {'view': 'canvas', 'page': 'v36'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
