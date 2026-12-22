import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'  # генераторы и шаблоны — рядом, в репозитории
import json
src=open(HERE+'v27.py').read()
exec(src[:src.index('\nB={}')])

def step(label,stp,total,x,y,w,h,text,bx,by,bw=300,r=16,last=False):
    dots=''.join(f'<span style="width:7px;height:7px;border-radius:4px;background:{"#1565C0" if i==stp else "#C9D3E0"};display:inline-block;margin-right:4px"></span>' for i in range(1,total+1))
    hole=f'<div style="position:absolute;left:{x}px;top:{y}px;width:{w}px;height:{h}px;border-radius:{r}px;box-shadow:0 0 0 2000px rgba(15,23,42,.62);outline:3px solid #FBBF24;z-index:5"></div>'
    btn='Готово ✓' if last else 'Дальше'
    bub=f'''<div style="position:absolute;left:{bx}px;top:{by}px;width:{bw}px;background:#fff;border-radius:16px;padding:13px 14px;z-index:6;box-shadow:0 8px 24px #0004;font-size:14px;line-height:1.4"><div style="color:#1565C0;font-weight:700;font-size:12.5px;margin-bottom:4px">{label} · шаг {stp} из {total}</div>{text}<div style="display:flex;align-items:center;margin-top:12px;font-size:13.5px"><div style="flex:1">{dots}</div><span style="color:#526071;margin-right:14px">Закрыть</span><span style="background:#1565C0;color:#fff;border-radius:12px;padding:8px 16px;font-weight:700">{btn}</span></div></div>'''
    return hole+bub

def card(inner,extra=''):
    return f'<div style="background:#fff;border-radius:16px;padding:12px 14px;margin:0 14px 10px;{extra}">{inner}</div>'

B={}
# 1 — список тем
TOP=[('Заправка и расход','#EA580C','4 шага',True),('План и напоминания','#0E9F6E','4 шага',True),('Документы и сроки','#D97706','3 шага',False),
('Запчасти и артикулы','#7C3AED','3 шага',False),('Куда уходят деньги','#0891B2','4 шага',False),('Копия и новый телефон','#1565C0','4 шага',False),
('Telegram: напоминания и сводка','#229ED9','3 шага',False),('На дороге: ДТП, граница','#E11D48','3 шага',False),('Карта: АЗС и СТО','#DC2626','2 шага',False)]
rows=''
for i,(t,c,n,done) in enumerate(TOP):
    mark='<span style="color:#1B7F3B;font-weight:800;font-size:18px">✓</span>' if done else '<span style="color:#98A2B3;font-size:20px">›</span>'
    rows+=f'<div style="display:flex;align-items:center;gap:12px;padding:10px 0;border-top:{"none" if i==0 else "1px solid #EEF1F5"}"><div style="width:10px;height:36px;border-radius:5px;background:{c}"></div><div style="flex:1"><b style="font-size:15px">{t}</b><div class="mut" style="font-size:12.5px">{n} · {"изучено" if done else "около минуты"}</div></div>{mark}</div>'
sheet=f'''<div style="position:absolute;inset:0;background:rgba(15,23,42,.45);z-index:5"></div>
<div style="position:absolute;left:0;right:0;bottom:0;top:96px;background:#F6F8FB;border-radius:24px 24px 0 0;z-index:6;padding:10px 18px 0">
<div style="width:40px;height:4px;border-radius:2px;background:#C9D3E0;margin:0 auto 12px"></div>
<div style="font-size:21px;font-weight:800">Что умеет АвтоЖурнал</div>
<div class="mut" style="font-size:13px;margin:3px 0 10px">Короткие экскурсии на примере. Выберите любую.</div>
<div style="background:#E8F0FD;border-radius:12px;padding:9px 12px;display:flex;align-items:center;gap:10px;margin-bottom:10px"><div style="flex:1"><div style="font-size:13px;font-weight:700">Изучено 2 из 9</div><div style="height:6px;background:#fff;border-radius:3px;margin-top:5px"><div style="width:22%;height:6px;background:#1565C0;border-radius:3px"></div></div></div></div>
<div style="background:#fff;border-radius:16px;padding:4px 14px">{rows}</div>
<div style="text-align:center;margin-top:12px;font-size:13.5px;color:#1565C0;font-weight:700">↺ Знакомство (6 шагов) ещё раз</div></div>'''
B['V28-1-topics.dc.html']=('«?» → Что умеет АвтоЖурнал',pg(1,'«?» → Что умеет АвтоЖурнал',HOME+sheet,
'Кнопка <b>«?»</b> на примере (и в Настройках для своей машины) открывает список тем. Каждая — 2–4 шага, около минуты. Пройденные — с галочкой. Знакомство из 6 шагов остаётся первым, как сейчас.','Главная'))

# 2 — Заправка, шаг 1: «+» → Заправка
SHEET='''<div style="position:absolute;inset:0;background:rgba(15,23,42,.35);z-index:3"></div><div style="position:absolute;left:0;right:0;bottom:0;background:#F6F8FB;border-radius:24px 24px 0 0;z-index:4;padding:12px 0 70px">
<div style="font-size:17px;font-weight:700;padding:4px 20px 8px">Что записать?</div>'''
def srow(c,t,s): return f'<div style="display:flex;gap:12px;align-items:center;padding:9px 20px"><div style="width:40px;height:40px;border-radius:12px;background:{c}"></div><div><b style="font-size:15px">{t}</b><div class="mut" style="font-size:12.5px">{s}</div></div></div>'
SHEET+=srow('#EA580C','Заправка','литры, сумма, пробег')+srow('#1565C0','ТО, ремонт, покупка','работа, запчасти, коды ошибок')+'<div style="height:1px;background:#E4E7EC;margin:6px 20px"></div>'+srow('#7C3AED','Сказать голосом','«Заправил 40 литров дизеля на 2 260»')+srow('#0EA5E9','По фото','одометр, колонка или чек заправки')+'</div>'
B['V28-2-fuel1.dc.html']=('Тема «Заправка»: 1. Как записать',pg(2,'Тема «Заправка»: 1. Как записать',HOME+SHEET+step('Заправка',1,4,8,528,374,272,
'<b>Три способа записать заправку.</b> Скажите голосом: «заправил 40 литров на 2 260» — или сфотографируйте чек, цифры подставятся сами.',40,330),
'Тема сама открывает нужный экран и подсвечивает. Человек ничего не ищет — только читает и жмёт «Дальше».','Главная'))

# 3 — Заправка, шаг 2: «до полного»
def fld(l,v,hl=False): return f'<div style="border:1px solid #D0D5DD;border-radius:10px;padding:7px 12px;margin-bottom:9px;background:#fff"><div class="mut" style="font-size:11.5px">{l}</div><div style="font-size:15.5px;font-weight:600">{v}</div></div>'
FORM=demotop('Заправка')+DEMO+'<div style="padding:0 14px">'+fld('Дата','21.12.2026')+fld('Пробег, км','197 380')+'<div style="display:flex;gap:9px"><div style="flex:1">'+fld('Литры','40,0')+'</div><div style="flex:1">'+fld('Сумма, ₴','2 260')+'</div></div>'+fld('АЗС','ОККО, Измаил')+'<div style="background:#fff;border-radius:12px;padding:11px 12px;display:flex;align-items:center"><span style="flex:1;font-size:14.5px">Бак</span><b style="color:#1B7F3B">✓ до полного</b></div></div>'
B['V28-3-fuel2.dc.html']=('Тема «Заправка»: 2. «До полного»',pg(3,'Тема «Заправка»: 2. «До полного»',FORM+step('Заправка',2,4,10,356,370,46,
'<b>«До полного» — важная галочка.</b> Расход считается между двумя полными баками. Заправили не до полного — снимите её, расход не исказится.',40,470),
'Объясняем, <b>зачем</b> галочка, а не только где она. Это частая причина «странного расхода».'))

# 4 — Заправка, шаг 3: результат
REP=demotop('Заправка сохранена')+DEMO+card('<b style="font-size:16px">Участок 680 км</b>'+kv('Расход','5,9 л/100 км','#1B7F3B')+kv('Топливо на 1 км','3,32 ₴')+kv('В прошлый раз','6,1 л/100 км'))+card('<div style="font-size:13.5px;line-height:1.45">Расход в норме. Если на одном участке он вдруг сильно выше или ниже — на Главной появится подсказка: возможно, пропущена заправка.</div>','background:#E8F0FD')
B['V28-4-fuel3.dc.html']=('Тема «Заправка»: 3. Что приложение посчитает',pg(4,'Тема «Заправка»: 3. Что приложение посчитает',REP+step('Заправка',3,4,10,124,370,170,
'<b>Всё считается само:</b> расход, цена километра, сравнение с прошлым разом. Вам — только литры, сумма и пробег.',40,460),
'Шаг 4 (не нарисован): «Цены по АЗС — в Статистике, видно, где дешевле» → переход в Статистику.'))

# 5 — План, шаг 1
def prow(n,st,col,ev):
    return f'<div style="display:flex;gap:10px;align-items:center;padding:10px 0;border-top:1px solid #EEF1F5"><div style="width:6px;height:34px;border-radius:3px;background:{col}"></div><div style="flex:1"><b style="font-size:14.5px">{n}</b><div style="font-size:12.5px;color:{col};font-weight:600">{st}</div><div class="mut" style="font-size:12px">{ev}</div></div></div>'
PLAN=demotop('План')+DEMO+'<div style="padding:0 14px">'+seg(['Регламент','Бюджет','Жалобы'],0)+'</div>'+card('<div style="display:flex;align-items:center;margin-bottom:2px"><b style="flex:1">Регламент</b><span class="chip red">2 просрочено</span></div>'+prow('Моторное масло','через 2 100 км','#1B7F3B','каждые 10 000 км или 12 мес.')+prow('Антифриз','просрочено на 3 мес.','#B42318','каждые 5 лет')+prow('Ремень ГРМ','через 41 000 км','#1B7F3B','каждые 120 000 км'))
B['V28-5-plan1.dc.html']=('Тема «План»: 1. Как читать',pg(5,'Тема «План»: 1. Как читать',PLAN+step('План',1,4,24,208,342,58,
'<b>Каждая строка — что, когда и как часто.</b> Зелёное — в порядке, жёлтое — скоро, красное — пора. Считается по пробегу и по времени: что наступит раньше.',40,470),
'Шаг 2: «Чего нет — добавьте: + Добавить пункт; для разовых дел — „Один раз“». Шаг 4: «Напомним за 7 дней — уведомлением и в Telegram».','План'))

# 6 — План, шаг 3: отметить выполненным через запись ТО
TO=demotop('ТО, ремонт')+DEMO+'<div style="padding:0 14px">'+fld('Пробег, км','197 380')+fld('Что сделали','Замена масла и фильтра')+'</div>'+card('<b>Отметить в плане</b>'+''.join(f'<div style="display:flex;align-items:center;gap:10px;padding:8px 0;border-top:1px solid #EEF1F5"><span style="width:20px;height:20px;border-radius:5px;{"background:#1565C0;color:#fff" if on else "border:2px solid #98A2B3"};display:inline-flex;align-items:center;justify-content:center;font-size:13px">{"✓" if on else ""}</span><span style="font-size:14.5px">{n}</span></div>' for n,on in [('Моторное масло',1),('Масляный фильтр',1),('Воздушный фильтр',0)]))
B['V28-6-plan3.dc.html']=('Тема «План»: 3. Сделали — отметьте',pg(6,'Тема «План»: 3. Сделали — отметьте',TO+step('План',3,4,10,270,370,124,
'<b>Поменяли масло — запишите ТО и поставьте галочки.</b> План сам пересчитает: следующая замена через 10 000 км.',40,500),
'Самое непонятное для новичка — как «закрыть» пункт плана. Показываем на примере.'))

# 7 — «Попробуйте сами» на Главной примера
def task(t,done): return f'<div style="display:flex;align-items:center;gap:10px;padding:8px 0;border-top:1px solid #EEF1F5"><span style="width:22px;height:22px;border-radius:11px;{"background:#1B7F3B;color:#fff" if done else "border:2px solid #98A2B3"};display:inline-flex;align-items:center;justify-content:center;font-size:13px;flex:none">{"✓" if done else ""}</span><span style="flex:1;font-size:14px;{"color:#98A2B3;text-decoration:line-through" if done else ""}">{t}</span>{"" if done else "<span style=\"color:#98A2B3\">›</span>"}</div>'
TRY=card('<div style="display:flex;align-items:center"><b style="flex:1;font-size:15.5px">🎯 Попробуйте сами</b><span class="chip grn">2 из 5</span></div><div class="mut" style="font-size:12.5px;margin:2px 0 4px">На примере можно всё — ваши данные не пострадают.</div>'+task('Запишите заправку',1)+task('Скопируйте артикул запчасти',1)+task('Отметьте замену масла в плане',0)+task('Найдите цену 1 км',0)+task('Сделайте копию журнала',0),'box-shadow:0 0 0 2px #F5C451')
HOME7=demotop('Главная')+DEMO+TRY+hero
B['V28-7-try.dc.html']=('«Попробуйте сами» на примере',pg(7,'«Попробуйте сами» на примере',HOME7,
'Карточка только на примере, сверху. Нажатие на задание открывает нужный экран. Галочка ставится сама, когда человек сделал дело. Все 5 — «Отлично! Теперь добавьте свою машину».','Главная'))

# 8 — задание выполнено
toast='''<div style="position:absolute;left:14px;right:14px;top:100px;background:#14213D;color:#fff;border-radius:16px;padding:12px 14px;z-index:6;box-shadow:0 8px 24px #0005;display:flex;gap:10px;align-items:center"><span style="font-size:22px">✅</span><div style="flex:1;font-size:14px;line-height:1.35"><b>Задание выполнено!</b><br>Заправка записана · 3 из 5</div><span style="color:#9CC3FF;font-weight:700;font-size:13.5px">Дальше</span></div>'''
B['V28-8-done.dc.html']=('Задание выполнено',pg(8,'Задание выполнено',REP+toast,
'После сохранения — короткая плашка сверху на 4 секунды, «Дальше» ведёт к следующему заданию. Без звуков и салютов.'))

# 9 — подсказка раздела при первом входе (своя машина)
HINT='''<div style="margin:0 14px 10px;background:#E8F0FD;border-radius:14px;padding:11px 12px;display:flex;gap:10px"><span style="font-size:18px">💡</span><div style="flex:1;font-size:13.5px;line-height:1.4"><b>Это План.</b> Здесь всё, что меняется по пробегу или времени. Приложение напомнит заранее.<div style="margin-top:8px;display:flex;gap:16px;font-weight:700"><span style="color:#1565C0">Понятно</span><span style="color:#526071">Показать подробнее</span></div></div></div>'''
OWN=top('План','Мой Passat')+HINT+'<div style="padding:0 14px">'+seg(['Регламент','Бюджет','Жалобы'],0)+'</div>'+card('<b>Регламент</b>'+prow('Моторное масло','через 6 400 км','#1B7F3B','каждые 10 000 км или 12 мес.')+prow('Тормозная жидкость','через 3 мес.','#B45309','каждые 2 года'))
B['V28-9-hint.dc.html']=('Своя машина: подсказка раздела',pg(9,'Своя машина: подсказка раздела',OWN,
'При <b>первом</b> входе в каждый раздел — 1–2 строки сверху. «Понятно» убирает навсегда, «Подробнее» запускает тему (например, «План»). Подсказок 8 — по одной на раздел. В Настройках — «Показать подсказки снова».','План'))

for f,(ti,h) in B.items(): open('/home/claude/design/project/'+f,'w').write(h)
c=json.load(open('/home/claude/design/project/canvas.json'))
for i,(f,(ti,h)) in enumerate(B.items()):
    c['boards'][f]={'x':(i%5)*550,'y':(i//5)*1400,'w':470,'h':1180,'title':ti,'page':'v28'}
c['order']=list(B.keys())+[o for o in c['order'] if o not in B]
if not any(p['id']=='v28' for p in c['pages']):
    c['pages'].insert(0,{'id':'v28','name':'V28 · Темы и «Попробуйте сами» (обсуждаем)'})
c['pages']=[p if p['id']!='v27' else {'id':'v27','name':'V27 · Пример и экскурсия (сделано, 4.30.1)'} for p in c['pages']]
c['notes']['v28t']={'kind':'title1','maxW':2670,'text':'V28: обучение на примере — темы, задания, подсказки разделов (обсуждаем)','x':0,'y':-260,'page':'v28'}
c['launch']={'view':'canvas','page':'v28'}
json.dump(c,open('/home/claude/design/project/canvas.json','w'),ensure_ascii=False,indent=1)
print('ok',len(B))
