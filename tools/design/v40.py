"""V40 (29.12.2026): покупка нескольких деталей — всё на машину, всё в гараж или частями. Магазин и машина выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v39.py').read()
exec(s[:s.index("\nb1 = phone(")])
CAR, BOX, MIX = 'На машину', 'В гараж', 'По-разному'
def seg(on): return ('<div><div class="mut" style="font-size:13px;margin:0 0 6px 4px">Куда детали</div><div style="display:flex;background:#E6ECF5;border-radius:14px;padding:4px">' + ''.join(
  f'<span style="flex:1;text-align:center;padding:10px 2px;border-radius:11px;font-size:14px;font-weight:{700 if x==on else 500};' + ('background:#fff;color:var(--pri);box-shadow:0 1px 4px #0F1B2E22' if x == on else 'color:#5B6B82') + f'">{x}</span>' for x in (CAR, BOX, MIX)) + '</div></div>')
def to(w):
    bg, fg, ic = ('#E7F0FF', '#1D5FD6', 'car') if w == CAR else ('#FDF0DC', '#8A5200', 'box')
    return f'<span style="display:inline-flex;align-items:center;gap:6px;background:{bg};color:{fg};border-radius:12px;padding:9px 12px;font-size:13.5px;font-weight:700">{sv(ic,17)}{w} ⇄</span>'
def th(c, w=46, n=0): return (f'<div style="width:{w}px;height:{w}px;border-radius:11px;background:{c};position:relative;flex:none;display:flex;align-items:center;justify-content:center;color:#fff">{sv("gal",20)}'
  + (f'<span style="position:absolute;right:-5px;top:-5px;background:#1D5FD6;border-radius:9px;font-size:11px;font-weight:700;padding:2px 6px">{n}</span>' if n else '') + '</div>')
def noph(w=46): return f'<div style="width:{w-3}px;height:{w-3}px;border-radius:11px;border:1.5px dashed #A9BEDF;flex:none;display:flex;align-items:center;justify-content:center;color:#5B7FB5">{sv("cam",20)}</div>'
TH = {'Фильтр масляный': th('#64748B', n=2), 'Масло 5W-30': noph(), 'Свечи зажигания': th('#B08968', n=1)}
def bill(n=1): return ('<div style="background:#fff;border-radius:16px;box-shadow:0 1px 4px #0F1B2E1A;padding:11px 14px;display:flex;align-items:center;gap:12px">' + (th('#8FA3BF') if n else noph()) + '<div style="flex:1"><b class="nm">Чек и общие фото</b><div class="mut" style="font-size:13px">ко всей покупке</div></div><span style="color:var(--pri);font-weight:700">+ Фото</span></div>')
def part(n, d, p, w=None): return (f'<div style="padding:11px 14px;border-top:1px solid #E8EDF4;display:flex;gap:12px;align-items:center">{TH[n]}<div style="flex:1;min-width:0"><div style="display:flex;gap:10px"><b class="nm" style="flex:1;white-space:normal">{n}</b><b>{p}</b></div>'
  f'<div style="display:flex;align-items:center;margin-top:3px"><span class="mut" style="flex:1;font-size:13.5px">{d}</span>{to(w) if w else ""}</div></div></div>')
P = [('Фильтр масляный', 'MANN · W712', '350 ₴'), ('Масло 5W-30', '5 л · Castrol', '1 500 ₴'), ('Свечи зажигания', '4 шт. · NGK', '900 ₴')]
MORE = '<div style="padding:14px;border-top:1px solid #E8EDF4;color:var(--pri);font-weight:700;font-size:15px">+ Ещё деталь</div>'
def lst(ws, total='2 750 ₴', more=MORE): return ('<div style="background:#fff;border-radius:16px;box-shadow:0 1px 4px #0F1B2E1A;overflow:hidden;margin-top:-1px">' + ''.join(part(*p, w) for p, w in zip(P, ws)) + more
  + f'<div style="padding:13px 14px;background:#F3F7FD;display:flex;font-size:16px"><b style="flex:1">Итого</b><b>{total}</b></div></div>')
def many(on, ws, extra=''): return chipB + (f'<div class="form" style="gap:11px"><div class="row2" style="{eq}">{fld("Магазин","Автомир",sv("drop",22))}{fld("Когда","29.12.2026")}</div>{seg(on)}{lst(ws, more='' if extra else MORE)}{extra}{bill()}</div>')
one1 = '<div style="border:1.5px dashed #A9BEDF;border-radius:14px;padding:13px;text-align:center;color:var(--pri);font-weight:700;font-size:15px">+ Ещё деталь</div>'
b1 = phone(top('Новая запись', 'Октавия') + form('Фильтр масляный', '350', '1 шт.', 'MANN', 'W712', 'Автомир', '29.12.2026  14:20', one1 + f'<div>{FB}</div>') + bot('Сохранить запись'))
dlg = ('<div style="position:absolute;inset:0;background:#0F1B2E80"></div><div style="position:absolute;left:22px;right:22px;top:190px;background:#fff;border-radius:24px;padding:22px 18px 12px">'
  '<div style="font-size:19px;font-weight:700;margin-bottom:14px">Деталь</div><div style="display:flex;flex-direction:column;gap:11px">'
  + fld('Что купили', 'Свечи зажигания') + f'<div class="row2" style="{one}">{fld("Цена за всё, ₴","900")}{fld("Сколько","4 шт.")}</div><div class="row2" style="{eq}">{fld("Производитель","NGK")}{fld("Артикул","")}</div>'
  f'<div style="display:flex;gap:10px;align-items:center">{th("#B08968",64)}<div style="width:61px;height:61px;border-radius:13px;border:1.5px dashed #A9BEDF;display:flex;align-items:center;justify-content:center;color:var(--pri)">{sv("cam",26)}</div><span class="mut" style="font-size:13.5px;line-height:1.3">Фото этой<br>детали</span></div></div>'
  '<div style="display:flex;justify-content:flex-end;gap:22px;margin-top:14px;color:var(--pri);font-weight:700;font-size:15px;padding:8px 4px"><span>Готово</span><span>Готово и ещё одну</span></div></div>')
b2 = phone(top('Новая запись', 'Октавия') + many(CAR, [None]*3) + bot('Сохранить запись') + dlg)
b3 = phone(top('Новая запись', 'Октавия') + many(CAR, [None]*3) + bot('Сохранить запись'))
b4 = phone(top('Новая запись', 'Октавия') + many(MIX, [CAR, CAR, BOX]) + bot('Сохранить: 2 на машину, 1 в гараж'))
hint = '<div style="background:#E7F0FF;border-radius:14px;padding:11px 14px;font-size:13.5px;line-height:1.35">Свечи уйдут на склад: 900 ₴ станут тратой гаража. В записи останется 1 850 ₴.</div>'
b5 = phone(top('Запись', 'Октавия') + many(MIX, [CAR, CAR, BOX], hint) + bot('Сохранить: 1 в гараж'))
def big(c, t=''): return f'<div style="width:84px;height:84px;border-radius:14px;background:{c};display:flex;align-items:center;justify-content:center;color:#fff">{sv("gal",28)}</div>'
def grp(t, d, cs): return f'<div style="background:#fff;border-radius:16px;box-shadow:0 1px 4px #0F1B2E1A;padding:13px 14px"><b class="nm">{t}</b><div class="mut" style="font-size:13px;margin:2px 0 10px">{d}</div><div style="display:flex;gap:10px">{"".join(big(c) for c in cs)}</div></div>'
b6 = phone(top('Свечи зажигания', 'NGK · 4 шт.') + '<div class="form" style="gap:13px">' + grp('Фото детали', 'только свечи', ['#B08968']) + grp('Чек', 'копия, чтобы вернуть или по гарантии', ['#8FA3BF']) + '</div>'
  + '<div style="margin-top:14px">' + card(''.join(f'<div class="rec" style="padding:11px 14px"><span class="mut" style="flex:1;font-size:14px">{a}</span><span class="nm">{b}</span></div>' for a, b in (('Цена', '900 ₴'), ('Куплено', '29.12.2026, Автомир'), ('Подходит к', 'Октавия')))) + '</div>')
L = [('1-one', 'Одна деталь: почти как сейчас', b1), ('2-add', 'Добавляете детали одну за другой', b2), ('3-all', 'Всё на машину (или всё в гараж)', b3), ('4-mix', 'Часть на машину, часть в гараж', b4), ('5-later', 'Передумали потом: та же запись', b5), ('6-stock', 'Свечи на складе: своё фото и чек', b6)]
BH = H + 90
B = {f'V40-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v40'}
c['notes']['v40t'] = {'kind': 'title1', 'maxW': 3220, 'text': 'V40: несколько деталей в одной покупке', 'x': 0, 'y': -260, 'page': 'v40'}
c['pages'] = [{'id': 'v40', 'name': 'V40 · Несколько деталей в покупке'}] + [p for p in c['pages'] if p['id'] != 'v40']
c['launch'] = {'view': 'canvas', 'page': 'v40'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
