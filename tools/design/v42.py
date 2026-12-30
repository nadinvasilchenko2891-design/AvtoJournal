"""V42 (30.12.2026): пробег только настоящий — последний вписанный; прикидка нужна лишь для вопроса. Данные выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v41.py').read()
exec(s[:s.index("\nORG = ")])
R_, O_ = H31['R_'], H31['O_']; row, rec, nav, F = H31['row'], H31['rec'], H31['nav'], H31['F']
def hero(km, a, b=''): return f'<div class="hero"><div class="av">{sv("car",30)}</div><div style="flex:1;min-width:0;font-size:12.5px;line-height:18px">Пробег<div class="num" style="white-space:nowrap;line-height:30px">{km}</div>{a}{"<br>" + b if b else ""}</div><button class="hb" style="padding:0 11px">Обновить</button></div>'
ok = '<div class="card"><div class="st" style="background:#E6F4EA"><div class="bang" style="background:#16A34A">✓</div><div style="flex:1"><b style="color:#1B7F3B">Всё в порядке</b><div class="sm">Срочных дел нет</div></div><b class="md" style="color:#1B7F3B;font-weight:600">План →</b></div></div>'
tiles = f'<div class="tiles"><div class="tile"><div class="tl sm">{ico("wallet","#0284C7",26)}Декабрь</div><div class="num">6 980 ₴</div><div class="mut sm">записей: 6</div></div><div class="tile"><div class="tl sm">{ico("fuel",F,26)}Расход</div><div class="num">6,1 л/100</div><div class="mut sm">в среднем</div></div></div>'
last = '<div class="h"><b>Последние записи</b><span class="md" style="color:var(--pri);font-weight:600">Все →</span></div><div class="card">' + rec('fuel', F, 'Заправка', '30.12.2026 · 41 л · 203 154 км', '2 214 ₴') + rec('rcpt', '#64748B', 'Огнетушитель', '11.12.2026', '750 ₴') + '</div>'
b1 = phone(top('Октавия') + hero('203 154 км', 'вписан сегодня', '≈ 1 400 км в месяц') + ok + tiles + last + nav('Главная'))
chipT = f'<div style="margin:2px 16px 14px"><span style="display:inline-flex;gap:8px;align-items:center;background:#DCE8FF;color:#1A4FC0;border-radius:14px;padding:9px 14px;font-weight:700">{sv("wrench",19)}ТО ▾</span></div>'
b2 = phone(top('Новая запись', 'Октавия') + chipT + f'<div class="form" style="gap:13px">{fld("Что сделали","Замена масла и фильтров")}<div class="row2" style="{eq}"><div>{fld("Сумма, ₴","2 400")}</div>'
  f'<div>{fld("Пробег, км","")}<div class="mut" style="font-size:13px;margin:5px 0 0 14px">Последний: 203 154</div></div></div>{fld("Кто делал","Гараж Саши",sv("drop",22))}{fld("Когда","30.12.2026  14:20")}<div>{FB}</div></div>' + bot('Сохранить запись'))
ask = ('<div class="card" style="padding:13px 14px"><div style="display:flex;gap:12px;align-items:center">' + ico('oil', '#B45309', 40)
  + '<div style="flex:1;min-width:0"><div class="nm" style="font-weight:700;white-space:normal">Возможно, скоро менять масло</div><div class="sb">По вписанному пробегу ещё 1 300 км. Уточните, сколько на приборе сейчас.</div></div></div>'
  '<div style="background:#E7F0FF;color:#1A4FC0;border-radius:14px;padding:11px;text-align:center;font-weight:700;font-size:14.5px;margin-top:11px">Вписать пробег</div></div>')
b3 = phone(top('Октавия') + hero('203 154 км', 'вписан 33 дня назад', 'обновите') + ask + tiles.replace('6 980 ₴', '0 ₴').replace('записей: 6', 'трат пока нет') + last.replace('30.12.2026', '27.11.2026').replace('11.12.2026', '14.11.2026') + nav('Главная'))
note = ('<div style="margin:18px 14px 0;background:#fff;border-radius:24px;padding:16px;box-shadow:0 4px 18px #0F1B2E22"><div style="display:flex;align-items:center;gap:8px;font-size:12.5px;color:#5B6B82">'
  + f'<span style="width:22px;height:22px;border-radius:11px;background:var(--pri);color:#fff;display:inline-flex;align-items:center;justify-content:center">{sv("car",14)}</span>АвтоЖурнал · сейчас</div>'
  '<div style="font-weight:700;font-size:15.5px;margin-top:9px">Октавия: какой сейчас пробег?</div><div style="font-size:14px;line-height:1.4;margin-top:4px;color:#334155">Возможно, скоро менять масло. Последний вписанный пробег: 203 154 км, 33 дня назад.</div>')
inp = '<div style="display:flex;gap:8px;margin-top:12px"><span style="flex:1;background:#EEF2F8;border-radius:20px;padding:11px 16px;font-size:14.5px;font-weight:600">204 380</span><span style="background:var(--pri);color:#fff;border-radius:20px;padding:11px 16px;font-weight:700;font-size:14.5px">➤</span></div></div>'
sb = lambda t: f'<div class="mut" style="margin:26px 20px 0;font-size:13.5px">{t}</div>'
b4 = phone('<div style="position:absolute;inset:0;background:#D5E0F2"></div><div style="position:relative">' + '<div style="text-align:center;padding:44px 0 6px"><div style="font-size:52px;font-weight:300;color:#0F1B2E">9:00</div><div style="color:#334155">Среда, 30 декабря</div></div>'
  + note + '<div style="color:var(--pri);font-weight:700;font-size:14.5px;margin-top:13px">Ввести пробег</div></div>' + sb('Нажали «Ввести пробег», приложение открывать не нужно:').replace('class="mut"', '') + note.replace('margin:18px', 'margin:10px') + inp + '</div>')
L = [('1-home', 'Главная: только настоящий пробег', b1), ('2-record', 'Новая запись: поле пустое', b2), ('3-old', 'Давно не вписывали', b3), ('4-note', 'Уведомление спрашивает', b4)]
BH = H + 90
B = {f'V42-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v42'}
c['notes']['v42t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V42: пробег только настоящий', 'x': 0, 'y': -260, 'page': 'v42'}
c['pages'] = [{'id': 'v42', 'name': 'V42 · Пробег только настоящий'}] + [p for p in c['pages'] if p['id'] != 'v42']
c['launch'] = {'view': 'canvas', 'page': 'v42'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
