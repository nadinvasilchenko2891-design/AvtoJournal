"""V32 (26.12.2026): План — порядок в тексте; иконка и виджет в новом синем. «Сейчас» — настоящие экраны из робота (4.37.0)."""
import os, json
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v31.py').read()
exec(s[:s.index("R_, O_ = ")])
icons.update({
 'temp':'<path d="M15 13V5c0-1.660-1.340-3-3-3S9 3.340 9 5v8c-1.210.910-2 2.370-2 4 0 2.760 2.240 5 5 5s5-2.240 5-5c0-1.630-.790-3.090-2-4zm-4-8c0-.550.450-1 1-1s1 .450 1 1h-1v1h1v2h-1v1h1v2h-2V5z"/>',
 'oil':'<path d="M12 2c-5.330 4.550-8 8.480-8 11.800 0 4.980 3.800 8.200 8 8.200s8-3.220 8-8.200c0-3.320-2.670-7.250-8-11.800z"/>',
 'air':'<path d="M14.500 17c0 1.650-1.350 3-3 3s-3-1.350-3-3h2c0 .550.450 1 1 1s1-.450 1-1-.450-1-1-1H2v-2h9.500c1.650 0 3 1.350 3 3zM19 6.500C19 4.570 17.430 3 15.500 3S12 4.570 12 6.500h2c0-.830.670-1.500 1.500-1.500s1.500.670 1.500 1.500S16.330 8 15.500 8H2v2h13.500c1.930 0 3.500-1.570 3.500-3.500zm-.500 4.500H2v2h16.500c.830 0 1.500.670 1.500 1.500s-.670 1.500-1.500 1.500v2c1.930 0 3.500-1.570 3.500-3.500S20.430 11 18.500 11z"/>',
 'cog':icons['gear'],
})
RED, GRN, ORG = '#B42318', '#1B7F3B', '#B45309'
def pl(i, c, a, b, m, m2='', col=GRN, kit=''):
    return (f'<div class="rec">{ico(i,c,38)}<div style="flex:1;min-width:0"><div class="nm">{a}</div><div class="sb">{b}</div>' + (f'<div class="sb" style="color:var(--pri);margin:0">{kit}</div>' if kit else '')
            + f'</div><div class="rt"><div class="late" style="color:{col}">{m}</div>' + (f'<div class="sb">{m2}</div>' if m2 else '') + '</div></div>')
def one(a, b, m, col, done=0):
    box = f'<div style="width:20px;height:20px;border-radius:5px;margin:4px 8px;flex:none;' + ('background:#1A66E0;color:#fff">' + sv('check', 18) if done else 'border:2px solid #55657B">') + '</div>'
    return f'<div class="rec" style="padding-left:6px;gap:6px">{box}<div style="flex:1"><div class="nm" style="{"text-decoration:line-through;color:var(--mut)" if done else ""}">{a}</div><div class="sb">{b}</div></div><div class="late" style="color:{col}">{m}</div></div>'
chips = '<div class="fch"><button class="c on">Регламент</button><button class="c">Бюджет</button><button class="c">Жалобы · 1</button></div>'
plan1 = phone(top('План', 'Демо · Октавия') + chips + f'''<div class="h" style="margin-top:12px"><b>Регулярно</b><span class="cp" style="background:#FDEBEA;color:{RED}">2 просрочено</span></div>
<div class="card">{pl('temp','#0284C7','Антифриз','60 000 км или 4 года','на 17 193 км','',RED)}{pl('oil','#B45309','Масло в МКПП','раз в 90 000 км','на 12 593 км','',RED)}{pl('oil','#D97706','Моторное масло и масляный фильтр','15 000 км или год','до 21.03.2027','или ~3 969 км',GRN,'набор запчастей: 2')}{pl('air','#0D9488','Салонный фильтр','15 000 км или год','до 21.03.2027','или ~3 969 км')}{pl('air','#0D9488','Воздушный фильтр','30 000 км или 2 года','до 21.03.2028','или ~18 969 км')}{pl('fuel',F,'Топливный фильтр','30 000 км или 2 года','до 21.03.2028','или ~18 969 км')}{pl('cog','#7C3AED','Ремень ГРМ + помпа','120 000 км или 5 лет','до 10.06.2028','или ~42 807 км')}</div>''' + nav('План'))
plan2 = phone(top('План', 'Демо · Октавия') + chips + f'''<div class="card" style="margin-top:8px">{pl('cog','#7C3AED','Ремень ГРМ + помпа','120 000 км или 5 лет','до 10.06.2028','или ~42 807 км')}{pl('cog','#E11D48','Тормозная жидкость','раз в 2 года','до 21.03.2028')}</div>
<div class="h"><b>Один раз</b></div><div class="card">{one('Заменить огнетушитель (срок вышел)','до 20.12.2026','на 7 дн.',RED)}{one('Проверить развал после ямы','199 500 км','через ~1 907 км',GRN)}{one('Купить щётки дворников','до 15.10.2025','','',1)}</div>
<div style="display:flex;gap:8px;margin:16px"><button class="s" style="flex:1.3;padding:0">+ Добавить пункт</button><button class="s" style="flex:1;padding:0">+ Один раз</button></div><button class="s" style="margin:0 16px;width:328px;padding:0">Добавить недостающие типовые пункты</button>''' + nav('План'))
car = '<svg viewBox="0 0 48 48" width="{0}" height="{0}" fill="#fff" aria-hidden="true"><path d="M37.9,10.2C37.4,8.6 35.9,7.5 34.2,7.5L13.8,7.5C12.1,7.5 10.6,8.6 10.1,10.2L5,25v20c0,1.4 1.1,2.5 2.5,2.5h2.5c1.4,0 2.5,-1.1 2.5,-2.5v-2.5h23v2.5c0,1.4 1.1,2.5 2.5,2.5h2.5c1.4,0 2.5,-1.1 2.5,-2.5L43,25L37.9,10.2zM13.8,35c-2.1,0 -3.8,-1.7 -3.8,-3.8s1.7,-3.8 3.8,-3.8s3.8,1.7 3.8,3.8S15.9,35 13.8,35zM34.2,35c-2.1,0 -3.8,-1.7 -3.8,-3.8s1.7,-3.8 3.8,-3.8s3.8,1.7 3.8,3.8S36.3,35 34.2,35zM10,22.5l3.8,-11.2h20.4L38,22.5L10,22.5z"/></svg>'
def wid(name, bg, tx, r, rb, over):
    b = f'flex:1;height:36px;border-radius:{rb}px;background:#fff;color:{tx};font-weight:700;font-size:13px;display:flex;align-items:center;justify-content:center'
    return f'''<div style="font-weight:700;margin:0 0 12px">{name}</div><div style="display:flex;gap:18px;align-items:flex-start;margin-bottom:34px"><div style="width:84px;height:84px;border-radius:26px;background:{bg};display:flex;align-items:center;justify-content:center;flex:none">{car.format(54)}</div>
<div style="flex:1;background:{bg};color:#fff;border-radius:{r}px;padding:12px;font-family:Roboto,sans-serif"><div style="font-size:12px;opacity:.85">Демо · Октавия</div><div style="font-size:20px;font-weight:700">~197 593 км</div><div style="font-size:12px;margin-bottom:8px">Антифриз: {over}</div><div style="display:flex;gap:6px"><div style="{b}">Заправка</div><div style="{b}">+ Запись</div></div></div></div>'''
icon = '<div style="background:#fff;border-radius:22px;padding:22px">' + wid('Сейчас', '#1565C0', '#1565C0', 20, 12, 'просрочено') + wid('Станет', '#1A66E0', '#1A56BE', 24, 14, 'просрочено на 17 193 км') + '</div>'
def photo32(f): return f'<div style="display:flex;justify-content:center"><img src="./{f}" alt="Экран сейчас" style="width:360px;height:{H}px;object-fit:cover;object-position:bottom;border-radius:30px;border:1px solid #CBD5E3"></div>'
L = [('V32-1-plan-now','План · сейчас',photo32('v32-now-plan1.jpg')), ('V32-2-plan-new','План · станет',plan1), ('V32-3-plan2-now','План ниже · сейчас',photo32('v32-now-plan2.jpg')), ('V32-4-plan2-new','План ниже · станет',plan2), ('V32-5-icon','Иконка и виджет',icon)]
BH = H + 90
B = {f + '.dc.html': (t, wrap(1, t, head(t) + b, BH, css=CSS31 + '.t1 .late{font-weight:600;font-size:13.5px;white-space:nowrap}')) for f, t, b in L}
for f, (t, h) in B.items(): open(OUT + f, 'w').write(h)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v32'}
c['notes']['v32t'] = {'kind': 'title1', 'maxW': 2670, 'text': 'V32: План, иконка и виджет', 'x': 0, 'y': -260, 'page': 'v32'}
for p in c['pages']:
    if p['id'] == 'v31': p['name'] = 'V31 · Порядок в тексте (сделано, 4.37.0)'
c['pages'] = [{'id': 'v32', 'name': 'V32 · План, иконка, виджет (4.38.0)'}] + [p for p in c['pages'] if p['id'] != 'v32']
c['launch'] = {'view': 'canvas', 'page': 'v32'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
