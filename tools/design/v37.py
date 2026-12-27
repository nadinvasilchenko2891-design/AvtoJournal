"""V37 (28.12.2026): «По фото» — снять или взять из галереи; дата берётся со снимка. Данные выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v34.py').read()
exec(s[:s.index("OK_ = tag(")])
P = lambda d: f'<path d="{d}"/>'
icons.update({
 'mic': P('M12 14c1.660 0 3-1.340 3-3V5c0-1.660-1.340-3-3-3S9 3.340 9 5v6c0 1.660 1.340 3 3 3zm5.300-3c0 3-2.540 5.100-5.300 5.100S6.700 14 6.700 11H5c0 3.410 2.720 6.230 6 6.720V21h2v-3.280c3.280-.480 6-3.300 6-6.720h-1.700z'),
 'gal': P('M22 16V4c0-1.100-.900-2-2-2H8c-1.100 0-2 .900-2 2v12c0 1.100.900 2 2 2h12c1.100 0 2-.900 2-2zm-11-4l2.030 2.710L16 11l4 5H8l3-4zM2 6v14c0 1.100.900 2 2 2h14v-2H4V6H2z'),
 'cam2': P('M9 2L7.170 4H4c-1.100 0-2 .900-2 2v12c0 1.100.900 2 2 2h16c1.100 0 2-.900 2-2V6c0-1.100-.900-2-2-2h-3.170L15 2H9zm3 15c-2.760 0-5-2.240-5-5s2.240-5 5-5 5 2.240 5 5-2.240 5-5 5zm0-1.800a3.200 3.200 0 1 0 0-6.400 3.200 3.200 0 0 0 0 6.400z'),
 'gas': P('M19.770 7.230l.010-.010-3.720-3.720L15 4.560l2.110 2.110c-.940.360-1.610 1.260-1.610 2.330 0 1.380 1.120 2.500 2.500 2.500.360 0 .690-.080 1-.210v7.210c0 .550-.450 1-1 1s-1-.450-1-1V14c0-1.100-.900-2-2-2h-1V5c0-1.100-.900-2-2-2H6c-1.100 0-2 .900-2 2v16h10v-7.500h1.500v5c0 1.380 1.120 2.500 2.500 2.500s2.500-1.120 2.500-2.500V9c0-.690-.280-1.320-.730-1.770zM12 10H6V5h6v5zm6 0c-.550 0-1-.450-1-1s.450-1 1-1 1 .450 1 1-.450 1-1 1z'),
 'spd': P('M20.380 8.570l-1.230 1.850a8 8 0 0 1-.220 7.580H5.070A8 8 0 0 1 15.580 6.850l1.850-1.230A10 10 0 0 0 3.350 19a2 2 0 0 0 1.720 1h13.850a2 2 0 0 0 1.740-1 10 10 0 0 0-.270-10.440zm-9.790 6.840a2 2 0 0 0 2.830 0l5.660-8.490-8.490 5.660a2 2 0 0 0 0 2.830z'),
 'chat': P('M20 2H4c-1.100 0-2 .900-2 2v18l4-4h14c1.100 0 2-.900 2-2V4c0-1.100-.900-2-2-2zm0 14H5.200L4 17.200V4h16v12z'),
})
SKY = '#0EA5E9'
def bt(i, t): return f'<div style="flex:1;height:46px;border-radius:14px;border:1.5px solid #9DBEF2;color:var(--pri);font-weight:600;font-size:14.5px;display:flex;align-items:center;justify-content:center;gap:7px;background:#fff">{sv(i,19)}{t}</div>'
def pick(i, c, a, b): return f'<div style="padding:9px 20px"><div style="display:flex;align-items:center;gap:12px;margin-bottom:9px">{ico(i,c,36)}<div><div class="nm" style="font-weight:600">{a}</div><div class="sb" style="margin:0">{b}</div></div></div><div style="display:flex;gap:10px">{bt("cam2","Снять")}{bt("gal","Галерея")}</div></div>'
def srow(i, c, a, b): return f'<div style="display:flex;align-items:center;gap:14px;padding:9px 20px">{ico(i,c,40)}<div><div class="nm" style="font-weight:600">{a}</div><div class="sb" style="margin:0">{b}</div></div></div>'
LN = '<div style="height:1px;background:#DCE5F1;margin:7px 20px"></div>'
def tile(i, c, a, b): return f'<div style="flex:1;border:1px solid #DCE5F1;border-radius:14px;padding:10px;display:flex;gap:8px;align-items:center">{ico(i,c,30)}<div><div class="nm" style="font-weight:600;font-size:14px">{a}</div><div class="sb" style="margin:0;font-size:12.5px">{b}</div></div></div>'
home = top('Октавия', '202 887 км')
s1 = phone(home + '<div style="position:absolute;inset:0;background:#0F1B2E80"></div><div class="sheet" style="top:auto;bottom:0;padding-bottom:22px"><div class="grab"></div><div style="padding:0 20px 6px;font-size:17px;font-weight:700">Что записать?</div>'
  + srow('gas','#1B7F3B','Заправка','литры, сумма, пробег') + srow('wrench',BLU,'ТО, ремонт, покупка','работа, запчасти, коды ошибок') + LN
  + srow('mic',VIO,'Сказать голосом','«Заправил 40 литров дизеля на 2 200»') + LN
  + '<div style="background:#F1F6FF;padding:4px 0 6px">' + pick('spd',SKY,'Одометр','пробег с приборки') + pick('gas','#1B7F3B','Колонка, чек','литры и сумма') + '</div>' + LN
  + f'<div style="display:flex;gap:10px;padding:4px 20px 0">{tile("chat","#C2410C","Жалоба","стучит, тянет…")}{tile("oil","#B45309","Долив масла","сколько литров")}</div></div>')
chip = '<div style="margin:2px 16px 14px"><span style="display:inline-flex;gap:8px;align-items:center;background:#DDF1E1;color:#14532D;border-radius:14px;padding:9px 14px;font-weight:700">' + sv('gas',19) + 'Заправка ▾</span></div>'
PH = f'<div style="display:inline-flex;gap:8px;align-items:center;background:#E2EBFF;color:#1A4FC0;border-radius:16px;padding:13px 16px;font-weight:600;font-size:14.5px">{sv("cam2",19)}Колонка или чек — по фото</div>'
def mi(i, t): return f'<div style="display:flex;gap:14px;align-items:center;padding:13px 18px;font-size:15.5px;font-weight:500">{sv(i,22)}{t}</div>'
two = 'grid-template-columns:1.25fr 1fr'
s2 = phone(top('Новая запись') + chip + f'<div class="form" style="gap:13px"><div class="row2" style="{two}">{fld("Сумма, ₴","")}{fld("Литры","")}</div><div>{PH}</div>{fld("Пробег, км","202 887",sv("cam2",24))}{fld("АЗС","",sv("drop",22))}{fld("Бак","до полного")}{fld("Когда","28.12.2026  01:26")}</div>' + bot('Сохранить запись')
  + f'<div style="position:absolute;left:24px;top:256px;width:196px;background:#fff;border-radius:16px;box-shadow:0 8px 28px #0F1B2E40;padding:6px 0">{mi("cam2","Камера")}{mi("gal","Галерея")}</div>')
FL = 'background:#FFF9E2;border-color:#E5C55A'
s3 = phone(top('Новая запись') + chip + f'<div class="form" style="gap:13px"><div class="row2" style="{two}">{fld("Сумма, ₴","2 214,00",st=FL)}{fld("Литры","41,00",st=FL)}</div><div>{PH}</div>{fld("Пробег, км","",sv("cam2",24))}<div class="sb" style="margin:-7px 4px 0;white-space:normal">Впишите, сколько было на приборке 21.12</div>{fld("АЗС","",sv("drop",22))}{fld("Бак","до полного")}{fld("Когда","21.12.2026  18:40",st=FL)}<div class="sb" style="margin:-7px 4px 0;white-space:normal;color:#7A3E06">Дата с фото — проверьте</div></div>' + bot('Сохранить запись'))
s4 = phone(top('Новая запись') + chip + f'<div class="form" style="gap:13px"><div class="row2" style="{two}">{fld("Сумма, ₴","2 214,00",st=FL)}{fld("Литры","41,00",st=FL)}</div><div>{PH}</div>{fld("Пробег, км","202 887",sv("cam2",24))}{fld("АЗС","",sv("drop",22))}{fld("Бак","до полного")}{fld("Когда","28.12.2026  01:26")}<div class="sb" style="margin:-7px 4px 0;white-space:normal;color:#7A3E06">На фото нет даты, стоит сегодняшняя — проверьте</div></div>' + bot('Сохранить запись'))
th = lambda c: f'<div style="width:72px;height:72px;border-radius:12px;background:{c};display:flex;align-items:center;justify-content:center;color:#fff">{sv("car",30)}</div>'
sos = ''.join(f'<div style="flex:1;background:#B42318;color:#fff;border-radius:16px;height:58px;display:flex;flex-direction:column;align-items:center;justify-content:center"><b>{a}</b><span style="font-size:12px">{b}</span></div>' for a, b in (('112','Единый'),('103','Скорая'),('102','Полиция')))
s5 = phone(top('ДТП','Октавия') + f'<div style="margin:2px 16px 0;background:#FDE4E1;border-radius:16px;padding:12px"><div style="font-weight:600;font-size:14.5px;color:#7A1A12;margin-bottom:9px">Есть пострадавшие или опасность — сразу звоните</div><div style="display:flex;gap:8px">{sos}</div></div>'
  + h('Фото с места','2 фото') + f'<div style="display:flex;gap:10px;margin:0 16px 12px">{bt("cam2","Снять")}{bt("gal","Галерея")}</div><div style="display:flex;gap:8px;margin:0 16px">{th("#64748B")}{th("#94A3B8")}</div>'
  + '<div class="sb" style="margin:12px 20px 0;white-space:normal">Из галереи можно выбрать сразу несколько: например, фото от второго водителя.</div>')
L = [('1-sheet','＋ → По фото',s1), ('2-menu','Камера в самой записи',s2), ('3-date','Старое фото: дата со снимка',s3), ('4-nodate','На фото нет даты',s4), ('5-dtp','ДТП: фото с места',s5)]
BH = H + 90
B = {f'V37-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v37'}
c['notes']['v37t'] = {'kind': 'title1', 'maxW': 2670, 'text': 'V37: по фото — снять или взять из галереи', 'x': 0, 'y': -260, 'page': 'v37'}
for p in c['pages']:
    if p['id'] == 'v36': p['name'] = 'V36 · Скачать карту города (сделано, 4.43.0)'
c['pages'] = [{'id': 'v37', 'name': 'V37 · Фото из галереи'}] + [p for p in c['pages'] if p['id'] != 'v37']
c['launch'] = {'view': 'canvas', 'page': 'v37'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
