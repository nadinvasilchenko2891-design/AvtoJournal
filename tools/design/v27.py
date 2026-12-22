import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'  # генераторы и шаблоны — рядом, в репозитории
import json
src=open(HERE+'v25_base.py').read()
exec(src[:src.index('B={}')])
RED,ORG,GRN,BLU='#B42318','#B45309','#1B7F3B','#1565C0'

def pg(n,title,inner,note,navon=None,nav=True):
    h=page(n,title,inner,note)
    if navon: h=h.replace(f'<div class="nv">{navon}</div>',f'<div class="nv on">{navon}</div>')
    if not nav: h=h.replace(NAV,'')
    return h

def row(name,val,col,bar):
    return f'<div class="row"><div class="bar" style="background:{bar}"></div><span style="flex:1">{name}</span><b style="color:{col}">{val}</b></div>'

# плашка «Пример» над экраном демо-машины
DEMO='''<div style="margin:0 14px 10px;background:#FEF3C7;border:1px solid #F5C451;border-radius:14px;padding:9px 12px;display:flex;align-items:center;gap:8px"><span style="font-size:18px">🧪</span><div style="flex:1;font-size:13px;line-height:1.35"><b>Это пример</b> — данные ненастоящие.<br><span style="color:#7A5A00">Напоминаний о нём не будет.</span></div><span style="font-weight:700;color:#B42318;font-size:13px">Удалить</span></div>'''
def demotop(title,sub='Пример · Октавия'):
    q='<div style="width:34px;height:34px;border-radius:17px;background:#fff;border:1px solid #D0D5DD;display:flex;align-items:center;justify-content:center;font-weight:800;color:#1565C0">?</div>'
    return top(title,sub).replace('</div></div></div>',f'</div></div>{q}</div>',1)

hero='''<div class="hero" style="align-items:flex-start"><div style="width:52px;height:52px;border-radius:12px;background:#3B7DD8;flex:none"></div><div style="flex:1"><div style="font-size:12.5px;opacity:.85">Пробег</div><div style="font-size:24px;font-weight:800">~197 314 км</div><div style="font-size:12.5px;opacity:.9;line-height:1.45">≈1 200 км в месяц<br>запас ~199 км · заправка ≈ 24.12</div></div><span style="background:#ffffff26;border-radius:14px;padding:8px 12px;font-weight:700;font-size:13px">Обновить</span></div>'''
att='<div class="card"><div style="display:flex;align-items:center;margin-bottom:2px"><b style="flex:1;font-size:15px">Требует внимания</b><span class="chip red">2 просрочено</span></div>'+row('Антифриз','просрочено',RED,'#DC2626')+row('Масло в МКПП','просрочено',RED,'#DC2626')+row('Зелёная карта','через 5 дней',ORG,'#D97706')+'<div style="display:flex;align-items:center;padding-top:8px"><span class="chip grn">✓ ещё 9 в порядке</span><span style="flex:1"></span><span class="mut">показать</span></div></div>'
tiles='<div class="tiles"><div class="tile"><div class="tl">Декабрь</div><div class="tv">3 120 ₴</div><div class="ts mut">в ноябре 5 966 ₴</div></div><div class="tile"><div class="tl">Расход</div><div class="tv">5,9 л/100</div><div class="ts mut">в среднем</div></div></div>'
HOME=demotop('Главная')+DEMO+hero+att+tiles

def tour(step,total,x,y,w,h,text,bx,by,bw=300,last=False,r=16):
    """Затемнение со «светлым окном» над элементом + пузырь с текстом."""
    btn=('<span style="background:#1565C0;color:#fff;border-radius:12px;padding:8px 14px;font-weight:700">Добавить свою машину</span>' if last
         else '<span style="background:#1565C0;color:#fff;border-radius:12px;padding:8px 16px;font-weight:700">Дальше</span>')
    dots=''.join(f'<span style="width:7px;height:7px;border-radius:4px;background:{"#1565C0" if i==step else "#C9D3E0"};display:inline-block;margin-right:4px"></span>' for i in range(1,total+1))
    hole=f'<div style="position:absolute;left:{x}px;top:{y}px;width:{w}px;height:{h}px;border-radius:{r}px;box-shadow:0 0 0 2000px rgba(15,23,42,.62);outline:3px solid #FBBF24;z-index:5"></div>' if w else '<div style="position:absolute;inset:0;background:rgba(15,23,42,.62);z-index:5"></div>'
    bub=f'''<div style="position:absolute;left:{bx}px;top:{by}px;width:{bw}px;background:#fff;border-radius:16px;padding:13px 14px;z-index:6;box-shadow:0 8px 24px #0004;font-size:14px;line-height:1.4"><div class="mut" style="margin-bottom:4px">Шаг {step} из {total}</div>{text}<div style="display:flex;align-items:center;margin-top:12px;font-size:13.5px"><div style="flex:1">{dots}</div>{'' if last else '<span style="color:#526071;margin-right:14px">Пропустить</span>'}{btn}</div></div>'''
    return hole+bub

B={}
# 1 — первый запуск: выбор
welcome='''<div style="padding:70px 26px 0;text-align:center"><div style="width:92px;height:92px;border-radius:26px;background:#1565C0;margin:0 auto;display:flex;align-items:center;justify-content:center"><svg width="52" height="52" viewBox="0 0 24 24" fill="#fff">'''+icons['car']+'''</svg></div>
<div style="font-size:26px;font-weight:800;margin-top:22px">АвтоЖурнал</div>
<div style="font-size:15px;color:#526071;margin-top:8px;line-height:1.45">Расходы, ТО и документы машины —<br>в одном месте. Напомним вовремя.</div></div>
<div style="padding:44px 20px 0">
<div style="background:#1565C0;color:#fff;border-radius:18px;padding:16px 18px"><div style="font-size:17px;font-weight:800">Добавить свою машину</div><div style="font-size:13px;opacity:.9;margin-top:3px">3 шага · около минуты</div></div>
<div style="background:#fff;border:1.5px solid #C9D3E0;border-radius:18px;padding:16px 18px;margin-top:12px"><div style="font-size:17px;font-weight:800;color:#1565C0">Сначала посмотреть пример</div><div style="font-size:13px;color:#526071;margin-top:3px">Готовый журнал и короткая экскурсия.<br>Пример потом удаляется одной кнопкой.</div></div>
<div style="text-align:center;margin-top:22px;font-size:13.5px;color:#526071">Есть резервная копия? <b style="color:#1565C0">Загрузить</b></div></div>'''
B['V27-1-welcome.dc.html']=('Первый запуск: свою или пример',pg(1,'Первый запуск: свою или пример',welcome,
'Вместо пустого гаража — выбор из двух больших кнопок. Человек сам решает и <b>сразу понимает, что пример — не его данные</b>. Для тех, кто переставляет телефон, — ссылка «Загрузить копию».',nav=False))

# 2 — демо-машина: плашка «Пример»
B['V27-2-demo-home.dc.html']=('Пример: видно, что это пример',pg(2,'Пример: видно, что это пример',HOME,
'Сверху жёлтая плашка <b>«Это пример»</b> с кнопкой «Удалить». У примера <b>нет напоминаний и сводок</b> в Telegram, его траты не попадают в итоги гаража. Кнопка <b>«?»</b> вверху — пройти экскурсию ещё раз.','Главная'))

# 3..8 — экскурсия
T=6
B['V27-3-tour1.dc.html']=('Экскурсия 1: что сделать',pg(3,'Экскурсия 1: что сделать',HOME+tour(1,T,10,258,370,186,
'<b>Главное — сверху.</b> Что просрочено и что скоро. Нажмите на строку — откроется, что делать.',40,495),
'Затемняем экран, «светлое окно» — над одним местом, рядом 1–2 строки. Внизу точки шагов, «Дальше» и «Пропустить».','Главная'))
B['V27-4-tour2.dc.html']=('Экскурсия 2: добавить запись',pg(4,'Экскурсия 2: добавить запись',HOME+tour(2,T,164,766,62,62,
'<b>＋ — добавить запись.</b> Заправка, ТО, ремонт, мойка. Можно голосом или сфотографировать чек.',40,560,r=31),
'Самое важное действие в приложении — его показываем вторым.','Главная'))
B['V27-5-tour3.dc.html']=('Экскурсия 3: План',pg(5,'Экскурсия 3: План',HOME+tour(3,T,232,770,74,58,
'<b>План</b> — когда менять масло, ремень, антифриз. Считает по пробегу и сам напомнит.',40,560),
'Подсвечиваем вкладку в нижней панели — человек запоминает, где искать.','Главная'))
doc='''<div style="background:#fff;border-radius:14px;padding:11px 12px;margin:0 14px 8px;display:flex;gap:10px;align-items:center">'''+ic('doc','#D97706',38,10)+'''<div style="flex:1"><b style="font-size:15px">Зелёная карта</b><div class="mut">Арсенал Страхование · до 25.12</div></div><span class="chip" style="background:#B453091A;color:#B45309">5 дн.</span></div>'''
doc2='''<div style="background:#fff;border-radius:14px;padding:11px 12px;margin:0 14px 8px;display:flex;gap:10px;align-items:center">'''+ic('doc','#16A34A',38,10)+'''<div style="flex:1"><b style="font-size:15px">ОСАГО</b><div class="mut">Арсенал Страхование · до 28.02.2027</div></div><span class="chip" style="background:#1B7F3B1A;color:#1B7F3B">70 дн.</span></div>'''
DOCS=demotop('Документы')+DEMO+doc+doc2
B['V27-6-tour4.dc.html']=('Экскурсия 4: Документы',pg(6,'Экскурсия 4: Документы',DOCS+tour(4,T,10,126,370,66,
'<b>Документы</b> — страховка, техосмотр, права. Предупредим заранее, когда срок подходит к концу.',40,210),
'Шаг переключает экран сам — человеку ничего не надо искать.'))
part='''<div style="background:#fff;border-radius:14px;padding:11px 12px;margin:0 14px 8px;display:flex;gap:10px">'''+ic('gear','#7C3AED',38,10)+'''<div style="flex:1"><b style="font-size:15px">Натяжитель ремня</b><div style="font-size:12.5px">INA · 534 0368 10 · 1 шт.</div><div class="mut">16.05.2026 · 188 916 км</div></div><b style="font-size:15px">2 000 ₴</b></div>'''
part2='''<div style="background:#fff;border-radius:14px;padding:11px 12px;margin:0 14px 8px;display:flex;gap:10px">'''+ic('gear','#A16207',38,10)+'''<div style="flex:1"><b style="font-size:15px">Моторное масло</b><div style="font-size:12.5px">Castrol EDGE 5W-30 · 4,5 л</div><div class="mut">21.03.2026 · 186 562 км</div></div><b style="font-size:15px">2 290 ₴</b></div>'''
PARTS=demotop('Паспорт автомобиля')+DEMO+'<div style="padding:0 14px">'+seg(['Данные','Запчасти','Шины'],1)+'</div>'+part+part2
B['V27-7-tour5.dc.html']=('Экскурсия 5: артикул',pg(7,'Экскурсия 5: артикул',PARTS+tour(5,T,10,170,370,78,
'<b>Подержите палец на запчасти</b> — артикул скопируется. Вставьте его в сообщение магазину.',40,262),
'Скрытую возможность (долгое нажатие) показываем явно — сама её никто не найдёт.'))
B['V27-8-tour6.dc.html']=('Экскурсия 6: дальше — своя',pg(8,'Экскурсия 6: дальше — своя',HOME+tour(6,T,10,58,370,62,
'<b>Это был пример.</b> Добавьте свою машину — 3 шага. Пример уберёте кнопкой «Удалить» на жёлтой плашке.',40,140,last=True),
'Последний шаг ведёт к своей машине. Экскурсия показывается один раз; повторить — кнопка «?».','Главная'))

# 9 — после своей машины: убрать пример?
dlg='''<div style="position:absolute;inset:0;background:rgba(15,23,42,.45);z-index:5"></div><div style="position:absolute;left:28px;right:28px;top:300px;background:#fff;border-radius:22px;padding:20px;z-index:6;box-shadow:0 8px 24px #0004"><div style="font-size:19px;font-weight:800">Убрать пример?</div><div style="font-size:14px;color:#334155;margin-top:8px;line-height:1.45">Ваша машина добавлена. Пример «Октавия» больше не нужен — его можно удалить. Ваши записи не затронет.</div><div style="display:flex;justify-content:flex-end;gap:18px;margin-top:18px;font-weight:700"><span style="color:#526071">Оставить</span><span style="color:#B42318">Удалить пример</span></div></div>'''
garage=top('Мои автомобили')+'''<div style="padding:0 14px"><div style="background:#fff;border-radius:16px;padding:12px;margin-bottom:8px;display:flex;gap:10px;align-items:center">'''+ic('car','#1565C0',46)+'''<div style="flex:1"><b>Мой Passat</b><div class="mut">214 500 км</div></div></div><div style="background:#fff;border-radius:16px;padding:12px;display:flex;gap:10px;align-items:center;opacity:.8">'''+ic('car','#B45309',46)+'''<div style="flex:1"><b>Пример · Октавия</b><div class="mut">пример — не входит в итоги</div></div></div></div>'''+dlg
B['V27-9-remove.dc.html']=('Своя машина есть → убрать пример?',pg(9,'Своя машина есть → убрать пример?',garage,
'Как только человек добавил свою машину — один раз спрашиваем, убрать ли пример. «Оставить» — пример остаётся, но тихий и с плашкой.',nav=False))

for f,(ti,h) in B.items(): open('/home/claude/design/project/'+f,'w').write(h)
c=json.load(open('/home/claude/design/project/canvas.json'))
for i,(f,(ti,h)) in enumerate(B.items()):
    c['boards'][f]={'x':(i%5)*550,'y':(i//5)*1400,'w':470,'h':1180,'title':ti,'page':'v27'}
c['order']=list(B.keys())+[o for o in c['order'] if o not in B]
if not any(p['id']=='v27' for p in c['pages']):
    c['pages'].insert(0,{'id':'v27','name':'V27 · Пример и экскурсия (обсуждаем)'})
c['pages']=[p if p['id']!='v26' else {'id':'v26','name':'V26 · Эргономика (сделано, 4.28.0)'} for p in c['pages']]
c['notes']['v27t']={'kind':'title1','maxW':2670,'text':'V27: первый запуск, пример-машина и экскурсия — обсуждаем','x':0,'y':-260,'page':'v27'}
c['launch']={'view':'canvas','page':'v27'}
json.dump(c,open('/home/claude/design/project/canvas.json','w'),ensure_ascii=False,indent=1)
print('ok',len(B))
