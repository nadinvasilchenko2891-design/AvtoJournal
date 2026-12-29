"""V41 (29.12.2026): набранное не теряется — вопрос при «Назад» и черновик после закрытия приложения. Данные выдуманные."""
import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v40.py').read()
exec(s[:s.index("\nb1 = phone(")])
H31 = {'__file__': HERE + 'v31.py'}
t31 = open(HERE + 'v31.py').read()
exec(t31[:t31.index("\nhome2 = phone(")], H31)
ORG = '#C2410C'
def btn(t, bg, fg): return f'<div style="background:{bg};color:{fg};border-radius:16px;padding:14px;text-align:center;font-weight:700;font-size:15.5px;margin-top:9px">{t}</div>'
TH['Масло 5W-30'] = noph()
P2 = P[:2]
def lst2(): return ('<div style="background:#fff;border-radius:16px;box-shadow:0 1px 4px #0F1B2E1A;overflow:hidden">' + ''.join(part(*p) for p in P2) + MORE
  + '<div style="padding:13px 14px;background:#F3F7FD;display:flex;font-size:16px"><b style="flex:1">Итого</b><b>1 850 ₴</b></div></div>')
def buy(pre=''): return chipB + f'<div class="form" style="gap:11px">{pre}<div class="row2" style="{eq}">{fld("Магазин","Автомир",sv("drop",22))}{fld("Когда","29.12.2026")}</div>{seg(CAR)}{lst2()}{bill()}</div>'
b1 = phone(top('Новая запись', 'Октавия') + buy() + bot('Сохранить запись')
  + '<div style="position:absolute;inset:0;background:#0F1B2E80"></div><div style="position:absolute;left:26px;right:26px;top:225px;background:#fff;border-radius:24px;padding:22px 20px 18px">'
  '<div style="font-size:19px;font-weight:700">Сохранить запись?</div><div class="mut" style="font-size:14.5px;line-height:1.4;margin:8px 0 8px">Покупка: фильтр масляный, масло 5W-30<br><b style="color:var(--ink,#0F1B2E)">1 850 ₴</b> · 3 фото</div>'
  + btn('Сохранить', 'var(--pri)', '#fff') + btn('Продолжить ввод', '#E7F0FF', '#1A4FC0') + btn('Не сохранять', 'transparent', '#B42318') + '</div>')
draft = ('<div class="card" style="padding:13px 14px"><div style="display:flex;gap:12px;align-items:center">' + ico('cart', ORG, 40)
  + '<div style="flex:1;min-width:0"><div class="sb" style="margin:0;color:#B45309;font-weight:600">Незаконченная запись</div><div class="nm" style="font-weight:600;white-space:normal">Покупка: фильтр масляный, масло</div><div class="sb">1 850 ₴ · 3 фото · сегодня, 14:20</div></div></div>'
  '<div style="display:flex;gap:9px;margin-top:11px"><span style="flex:1;background:var(--pri);color:#fff;border-radius:14px;padding:11px;text-align:center;font-weight:700;font-size:14.5px">Продолжить</span><span style="background:#EEF2F8;color:#475569;border-radius:14px;padding:11px 18px;font-weight:600;font-size:14.5px">Удалить</span></div></div>')
hm = H31['home1']; cut = '<div class="card"><div class="st"'
assert hm.count(cut) == 1
b2 = hm.replace(cut, draft + cut)
b3 = phone(top('Новая запись', 'Октавия') + buy('<div style="background:#FFF1DC;color:#7C4A03;border-radius:14px;padding:10px 14px;font-size:13.5px;font-weight:600">Продолжаем с того места, где остановились</div>') + bot('Сохранить запись'))
b4 = base('Что записать?', '<div style="margin:0 16px 8px;background:#FFF1DC;border-radius:16px;padding:11px 14px;display:flex;gap:12px;align-items:center">' + ico('cart', ORG, 38)
  + '<div style="flex:1"><div class="nm" style="font-weight:700">Продолжить незаконченную</div><div class="sb" style="margin:0">Покупка · 1 850 ₴ · сегодня, 14:20</div></div><span style="color:#B45309;font-size:20px">›</span></div>'
  + srow('gas', GR, 'Заправка', 'литры, сумма, пробег') + srow('wrench', BLU, 'ТО, ремонт', 'работа, запчасти, коды ошибок') + srow(CART, VIOL, 'Покупка', 'на машину, в гараж или общий расход') + LN
  + f'<div style="display:flex;gap:10px;padding:6px 20px 0">{tile("chat","#C2410C","Жалоба","стучит, тянет…")}{tile("oil","#B45309","Долив масла","сколько")}</div>')
L = [('1-ask', 'Нажали «Назад»', b1), ('2-home', 'Приложение закрылось, открыли снова', b2), ('3-again', 'Нажали «Продолжить»', b3), ('4-plus', 'Окно «＋», пока есть черновик', b4)]
BH = H + 90
B = {f'V41-{f}.dc.html': (f'{i+1}. {t}', wrap(1, t, head(f'{i+1}. {t}') + b, BH, css=CSS34)) for i, (f, t, b) in enumerate(L)}
for f, (t, x) in B.items(): open(OUT + f, 'w').write(x)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (t, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': BH, 'title': t, 'page': 'v41'}
c['notes']['v41t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V41: набранное не теряется', 'x': 0, 'y': -260, 'page': 'v41'}
c['pages'] = [{'id': 'v41', 'name': 'V41 · Набранное не теряется'}] + [p for p in c['pages'] if p['id'] != 'v41']
c['launch'] = {'view': 'canvas', 'page': 'v41'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
