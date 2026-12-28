"""V38 (28.12.2026): окно «Что записать?» без голоса и чтения по фото; «Покупка» — на машину, в гараж, общий расход. Данные выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v37.py').read()
exec(s[:s.index("BH = H + 90")])
def base(title, body, back=0):
    t = (sv('back', 22) if back and 'back' in icons else ('<span style="font-size:20px">←</span>' if back else ''))
    return phone(home + '<div style="position:absolute;inset:0;background:#0F1B2E80"></div><div class="sheet" style="top:auto;bottom:0;padding-bottom:26px"><div class="grab"></div>'
      f'<div style="padding:0 20px 8px;font-size:17px;font-weight:700;display:flex;align-items:center;gap:12px">{t}{title}</div>' + body + '</div>')
CART, VIOL = 'cart', '#7C3AED'
a1 = base('Что записать?', srow('gas', GR, 'Заправка', 'литры, сумма, пробег') + srow('wrench', BLU, 'ТО, ремонт', 'работа, запчасти, коды ошибок')
  + srow(CART, VIOL, 'Покупка', 'на машину, в гараж или общий расход') + LN
  + f'<div style="display:flex;gap:10px;padding:6px 20px 0">{tile("chat","#C2410C","Жалоба","стучит, тянет…")}{tile("oil","#B45309","Долив масла","сколько")}</div>')
a2 = base('Куда покупку?', srow('car', '#0F766E', 'На эту машину', 'Октавия · расход пойдёт на неё') + srow('box', BLU, 'В гараж, на склад', 'поставлю потом')
  + srow('wallet', SKY, 'Общий расход', 'не деталь: инструмент, перчатки'), back=1)
two = 'grid-template-columns:1.25fr 1fr'
FB = f'<div style="display:inline-flex;gap:8px;align-items:center;background:#E2EBFF;color:#1A4FC0;border-radius:16px;padding:13px 16px;font-weight:600;font-size:14.5px">{sv("cam2",19)}Фото или файл</div>'
def pic(c): return f'<div style="width:84px;height:84px;border-radius:14px;background:{c};position:relative;display:flex;align-items:center;justify-content:center;color:#fff">{sv("gal",28)}<span style="position:absolute;right:5px;top:3px;font-size:15px">✕</span></div>'
PICS = f'<div style="display:flex;gap:10px">{pic("#64748B")}{pic("#94A3B8")}{pic("#7C8DA5")}</div>'
a3 = phone(top('Новая запись') + chip + f'<div class="form" style="gap:12px"><div class="row2" style="{two}">{fld("Сумма, ₴","")}{fld("Литры","")}</div><div class="sb" style="margin:-7px 4px 0">в прошлый раз 70,00 ₴</div>{fld("Пробег, км","202 887")}{fld("АЗС","",sv("drop",22))}{fld("Бак","до полного")}{fld("Когда","28.12.2026  17:20")}<div>{FB}</div>{PICS}</div>' + bot('Сохранить запись'))
chip2 = '<div style="margin:2px 16px 14px"><span style="display:inline-flex;gap:8px;align-items:center;background:#EDE7FE;color:#4C1D95;border-radius:14px;padding:9px 14px;font-weight:700">' + sv(CART, 19) + 'Запчасти ▾</span></div>'
a4 = phone(top('Новая запись', 'Октавия') + chip2 + f'<div class="form" style="gap:12px">{fld("Что купили","Щётки стеклоочистителя")}{fld("Сумма, ₴","640")}{fld("Магазин","Автомир",sv("drop",22))}{fld("Когда","28.12.2026  17:20")}{fld("Оплата","не указано")}<div>{FB}</div></div>' + bot('Сохранить запись'))
L = [('1-sheet', 'Окно «＋»', a1), ('2-where', 'Покупка: куда её?', a2), ('3-fuel', 'Заправка: вручную, несколько фото', a3), ('4-car', 'Покупка на эту машину', a4)]
BH = H + 90
B = {f'V38-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v38'}
c['notes']['v38t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V38: записываем вручную, «Покупка» в окне «＋»', 'x': 0, 'y': -260, 'page': 'v38'}
for p in c['pages']:
    if p['id'] == 'v37': p['name'] = 'V37 · Фото из галереи (чтение по фото убираем)'
c['pages'] = [{'id': 'v38', 'name': 'V38 · Окно «＋»: вручную и Покупка (сделано, 4.45.0)'}] + [p for p in c['pages'] if p['id'] != 'v38']
c['launch'] = {'view': 'canvas', 'page': 'v38'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
