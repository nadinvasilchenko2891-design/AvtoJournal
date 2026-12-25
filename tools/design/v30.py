"""V30 (25.12.2026): выбранный вид — вариант 1 «Чистый и светлый» + цветные плитки из варианта 2; светлая и тёмная тема."""
import os, json, re
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'
s = open(HERE + 'v29.py').read()
exec(s[:s.index('B = {}\n# сравнение кнопок')].replace('exec(src[', 'exec(src[', 1))
MIX = '''.t1 .tile:first-child{background:#DDF3FF;border:1.5px solid #B9E4FB;box-shadow:none}.t1 .tile:last-child{background:#DDF8E6;border:1.5px solid #B7EBC8;box-shadow:none}
.t1 .tile .mut,.t1 .tile .tl{color:#4A5A72}
'''
DARK = '''.t1{--ink:#E6EDF7;--mut:#AAB8CC;--pri:#7FB0FF;--bg:#0D1420;--line:#2C3A50}
.t1 .ph{border-color:#2C3A50}.t1 .hero{background:#1B4B9B;box-shadow:none}.t1 .hb{background:#DCE8FF}
.t1 .card,.t1 .nav,.t1 .fld{background:#182233;box-shadow:none}.t1 .fld{border-color:#41526D}
.t1 .st{background:#3A2230!important}.t1 .st b,.t1 .ar b[style*="B42318"]{color:#F87171!important}.t1 .ar b[style*="B45309"]{color:#FBBF24!important}
.t1 .tile:first-child{background:#103248;border-color:#1D4F6E}.t1 .tile:last-child{background:#123A26;border-color:#1F5C3C}.t1 .tile .mut,.t1 .tile .tl{color:#B9C8DA}
.t1 .ic{background:color-mix(in srgb,var(--c) 34%,#182233)!important;color:color-mix(in srgb,var(--c) 50%,white)}
.t1 .nv.on b{background:#1B3763}.t1 .fab,.t1 .p{background:#7FB0FF;color:#06142B;box-shadow:none}
.t1 .s{background:#1B3763;color:#BBD6FF}.t1 .x{color:#7FB0FF}.t1 .ty{background:#17452F;color:#8AD0A4}
.t1 b[style*="1B7F3B"]{color:#4ADE80!important}
'''
B = {}
for f, ti, fn, css in (('V30-1-home-light', 'Главная · светлая', home, T1 + MIX), ('V30-2-form-light', 'Заправка · светлая', form, T1 + MIX),
                       ('V30-3-home-dark', 'Главная · тёмная', home, T1 + MIX + DARK), ('V30-4-form-dark', 'Заправка · тёмная', form, T1 + MIX + DARK)):
    B[f + '.dc.html'] = (ti, wrap(1, ti, head(ti) + f'<div class="R t1">{fn(1)}</div>', 940, css=css))
for f, (ti, h) in B.items(): open(OUT + f, 'w').write(h)
c = json.load(open(OUT + 'canvas.json'))
c['order'] = list(B) + [k for k in c['order'] if k not in B]
for i, (f, (ti, _)) in enumerate(B.items()): c['boards'][f] = {'x': i * 550, 'y': 0, 'w': 470, 'h': 940, 'title': ti, 'page': 'v30'}
c['notes']['v30t'] = {'kind': 'title1', 'maxW': 2120, 'text': 'V30: выбранный вид — «Чистый» + цветные плитки', 'x': 0, 'y': -260, 'page': 'v30'}
c['pages'] = [{'id': 'v30', 'name': 'V30 · Новый вид (выбран, 4.36.0)'}] + [p for p in c['pages'] if p['id'] != 'v30']
c['launch'] = {'view': 'canvas', 'page': 'v30'}
json.dump(c, open(OUT + 'canvas.json', 'w'), ensure_ascii=False, indent=1)
