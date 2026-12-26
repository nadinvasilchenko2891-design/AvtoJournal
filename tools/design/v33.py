"""V33 (26.12.2026): «Мои точки» и мастера. История — у мастера, адрес — отдельно. Имена, цены и карта выдуманные."""
import os, json
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v31.py').read()
exec(s[:s.index("R_, O_ = ")])
icons.update({
 'star':'<path d="M12 17.270L18.180 21l-1.640-7.030L22 9.240l-7.190-.610L12 2 9.190 8.630 2 9.240l5.460 4.730L5.820 21z"/>',
 'man':'<path d="M12 12c2.210 0 4-1.790 4-4s-1.790-4-4-4-4 1.790-4 4 1.790 4 4 4zm0 2c-2.670 0-8 1.340-8 4v2h16v-2c0-2.660-5.330-4-8-4z"/>',
 'pin':'<path d="M12 2C8.130 2 5 5.130 5 9c0 5.250 7 13 7 13s7-7.750 7-13c0-3.870-3.130-7-7-7zm0 9.500c-1.380 0-2.500-1.120-2.500-2.500s1.120-2.500 2.500-2.500 2.500 1.120 2.500 2.500-1.120 2.500-2.500 2.500z"/>',
 'call':'<path d="M6.620 10.790c1.440 2.830 3.760 5.140 6.590 6.590l2.200-2.200c.270-.270.670-.360 1.020-.240 1.120.370 2.330.570 3.570.570.550 0 1 .450 1 1V20c0 .550-.450 1-1 1-9.390 0-17-7.610-17-17 0-.550.450-1 1-1h3.500c.550 0 1 .450 1 1 0 1.250.200 2.450.570 3.570.110.350.030.740-.250 1.020l-2.200 2.200z"/>',
 'me':'<path d="M12 8c-2.210 0-4 1.790-4 4s1.790 4 4 4 4-1.790 4-4-1.790-4-4-4zm8.940 3A8.994 8.994 0 0 0 13 3.060V1h-2v2.060A8.994 8.994 0 0 0 3.060 11H1v2h2.060A8.994 8.994 0 0 0 11 20.940V23h2v-2.060A8.994 8.994 0 0 0 20.940 13H23v-2h-2.060zM12 19c-3.870 0-7-3.130-7-7s3.130-7 7-7 7 3.130 7 7-3.130 7-7 7z"/>',
})
MY, RUN, WELD, DIA = '#DB2777', '#2563EB', '#B45309', '#0F766E'
CSS33 = CSS31 + '''.t1 .map{position:absolute;left:0;right:0;top:112px;bottom:78px;background:#EEF2EA;overflow:hidden}.t1 .map>svg.bg{position:absolute;inset:0;width:100%;height:100%}
.t1 .pt{position:absolute;transform:translate(-50%,-50%);display:flex;flex-direction:column;align-items:center;gap:3px;font-size:12.5px;font-weight:600;white-space:nowrap}
.t1 .pt>i{width:38px;height:38px;border-radius:19px;background:#DB2777;color:#fff;border:3px solid #fff;box-shadow:0 2px 6px #0003;display:flex;align-items:center;justify-content:center;position:relative}
.t1 .pt u{position:absolute;right:-9px;top:-9px;min-width:20px;height:20px;border-radius:10px;background:#14213D;color:#fff;font:700 12px/20px Inter,sans-serif;text-align:center;text-decoration:none}
.t1 .pt span{background:#ffffffec;border-radius:7px;padding:2px 7px}.t1 .fl{position:absolute;background:#fff;border-radius:12px;box-shadow:0 2px 8px #0002;display:flex;align-items:center;justify-content:center}
.t1 .sheet{position:absolute;left:0;right:0;bottom:0;background:#fff;border-radius:26px 26px 0 0;padding:10px 0 18px;box-shadow:0 -6px 24px #0002}.t1 .grab{width:36px;height:4px;border-radius:2px;background:#CBD5E3;margin:0 auto 12px}
.t1 .lnk{color:var(--pri);font-weight:600;font-size:14px}.t1 .two{display:flex;gap:8px;margin:12px 16px 4px}.t1 .two button{flex:1;padding:0;height:46px}
.t1 .fld{height:54px}.t1 .drop{background:#fff;border-radius:16px;box-shadow:0 6px 22px #14213d26;overflow:hidden;margin-top:-6px}'''
def mp(pts, h=''):
    return f'''<div class="map" style="{h}"><svg class="bg" viewBox="0 0 360 554" preserveAspectRatio="xMidYMin slice" aria-hidden="true"><path d="M0 0h118L86 130 0 168z" fill="#D5E8CC"/><path d="M250 372l110-34v216H214z" fill="#BFDDF2"/><g stroke="#fff" fill="none" stroke-linecap="round"><path d="M-10 236L370 118M92-10l64 580M262-10l-34 390M-10 420l238-50" stroke-width="13"/><path d="M10 320l350-94M190-10l22 390M20 170l40 400M-10 66l380 14M310-10l20 350" stroke-width="6"/></g></svg>''' + ''.join(f'<div class="pt" style="left:{x}px;top:{y}px"><i>{sv(i,20)}{f"<u>{n}</u>" if n else ""}</i><span>{t}</span></div>' for x, y, i, t, n in pts) + '</div>'
def fch(on): return '<div class="fch" style="height:52px;align-items:center">' + ''.join(f'<button class="c {"on" if a==on else ""}">{sv("star",16) if a=="Мои" else ""}{a}</button>' for a in ('Мои','Все','АЗС','СТО','Шиномонтаж')) + '</div>'
PTS = [(92,96,'man','Гаражи, Болградская',3),(262,148,'man','Саша',0),(132,262,'fuel','АЗС у моста',0),(286,300,'star','Мойка самообслуж.',0),(88,390,'star','Мой гараж',0)]
m1 = phone(top('Карта','Демо · Октавия') + fch('Мои') + mp(PTS)
  + f'<div class="fl" style="right:12px;top:124px;height:38px;padding:0 13px;color:var(--pri);font-weight:600;font-size:14px">Список</div><div class="fl" style="right:12px;bottom:146px;width:46px;height:46px;color:var(--pri)">{sv("plus",24)}</div><div class="fl" style="right:12px;bottom:92px;width:46px;height:46px;color:var(--pri)">{sv("me",22)}</div><div class="fl" style="left:12px;bottom:92px;padding:9px 12px;font-size:13px">Моих точек: 5</div>' + nav(''))
def who(c, a, b, m, d): return f'<div class="rec">{ico("man",c,40)}<div style="flex:1;min-width:0"><div class="nm">{a}</div><div class="sb">{b}</div></div><div class="rt"><div class="sum">{m}</div><div class="sb">{d}</div></div></div>'
m2 = phone(top('Карта','Демо · Октавия') + fch('Мои') + mp([(180,72,'man','Гаражи, Болградская',3)])
  + f'''<div class="sheet"><div class="grab"></div><div style="padding:0 20px"><div style="font-size:20px;font-weight:700;letter-spacing:-.3px">Гаражи, Болградская</div><div class="sb" style="font-size:13.5px">1,2 км · моя точка · для всех машин</div></div>
<div class="h"><b>Кто здесь работает</b></div>{who(DIA,'Юра','диагностика','500 ₴','14.10.2026')}{who(WELD,'Витя','сварка','2 400 ₴','02.09.2026')}{who('#D97706','Коля','замена масла','600 ₴','21.03.2026')}
<div style="padding:8px 20px 2px" class="lnk">+ Добавить мастера</div><div class="h" style="margin-top:12px"><b>Раньше здесь был</b></div><div style="opacity:.72">{who(RUN,'Саша','ходовая · переехал в мае','4 100 ₴','12.02.2026')}</div>
<div class="two"><button class="p">Поехали</button><button class="s">Изменить точку</button></div></div>''')
def hist(a, b, m, w=''): return f'<div class="rec"><div style="flex:1;min-width:0"><div class="nm">{a}</div><div class="sb">{b}</div>' + (f'<div class="sb" style="color:#1B7F3B;font-weight:600">{w}</div>' if w else '') + f'</div><div class="sum">{m}</div></div>'
m3 = phone(top('Саша','ходовая · 3 работы, 9 300 ₴') + f'''<div class="two" style="margin-top:4px;margin-bottom:12px"><button class="p">{sv('call',18)}Позвонить</button><button class="s">{sv('pin',18)}Поехали</button></div>
<div class="card"><div class="rec">{ico('pin',MY,40)}<div style="flex:1"><div class="sb" style="margin:0">Где сейчас</div><div class="nm">Клушина, бокс 7</div></div><span class="lnk">Переехал</span></div></div>
<div class="h"><b>Что делал</b></div><div class="card">{hist('Передние стойки и опоры','05.11.2026 · 200 940 км','3 800 ₴','Гарантия на работу до 05.05.2027')}{hist('Рычаги передние','18.06.2026 · 193 200 км','1 400 ₴')}{hist('Ступичный подшипник','12.02.2026 · 186 050 км','4 100 ₴')}</div>
<div class="h"><b>Где работал раньше</b></div><div class="card"><div class="rec"><div style="flex:1"><div class="nm">Гаражи, Болградская</div><div class="sb">до мая 2026 · 1 работа</div></div></div></div>''' + nav(''))
m4 = phone(top('Ремонт','Демо · Октавия') + f'''<div class="form" style="gap:14px"><div class="fld"><small>Что сделали</small><b style="font-weight:500">Стойки стабилизатора</b></div>
<div class="row2"><div class="fld"><small>Работа, ₴</small><b style="font-weight:500">700</b></div><div class="fld"><small>Пробег, км</small><b style="font-weight:500">203 154</b></div></div>
<div class="fld" style="border:2px solid var(--pri)"><small style="color:var(--pri)">Кто делал</small><b style="font-weight:500">Са<span style="color:var(--pri);font-weight:300">|</span></b></div>
<div class="drop">{''.join(f'<div class="rec" style="padding:10px 12px">{ico("man",c,38)}<div style="flex:1"><div class="nm">{a}</div><div class="sb">{b}</div></div></div>' for c,a,b in ((RUN,'Саша','ходовая · Клушина, бокс 7'),('#7C3AED','Саша','электрик · Гагарина')))}<div class="rec" style="padding:12px;border-top:1px solid #E8EEF6"><div class="ic" style="width:38px;height:38px;border-radius:12px;background:#E4EDFF;color:#1A56BE">{sv('plus',22)}</div><div style="flex:1"><div class="nm" style="color:var(--pri);font-weight:600">Новый: «Са»</div><div class="sb">телефон и место можно добавить потом</div></div></div></div>
<div class="fld"><small>Гарантия на работу</small><b style="font-weight:500">6 месяцев</b>{sv('drop',24)}</div></div><div class="bot"><button class="p big">Сохранить</button></div>''')
L = [('V33-1-map','Карта · только мои точки',m1),('V33-2-point','Точка · несколько мастеров',m2),('V33-3-master','Мастер · история и «Переехал»',m3),('V33-4-record','Запись · «Кто делал»',m4)]
BH = H + 90
B = {f + '.dc.html': (t, wrap(1, t, head(t) + b, BH, css=CSS33)) for i, (f, t, b) in enumerate(L)}
for f, (t, h) in B.items(): open(OUT + f, 'w').write(h)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v33'}
c['notes']['v33t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V33: мои точки и мастера', 'x': 0, 'y': -260, 'page': 'v33'}
for p in c['pages']:
    if p['id'] == 'v32': p['name'] = 'V32 · План, иконка, виджет (сделано, 4.38.0)'
c['pages'] = [{'id': 'v33', 'name': 'V33 · Мои точки и мастера'}] + [p for p in c['pages'] if p['id'] != 'v33']
c['launch'] = {'view': 'canvas', 'page': 'v33'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
