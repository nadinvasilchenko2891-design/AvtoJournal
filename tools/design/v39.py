"""V39 (29.12.2026): простая покупка и «ещё не поставил» → на склад гаража, фото и деньги целы. Магазин и машина выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v38.py').read()
exec(s[:s.index("\nBH = H + 90")])
def act(i, c, a, b): return r(i, c, a, b, go=1)
one = 'grid-template-columns:1.25fr 1fr'; eq = 'grid-template-columns:1fr 1fr'
def pc(c, x=1, w=84): return f'<div style="width:{w}px;height:{w}px;border-radius:14px;background:{c};position:relative;display:flex;align-items:center;justify-content:center;color:#fff">{sv("gal",28)}' + ('<span style="position:absolute;right:5px;top:3px;font-size:15px">✕</span>' if x else '') + '</div>'
def pics(x=1, w=84): return f'<div style="display:flex;gap:10px">{pc("#64748B",x,w)}{pc("#94A3B8",x,w)}{pc("#7C8DA5",x,w)}</div>'
chipB = chip2.replace('Запчасти ▾', 'Покупка ▾')
def row(a, b): return f'<div style="background:#fff;border-radius:14px;box-shadow:0 1px 4px #0F1B2E1A;padding:13px 14px;display:flex;font-size:14.5px"><span class="mut" style="width:112px">{a}</span><b style="font-weight:600;flex:1">{b}</b><span class="mut">▸</span></div>'
def form(name, price, qty, brand, num, shop, when, tail): return chipB + (f'<div class="form" style="gap:12px">{fld("Что купили",name)}<div class="row2" style="{one}">{fld("Цена за всё, ₴",price)}{fld("Сколько",qty)}</div>'
  f'<div class="row2" style="{eq}">{fld("Производитель",brand)}{fld("Артикул",num)}</div>{fld("Магазин",shop,sv("drop",22))}{row("Когда",when)}{tail}</div>')
b1 = phone(top('Новая запись', 'Октавия') + form('', '', '1 шт.', '', '', '', '29.12.2026  00:20', row('Оплата', 'не указано') + f'<div>{FB}</div>') + bot('Сохранить запись'))
lay = ('<div style="background:#E7F0FF;border-radius:16px;padding:13px 14px;display:flex;gap:12px;align-items:center">' + ico('box', BLU, 38) +
  '<div style="flex:1"><div class="nm" style="font-weight:700">Ещё не поставили?</div><div class="sb" style="margin:0;white-space:normal">Убрать на склад гаража</div></div><span style="color:var(--pri);font-size:20px">›</span></div>')
b2 = phone(top('Запись', 'Октавия') + form('Термостат', '1 300', '1 шт.', 'MAHLE', 'TI 15 87', 'Автомир', '03.12.2026  17:10', f'{lay}<div>{pics()}</div>') + bot('Сохранить запись'))
def li(t): return f'<div style="display:flex;gap:10px;margin:9px 0;font-size:14.5px;line-height:1.35"><span style="color:#1B7F3B">{sv("check",19)}</span><span>{t}</span></div>'
b3 = phone(top('Запись', 'Октавия') + form('Термостат', '1 300', '1 шт.', 'MAHLE', 'TI 15 87', 'Автомир', '03.12.2026  17:10', lay) +
  '<div style="position:absolute;inset:0;background:#0F1B2E80"></div><div style="position:absolute;left:26px;right:26px;top:215px;background:#fff;border-radius:24px;padding:22px 20px 14px">'
  '<div style="font-size:19px;font-weight:700;margin-bottom:8px">Убрать термостат на склад?</div>'
  + li('Деталь, цена, магазин, дата и все 3 фото переедут в гараж.') + li('Из Журнала машины покупка уйдёт: пока деталь лежит, 1&nbsp;300&nbsp;₴ — трата гаража.') + li('Поставите на машину — запись и сумма вернутся к ней. Общая сумма не изменится.')
  + '<div style="display:flex;justify-content:flex-end;gap:26px;margin-top:14px;color:var(--pri);font-weight:700;font-size:15px;padding:8px 6px"><span>Отмена</span><span>Убрать на склад</span></div></div>')
kvs = (('Цена', '1 300 ₴'), ('Куплено', '03.12.2026, Автомир'), ('Подходит к', 'Октавия'), ('Где лежит', 'указать'))
b4 = phone(top('Термостат', 'MAHLE · TI 15 87') + f'<div style="margin:4px 16px 12px">{pics(0,100)}</div>'
  + card(''.join(f'<div class="rec" style="padding:11px 14px"><span class="mut" style="flex:1;font-size:14px">{a}</span><span class="nm">{b}</span></div>' for a, b in kvs))
  + h('Что с ней сделать') + card(act('wrench', BLU, 'Поставил на машину', 'деталь уйдёт в запись'), act('back', GRN, 'Вернул в магазин', 'деньги вернулись'), act('wallet', '#0284C7', 'Продал', 'впишете, за сколько'), act('box', '#64748B', 'Возврата нет', 'расход останется за гаражом')))
L = [('1-new', 'Новая покупка: только нужное', b1), ('2-record', 'Ваша запись: «Ещё не поставили?»', b2), ('3-ask', 'Что произойдёт', b3), ('4-stock', 'Деталь на складе', b4)]
BH = H + 90
B = {f'V39-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v39'}
c['notes']['v39t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V39: простая покупка и «ещё не поставил»', 'x': 0, 'y': -260, 'page': 'v39'}
c['pages'] = [{'id': 'v39', 'name': 'V39 · Простая покупка, «ещё не поставил»'}] + [p for p in c['pages'] if p['id'] != 'v39']
c['launch'] = {'view': 'canvas', 'page': 'v39'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
