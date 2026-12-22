import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'  # генераторы и шаблоны — рядом, в репозитории
import re, json
src=open(HERE+'v24menu.html').read()
head=src[src.index('<helmet>'):src.index('</helmet>')+9]
icons={
'home':'<path d="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"/>',
'list':'<path d="M4 10.5c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm0-6c-.83 0-1.5.67-1.5 1.5S3.17 7.5 4 7.5 5.5 6.83 5.5 6 4.83 4.5 4 4.5zm0 12c-.83 0-1.5.68-1.5 1.5s.68 1.5 1.5 1.5 1.5-.68 1.5-1.5-.67-1.5-1.5-1.5zM7 19h14v-2H7v2zm0-6h14v-2H7v2zm0-8v2h14V5H7z"/>',
'cal':'<path d="M19,4h-1V2h-2v2H8V2H6v2H5C3.89,4,3.01,4.9,3.01,6L3,20c0,1.1,0.89,2,2,2h14c1.1,0,2-0.9,2-2V6C21,4.9,20.1,4,19,4z M19,20 H5V10h14V20z"/>',
'car':'<path d="M18.92 6.01C18.72 5.42 18.16 5 17.5 5h-11c-.66 0-1.21.42-1.42 1.01L3 12v8c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-1h12v1c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-8l-2.08-5.99zM6.5 16c-.83 0-1.5-.67-1.5-1.5S5.67 13 6.5 13s1.5.67 1.5 1.5S7.33 16 6.5 16zm11 0c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5zM5 11l1.5-4.5h11L19 11H5z"/>',
'gear':'<path d="M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.488.488 0 0 0-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.484.484 0 0 0-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z"/>',
'bars':'<rect height="11" width="4" x="4" y="9"/><rect height="7" width="4" x="16" y="13"/><rect height="16" width="4" x="10" y="4"/>',
'map':'<path d="M20.5 3l-.16.03L15 5.1 9 3 3.36 4.9c-.21.07-.36.25-.36.48V20.5c0 .28.22.5.5.5l.16-.03L9 18.9l6 2.1 5.64-1.9c.21-.07.36-.25.36-.48V3.5c0-.28-.22-.5-.5-.5zM15 19l-6-2.11V5l6 2.11V19z"/>',
'warn':'<path d="M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z"/>',
'doc':'<path d="M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z"/>',
'speed':'<path d="M20.38 8.57l-1.23 1.85a8 8 0 0 1-.22 7.58H5.07A8 8 0 0 1 15.58 6.85l1.85-1.23A10 10 0 0 0 3.35 19a2 2 0 0 0 1.72 1h13.85a2 2 0 0 0 1.74-1 10 10 0 0 0-.27-10.44zm-9.79 6.84a2 2 0 0 0 2.83 0l5.66-8.49-8.49 5.66a2 2 0 0 0 0 2.83z"/>',
}
def ic(name,bg,size=46,r=12):
    return f'<div style="width:{size}px;height:{size}px;border-radius:{r}px;background:{bg};display:flex;align-items:center;justify-content:center;flex:none"><svg width="22" height="22" viewBox="0 0 24 24" fill="#fff" aria-hidden="true">{icons[name]}</svg></div>'
NAV='<div class="nav"><div class="nv">Главная</div><div class="nv">Журнал</div><div class="plus">+</div><div class="nv">План</div><div class="nv">Меню</div></div>'
def top(title,sub=''):
    s=f'<div class="mut" style="font-size:12.5px">{sub}</div>' if sub else ''
    return f'<div class="top" style="padding:14px 10px 8px"><svg class="i" viewBox="0 0 24 24" aria-hidden="true"><path d="M15 18l-6-6 6-6"/></svg><div style="flex:1"><div style="font-size:21px;font-weight:600">{title}</div>{s}</div></div>'
def seg(items,on):
    out=''.join(f'<span style="flex:1;text-align:center;padding:7px 0;border-radius:9px;font-size:12.5px;font-weight:700;'+('background:#fff;color:#1565C0;box-shadow:0 1px 2px #0002' if i==on else 'color:#526071')+f'">{t}</span>' for i,t in enumerate(items))
    return f'<div style="margin-bottom:10px"><div style="display:flex;background:#E9EEF5;border-radius:11px;padding:3px;gap:3px">{out}</div></div>'
def kv(k,v,col='#14213D'):
    return f'<div style="display:flex;padding:7px 0;border-top:1px solid #EEF1F5;font-size:14px"><span style="flex:1">{k}</span><b style="color:{col}">{v}</b></div>'
def page(n,title,inner,note):
    return f'''<!doctype html>
<html lang="ru"><head><meta charset="utf-8"><title>{title}</title><script src="./support.js"></script></head>
<body><x-dc>{head}
<div style="width:470px;box-sizing:border-box;padding:30px 40px;background:#E8EEF6;font-family:Inter,sans-serif;color:#14213D"><div style="position:relative"><div class="lbl"><span style="display:inline-block;min-width:26px;height:26px;border-radius:13px;background:#14213D;color:#fff;text-align:center;line-height:26px;font-size:13px;margin-right:6px">{n}</span>{title}</div><div class="ph"><div style="flex:none">{inner}</div>{NAV}</div><div class="note">{note}</div></div></div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":470,"height":1180}}}}'>
class Component extends DCLogic {{ renderVals() {{ return {{}}; }} }}
</script>
</body></html>'''
B={}
# 1 menu
tiles=[('home','#1565C0','Главная','что сделать',0),('list','#1565C0','Журнал','все записи',0),('cal','#0E9F6E','План','регламент, бюджет',0),
('car','#B45309','Паспорт','данные, документы, шины',1),('gear','#EA580C','Запчасти','что, где, почём',1),('bars','#0891B2','Статистика','месяц, год, всё',0),
('map','#DC2626','Карта','АЗС, СТО рядом',0),('warn','#E11D48','На дороге','осмотр, ДТП, граница',0)]
t=''
for name,bg,ti,sub,hl in tiles:
    border='box-shadow:0 0 0 2px #EA580C;' if hl else ''
    t+=f'<div style="background:#fff;border-radius:16px;padding:14px 8px;text-align:center;display:flex;flex-direction:column;align-items:center;gap:7px;{border}">{ic(name,bg)}<b style="font-size:14px">{ti}</b><span class="mut" style="font-size:11.5px;line-height:1.3">{sub}</span></div>'
inner=top('Октавия','меню')+f'<div style="padding:4px 14px;display:grid;grid-template-columns:1fr 1fr 1fr;gap:10px">{t}</div><div class="mut" style="padding:10px 16px;font-size:12px">Нижнюю панель можно настроить, как и сейчас.</div>'
B['V25-1-menu.dc.html']=('Меню: 8 разделов, Запчасти отдельно',page(1,'Меню: 8 разделов, Запчасти отдельно',inner,
'Разница с V24 (обведено): <b>Запчасти</b> — свой раздел, на одно нажатие ближе. <b>Документы</b> переехали в Паспорт. Разделов всё так же 8. «Ситуации» → <b>«На дороге»</b> (или оставить старое название).'))
# 2 passport
docs=f'''<div style="background:#FDE7E7;border-radius:14px;padding:10px 12px;margin-bottom:10px;display:flex;gap:10px;align-items:center"><span class="chip red">!</span><div style="flex:1;font-size:13.5px"><b style="color:#B42318">Зелёная карта истекла</b><div class="mut">нужна для поездки за границу</div></div></div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><b>Документы</b>{kv('ОСАГО','до 14.03.2027 · 85 дн.')}{kv('Техпаспорт','без срока')}{kv('Права','до 2031')}{kv('Зелёная карта','истекла','#B42318')}</div>
<div style="border:1.5px dashed #98A2B3;border-radius:16px;padding:12px 0;text-align:center;font-weight:700;font-size:14px;color:#1565C0;margin:6px 0">+ Добавить документ</div>'''
inner=top('Паспорт','Skoda Octavia 2.0 TDI')+'<div style="padding:0 14px">'+seg(['Данные','Документы','Шины'],1)+docs+'</div>'
B['V25-2-passport.dc.html']=('Паспорт: Данные · Документы · Шины',page(2,'Паспорт: Данные · Документы · Шины',inner,
'Всё, что «записано за машиной», — в одном месте: характеристики, бумаги, шины. Сроки документов по-прежнему видны на Главной и приходят напоминаниями.'))
# 3 parts
def part(name,brand,price,line2,war=None,col='#EA580C'):
    w=f'<div style="font-size:12px;color:#1B7F3B;margin-top:2px">Гарантия до {war} — действует</div>' if war else ''
    return f'<div style="background:#fff;border-radius:14px;padding:10px 12px;margin-bottom:8px;display:flex;gap:10px">{ic("gear",col,38,10)}<div style="flex:1"><div style="display:flex"><b style="flex:1;font-size:14.5px">{name}</b><b style="font-size:14.5px">{price}</b></div><div style="font-size:12px">{brand}</div><div class="mut">{line2}</div>{w}</div></div>'
srch='<div style="background:#fff;border:1px solid #D0D5DD;border-radius:12px;padding:11px 12px;margin-bottom:10px;display:flex;gap:8px;align-items:center;color:#526071;font-size:14px"><svg class="i" viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>Артикул или название</div>'
plist=part('Масляный фильтр','MANN · арт. W 712/95','320 ₴','02.12.2026 · 186 400 км · магазин: АвтоМир')+part('Колодки передние','TRW · арт. GDB1550','1 450 ₴','15.10.2026 · 184 900 км · магазин: Exist','15.10.2027')+part('Свечи накала','Bosch Duraterm · 4 шт.','1 880 ₴','03.09.2026 · 183 700 км · магазин: АвтоМир')
inner=top('Запчасти','Skoda Octavia 2.0 TDI')+'<div style="padding:0 14px">'+srch+'<div class="sec" style="margin:4px 4px 8px">История покупок <span>3 шт. · 3 650 ₴</span></div>'+plist+'</div>'
B['V25-3-parts.dc.html']=('Запчасти — отдельный раздел',page(3,'Запчасти — отдельный раздел',inner,
'Экран тот же, что сейчас: поиск по артикулу, что купили, где, почём и до какого числа гарантия. Меняется только место — он остаётся в главном меню.'))
# 4 km
km=f'''<div style="background:#F0FDF4;border-radius:14px;padding:14px;margin-bottom:10px"><div style="display:flex;align-items:center;gap:10px">{ic("speed","#0E9F6E",40)}<div style="flex:1"><div class="mut">Цена километра в декабре</div><div style="font-size:24px;font-weight:800">3,93 ₴ за 1 км</div></div></div></div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><b>Как посчитано</b>{kv('Потратили за месяц','4 870 ₴')}{kv('Проехали за месяц','1 240 км')}{kv('4 870 ÷ 1 240','3,93 ₴','#0E9F6E')}</div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><b>Из чего складывается</b>{kv('Топливо','2,50 ₴/км')}{kv('Ремонт и запчасти','1,43 ₴/км')}{kv('В ноябре было','3,51 ₴/км','#B45309')}</div>
<div style="background:#E8F0FD;border-radius:14px;padding:12px;font-size:13px;line-height:1.45;color:#14213D">Поездка 300 км обойдётся примерно в <b>1 180 ₴</b> — с учётом не только бензина, но и износа машины.</div>'''
inner=top('Статистика','Skoda Octavia 2.0 TDI')+'<div style="padding:0 14px">'+seg(['Месяц','Год','Всё время'],0)+km+'</div>'
B['V25-4-km.dc.html']=('«Цена километра» — что это',page(4,'«Цена километра» — что это',inner,
'Все расходы на машину делим на пройденные километры. Видно, сколько на самом деле стоит ездить и дорожает ли машина. Это <b>новая</b> функция — предлагаю сделать её следующим шагом, отдельно от меню.'))
for f,(ti,h) in B.items(): open('/home/claude/design/project/'+f,'w').write(h)
# situations: retitle only
s=open(HERE+'v24sit.html').read()
open('/home/claude/design/project/V24-3-situations.dc.html','w').write(s)
c=json.load(open(HERE+'canvas_old.json'))
keep={'V24-3-situations.dc.html','V24-5-home.dc.html'}
old=[k for k in c['boards'] if k not in keep]
for k in old: del c['boards'][k]
for i,(f,(ti,h)) in enumerate(B.items()):
    c['boards'][f]={'x':i*550,'y':0,'w':470,'h':1180,'title':ti}
c['boards']['V24-3-situations.dc.html'].update(x=2200,y=0,title='На дороге (было «Ситуации»): без изменений')
c['boards']['V24-5-home.dc.html'].update(x=0,y=1500,title='Следующий шаг: Главная (из V24)')
c['order']=list(B)+['V24-3-situations.dc.html','V24-5-home.dc.html']
c['notes']={'t1':{'kind':'title1','maxW':2670,'text':'V25: меню 8 разделов — Запчасти отдельно','w':520,'x':0,'y':-260},
            't2':{'kind':'title1','maxW':470,'text':'Дальше','w':470,'x':0,'y':1240}}
json.dump(c,open('/home/claude/design/project/canvas.json','w'),ensure_ascii=False,indent=1)
print(old)
