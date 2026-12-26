"""V34 (26.12.2026): «Мой гараж» (склад, купить, общие расходы) и выбор марки из списка. Машины, цены и имена выдуманные; суммы сходятся."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v33.py').read()
exec(s[:s.index("def mp(pts")])
icons.update({
 'box':'<path d="M20 2H4c-1 0-2 .9-2 2v3.010c0 .720.430 1.340 1 1.690V20c0 1.100 1.100 2 2 2h14c.900 0 2-.900 2-2V8.700c.570-.350 1-.970 1-1.690V4c0-1.100-1-2-2-2zm-5 12H9v-2h6v2zm5-7H4V4h16v3z"/>',
 'cart':'<path d="M7 18c-1.100 0-1.990.900-1.990 2S5.900 22 7 22s2-.900 2-2-.900-2-2-2zM1 2v2h2l3.600 7.590-1.350 2.450c-.160.280-.250.610-.250.960 0 1.100.900 2 2 2h12v-2H7.420c-.140 0-.250-.110-.250-.250l.030-.120.900-1.630h7.450c.750 0 1.410-.410 1.750-1.030l3.580-6.490A1.003 1.003 0 0 0 20 4H5.210l-.940-2H1zm16 16c-1.100 0-1.990.900-1.990 2s.890 2 1.990 2 2-.900 2-2-.900-2-2-2z"/>',
 'shop':'<path d="M20 4H4v2h16V4zm1 10v-2l-1-5H4l-1 5v2h1v6h10v-6h4v6h2v-6h1zm-9 4H6v-4h6v4z"/>',
 'tyre':'<path d="M12 2C6.480 2 2 6.480 2 12s4.480 10 10 10 10-4.480 10-10S17.520 2 12 2zm0 16c-3.310 0-6-2.690-6-6s2.690-6 6-6 6 2.690 6 6-2.690 6-6 6zm0-9c-1.660 0-3 1.340-3 3s1.340 3 3 3 3-1.340 3-3-1.340-3-3-3z"/>',
 'oil':'<path d="M12 2c-5.330 4.550-8 8.480-8 11.800 0 4.980 3.800 8.200 8 8.200s8-3.220 8-8.200c0-3.320-2.670-7.250-8-11.800z"/>',
 'note':'<path d="M3 18h12v-2H3v2zM3 6v2h18V6H3zm0 7h18v-2H3v2z"/>', 'cog':icons['gear'],
})
RED, GRN, ORG, BLU, VIO, PNK = '#B42318', '#1B7F3B', '#B45309', '#2563EB', '#7C3AED', '#DB2777'
CSS34 = CSS33 + '''.t1 .go{color:#8393A8;transform:rotate(-90deg)}.t1 .tag{display:inline-block;border-radius:8px;padding:3px 8px;font-size:12.5px;font-weight:600;margin-top:5px}
.t1 .rd{width:22px;height:22px;border-radius:11px;border:2px solid #8393A8;flex:none}.t1 .rd.on{border:7px solid var(--pri)}.t1 .bx{width:22px;height:22px;border-radius:6px;border:2px solid #8393A8;flex:none}
.t1 .hint{margin:0 16px 12px;padding:11px 14px;border-radius:14px;background:#E4EDFF;color:#1A3F86;font-size:13.5px;line-height:19px}.t1 .hint.g{background:#E6F4EA;color:#14532D}'''
def tag(t, bg, fg): return f'<span class="tag" style="background:{bg};color:{fg}">{t}</span>'
def r(i, c, a, b='', m='', m2='', t='', go=0, size=40):
    right = f'<div class="rt"><div class="sum">{m}</div>' + (f'<div class="sb">{m2}</div>' if m2 else '') + '</div>' if m else ''
    return f'<div class="rec">{ico(i,c,size)}<div style="flex:1;min-width:0"><div class="nm">{a}</div>' + (f'<div class="sb">{b}</div>' if b else '') + t + f'</div>{right}' + (f'<span class="go" style="display:flex">{sv("drop",22)}</span>' if go else '') + '</div>'
def card(*x): return '<div class="card">' + ''.join(x) + '</div>'
def h(a, b=''): return f'<div class="h"><b>{a}</b><span class="mut md">{b}</span></div>'
def fld(l, v, extra='', st=''): return f'<div class="fld" style="{st}"><small>{l}</small><b style="font-weight:500">{v}</b>{extra}</div>'
def bot(t): return f'<div class="bot"><button class="p big">{t}</button></div>'
def chips(on, *a): return '<div class="fch">' + ''.join(f'<button class="c {"on" if x == on else ""}">{x}</button>' for x in a) + '</div>'
def carrow(c, a, b, t, m): return f'<div class="card"><div class="rec" style="padding:12px">{ico("car",c,54)}<div style="flex:1;min-width:0"><div class="nm" style="font-weight:600;font-size:16px">{a}</div><div class="sb">{b}</div>{t}</div><div class="rt"><div class="sum">{m}</div><div class="sb">в декабре</div></div></div></div>'
OK_ = tag('✓ Всё в порядке', '#E6F4EA', GRN)
s1 = phone(f'''<div style="display:flex;align-items:center;padding:16px 20px 12px"><div style="flex:1"><div class="mut" style="font-size:13.5px;font-weight:600">Декабрь 2026</div><div style="font-size:26px;font-weight:700;letter-spacing:-.5px">Мои машины</div></div>{sv('gear',26)}</div>
<div class="card" style="padding:14px 16px;display:flex"><div style="flex:1.15"><div class="sb" style="margin:0">Потрачено в декабре</div><div style="font-size:23px;font-weight:700;white-space:nowrap">13 330 ₴</div><div class="sb">2 машины и гараж</div></div><div style="flex:1;border-left:1px solid #E8EEF6;padding-left:16px"><div class="sb" style="margin:0">Требует внимания</div><div style="font-weight:700;color:{RED};font-size:17px;line-height:28px">1 просрочено</div></div></div>
{carrow(BLU,'BMW чёрная','5 серия · 184 300 км',tag('● 1 просрочено','#FDEBEA',RED),'3 100 ₴')}{carrow('#64748B','BMW белая','5 серия · 171 940 км',OK_,'1 480 ₴')}
<button class="s" style="margin:0 16px;width:326px;height:50px">+ Добавить машину</button>
<div class="card" style="margin-top:14px;border:1.5px solid #CFE0FF"><div class="rec" style="padding:12px">{ico('home',PNK,54)}<div style="flex:1;min-width:0"><div class="nm" style="font-weight:600;font-size:16px">Мой гараж</div><div class="sb">4 детали · 3 купить</div>{tag('Вернуть до 02.01','#FFF1DC',ORG)}</div><div class="rt"><div class="sum">8 750 ₴</div><div class="sb">в декабре</div></div></div></div>''')
def sheet(t, search, val, rows): return f'''<div style="position:absolute;inset:0;background:#0F1B2E66"></div><div class="sheet" style="top:120px"><div class="grab"></div><div style="padding:0 20px 8px;font-size:20px;font-weight:700">{t}</div><div class="fld" style="margin:0 16px 6px;gap:10px">{sv('find',22)}<b style="font-weight:500;color:{"var(--ink)" if val else "var(--mut)"}">{val or search}</b></div>{rows}</div>'''
def ln(t, on=0): return f'<div style="padding:11px 20px;font-size:15.5px;font-weight:500;display:flex;{"color:var(--pri)" if on else ""}"><span style="flex:1">{t}</span>{sv("check",20) if on else ""}</div>'
def sm(t): return f'<div class="sb" style="padding:10px 20px 2px;margin:0;font-weight:600">{t}</div>'
under = top('Новая машина') + f'<div class="form" style="gap:14px">{fld("Марка","",sv("drop",24))}<div class="row2">{fld("Модель","",sv("drop",24))}{fld("Год","",sv("drop",24))}</div></div>'
s2 = phone(under + sheet('Марка', 'Поиск марки', '', sm('Частые') + ''.join(ln(x) for x in ('Volkswagen','Skoda','Renault','Opel','Ford','Toyota')) + sm('Все марки') + ''.join(ln(x) for x in ('Acura','Alfa Romeo','Audi'))))
s2b = phone(under + sheet('Модель Skoda', 'Поиск модели', 'актав', ln('Octavia') + ln('Octavia Tour') + ln('Octavia Scout') + f'<div style="padding:11px 20px;color:var(--pri);font-weight:500;display:flex;gap:10px">{sv("plus",22)}Вписать «актав»</div>'))
s2c = phone(top('Новая машина') + f'''<div class="form" style="gap:14px">{fld('Марка','Skoda',sv('drop',24))}<div class="row2">{fld('Модель','Octavia',sv('drop',24))}{fld('Год','2015',sv('drop',24))}</div>{fld('Название','Skoda Octavia')}{fld('Гос. номер','')}{fld('Пробег, км','202 887')}</div><div class="hint" style="margin-top:14px">Объём, комплектацию и остальное человек вписывает сам в «Характеристиках».</div>''' + bot('Сохранить'))
s3 = phone(top('Мой гараж','8 750 ₴ в декабре') + '<div style="height:4px"></div>' + card(r('box',BLU,'Склад','4 детали и шины','6 950 ₴','',tag('Вернуть до 02.01','#FFF1DC',ORG),1), r('cart',VIO,'Купить','3 в списке',go=1), r('wallet','#0284C7','Общие расходы','аренда, инструмент','2 650 ₴','в декабре',go=1))
  + h('Кто и где') + card(r('man',PNK,'Мастера','Саша, Юра, Витя, Коля',go=1), r('shop','#0F766E','Магазины','3 магазина',go=1), r('pin',PNK,'Мои точки','5 на карте',go=1))
  + h('Заметки','+ Добавить') + card(r('note','#64748B','Сторож гаражей','звонить после 20:00')))
s4 = phone(top('Склад','4 детали · 6 950 ₴', find=1) + chips('Лежит','Лежит','Шины','Ушло') + '<div style="height:10px"></div>'
  + card(r('box',ORG,'Датчик ABS задний','Bosch · 20.12.2026','900 ₴','',tag('Вернуть до 02.01','#FFF1DC',ORG)), r('cog',VIO,'Стойки передние','Sachs · для любой BMW','5 200 ₴','2 шт.'), r('box','#0D9488','Фильтр масляный','MANN · для любой BMW','640 ₴','2 шт.'), r('oil','#D97706','Масло 5W-30','Castrol · осталось от 5 л','210 ₴','0,7 л'))
  + h('Шины на хранении') + card(r('tyre','#475467','Летние Michelin','BMW чёрная · 225/55 R17','','',''), r('tyre','#475467','Летние Continental','BMW белая · 225/55 R17'))
  + '<button class="p" style="position:absolute;left:16px;right:16px;bottom:20px;height:52px">+ Положить на склад</button>')
s5 = phone(top('На склад') + f'''<div class="form" style="gap:13px">{fld('Что купили *','Стойки передние')}<div class="row2" style="grid-template-columns:1fr 1fr">{fld('Производитель','Sachs')}{fld('Артикул','290 948')}</div><div class="row2" style="grid-template-columns:1fr 1fr">{fld('Цена за всё, ₴','5 200')}{fld('Сколько','2 шт.',sv('drop',22))}</div>{fld('Магазин','Exist.ua',sv('drop',22))}
<div><div class="sb" style="margin:0 4px 6px">Подходит к (можно решить потом)</div><div style="display:flex;gap:8px"><button class="c on" style="min-height:38px">BMW чёрная</button><button class="c on" style="min-height:38px">BMW белая</button></div></div>{fld('Где лежит','Гараж, полка 2')}{fld('Можно вернуть до','не указано',sv('cal',20))}<button class="s" style="height:46px">{sv('cam',18)}Фото детали или чека</button></div>''' + bot('Положить'))
def act(i, c, a, b): return r(i, c, a, b, go=1)
s6 = phone(top('Датчик ABS задний','Bosch · 0 265 007 422') + f'<div class="hint" style="background:#FFF1DC;color:#7A3E06">Вернуть можно до 02.01.2027 (7&nbsp;дней)</div>'
  + card(''.join(f'<div class="rec" style="padding:11px 14px"><span class="mut" style="flex:1;font-size:14px">{a}</span><span class="nm">{b}</span></div>' for a, b in (('Цена','900 ₴'),('Куплено','20.12.2026, Exist.ua'),('Где лежит','Гараж, полка 1'),('Подходит к','не подошёл к чёрной'))))
  + h('Что с ней сделать') + card(act('wrench',BLU,'Поставил на машину','деталь уйдёт в запись'), act('back',GRN,'Вернул в магазин','деньги вернулись'), act('wallet','#0284C7','Продал','впишете, за сколько'), act('box','#64748B','Возврата нет','расход останется за гаражом'))
  + '<div style="margin:2px 22px;color:var(--pri);font-weight:600;font-size:14px">Изменить</div>')
s7 = phone(top('Поставить на машину','Стойки передние · Sachs') + '<div class="h" style="margin-top:2px"><b>На какую</b></div>'
  + card(f'<div class="rec" style="padding:12px 14px"><div class="rd on"></div><div style="flex:1"><div class="nm">BMW чёрная</div><div class="sb">184 300 км</div></div></div>', f'<div class="rec" style="padding:12px 14px"><div class="rd"></div><div style="flex:1"><div class="nm">BMW белая</div><div class="sb">171 940 км</div></div></div>')
  + f'''<div class="form" style="gap:13px"><div class="row2" style="grid-template-columns:1fr 1fr">{fld('Сколько поставили','2 из 2 шт.',sv('drop',22))}{fld('Пробег, км','184 300')}</div>{fld('Кто делал','Саша')}{fld('Работа, ₴','1 200')}</div>
<div class="hint g" style="margin-top:14px">В записи машины: 6 400 ₴ (детали 5 200 + работа 1 200).<br>В тратах за декабрь прибавится только работа: детали посчитаны при покупке.</div>''' + bot('Поставить'))
s8 = phone(top('ТО','BMW белая') + f'''<div class="form" style="gap:13px">{fld('Название работ','Замена масла и фильтра')}<div class="row2" style="grid-template-columns:1fr 1fr">{fld('Работа, ₴','400')}{fld('Пробег, км','171 940')}</div></div>
{h('Есть на складе')}<div class="card" style="border:1.5px solid #B7EBC8">''' + r('box','#0D9488','Фильтр масляный','MANN · лежит 2 шт.','<span class="lnk">✓ Взял 1</span>') + r('oil','#D97706','Масло 5W-30','Castrol · осталось 0,7 л','<span class="lnk">Взять</span>') + f'''</div>
{h('Запчасти')}{card(r('box','#0D9488','Фильтр масляный','MANN · со склада','320 ₴','1 шт.'))}<button class="s" style="margin:0 16px;height:46px">+ Запчасть</button><div class="h"><b>Итого</b><b>720 ₴</b></div>''' + bot('Сохранить запись'))
def buy(a, b, done=0): return f'<div class="rec" style="padding:11px 14px"><div style="flex:1"><div class="nm">{a}</div><div class="sb">{b}</div></div><span class="lnk">Купил</span></div>'
s9 = phone(top('Купить','3 в списке') + '<div style="height:4px"></div><div class="card">' + buy('Антифриз G12, 5 л','BMW чёрная · просрочен в Плане') + buy('Щётки дворников','BMW белая') + buy('Перчатки, ветошь','в гараж') + '</div>'
  + '<button class="s" style="margin:0 16px;width:326px;height:48px">+ Добавить</button><div class="hint" style="margin-top:16px">«Купил» спросит цену и положит на склад или сразу поставит на машину.</div>')
s10 = phone(top('Общие расходы','не относятся к одной машине') + h('Декабрь 2026','2 650 ₴') + card(r('home',PNK,'Аренда гаража','01.12.2026','1 200 ₴'), r('wrench',BLU,'Домкрат подкатной','12.12.2026 · инструмент','1 450 ₴')) + h('Ноябрь 2026','1 200 ₴') + card(r('home',PNK,'Аренда гаража','01.11.2026','1 200 ₴'))
  + '<button class="p" style="position:absolute;left:16px;right:16px;bottom:20px;height:52px">+ Расход</button>')
L = [('1-cars','Мои машины',s1),('2-brand','Марка',s2),('2b-model','Модель',s2b),('2c-form','Марка, модель, год выбраны',s2c),('3-garage','Мой гараж',s3),('4-stock','Склад',s4),('5-add','Положить на склад',s5),('6-item','Деталь · не подошла',s6),('7-install','Поставить на машину',s7),('8-service','ТО · «Есть на складе»',s8),('9-buy','Купить',s9),('10-costs','Общие расходы',s10)]
BH = H + 90
B = {f'V34-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i % 6 * 550, 'y': i // 6 * (BH + 90), 'w': 470, 'h': BH, 'title': t, 'page': 'v34'}
c['notes']['v34t'] = {'kind': 'title1', 'maxW': 2670, 'text': 'V34: «Мой гараж» и марка из списка', 'x': 0, 'y': -260, 'page': 'v34'}
for p in c['pages']:
    if p['id'] == 'v33': p['name'] = 'V33 · Мои точки и мастера (сделано, 4.39.0)'
c['pages'] = [{'id': 'v34', 'name': 'V34 · Мой гараж'}] + [p for p in c['pages'] if p['id'] != 'v34']
c['launch'] = {'view': 'canvas', 'page': 'v34'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
