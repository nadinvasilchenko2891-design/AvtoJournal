import os
HERE = os.path.dirname(os.path.abspath(__file__)) + '/'  # генераторы и шаблоны — рядом, в репозитории
import json
src=open(HERE+'v25_base.py').read()
exec(src[:src.index('B={}')])
def page26(n,title,inner,note,navon=None):
    h=page(n,title,inner,note)
    if navon: h=h.replace(f'<div class="nv">{navon}</div>',f'<div class="nv on">{navon}</div>')
    return h
def row(name,val,col,bar):
    return f'<div class="row"><div class="bar" style="background:{bar}"></div><span style="flex:1">{name}</span><b style="color:{col}">{val}</b></div>'
RED,ORG,GRN,BLU='#B42318','#B45309','#1B7F3B','#1565C0'
B={}
# 1 Home
hero='''<div class="hero" style="align-items:flex-start"><div style="width:52px;height:52px;border-radius:12px;background:#3B7DD8;flex:none"></div><div style="flex:1"><div style="font-size:12.5px;opacity:.85">Пробег</div><div style="font-size:24px;font-weight:800">~197 314 км</div><div style="font-size:12.5px;opacity:.9;line-height:1.45">≈1 200 км в месяц<br>запас ~199 км · заправка ≈ 24.12</div></div><span style="background:#ffffff26;border-radius:14px;padding:8px 12px;font-weight:700;font-size:13px">Обновить</span></div>'''
att='<div class="card"><div style="display:flex;align-items:center;margin-bottom:2px"><b style="flex:1;font-size:15px">Требует внимания</b><span class="chip red">3 просрочено</span></div>'+row('Антифриз','просрочено',RED,'#DC2626')+row('Масло в МКПП','просрочено',RED,'#DC2626')+row('Огнетушитель','истёк 01.11',RED,'#DC2626')+row('Зелёная карта','сегодня',ORG,'#D97706')+row('Жалобы к мастеру','1',BLU,'#1565C0')+'<div style="display:flex;align-items:center;padding-top:8px"><span class="chip grn">✓ ещё 9 в порядке</span><span style="flex:1"></span><span class="mut">показать</span></div></div>'
tiles='<div class="tiles"><div class="tile"><div class="tl">Декабрь</div><div class="tv">0 ₴</div><div class="ts mut">в ноябре 5 966 ₴</div></div><div class="tile"><div class="tl">Расход</div><div class="tv">5,9 л/100</div><div class="ts mut">в среднем</div></div></div>'
B['V26-1-home.dc.html']=('Главная: без повторов',page26(1,'Главная: без повторов',top('Демо · Октавия')+hero+att+tiles,
'Было: «3 просрочено» показано трижды — красной плашкой, списком и плиткой «Сроки документов». Стало: один список, счётчик в его заголовке. Огнетушитель один раз. «0 дн.» → «сегодня». Запас хода — строкой в синей карточке. Названия плиток короткие, не обрезаются.','Главная'))
# 2 Documents
def doc(title,sub,val,col,bg):
    return f'<div style="background:#fff;border-radius:14px;padding:11px 12px;margin-bottom:8px;display:flex;gap:10px;align-items:center">{ic("doc",bg,38,10)}<div style="flex:1"><b style="font-size:15px">{title}</b><div class="mut">{sub}</div></div><span class="chip" style="background:{col}1A;color:{col}">{val}</span></div>'
d=doc('Огнетушитель','до 01.11.2026','истёк',RED,'#DC2626')+doc('Зелёная карта','Арсенал Страхование · до 20.12','сегодня',ORG,'#D97706')+doc('ОСАГО','Арсенал Страхование · до 28.02.2027','70 дн.',GRN,'#16A34A')+doc('Водительские права','до 12.05.2051','до 2051',GRN,'#16A34A')+'<div class="sec" style="margin:10px 4px 6px">Бессрочные</div>'+doc('Техпаспорт','без срока','—','#475467','#64748B')
B['V26-2-docs.dc.html']=('Документы: что это и когда',page26(2,'Документы: что это и когда',top('Документы','Демо · Октавия')+'<div style="padding:0 14px">'+d+'</div>',
'Крупно — <b>что за документ</b> (Зелёная карта, ОСАГО), страховая — мелко. Было наоборот: два раза «Арсенал Страхование». Убраны две плашки сверху — список и так по срочности. «8 909 дн.» → «до 2051». Полоски без подписи убраны.'))
# 3 Parts
def p(name,price,l1,l2,war=None,col='#7C3AED',icon='gear'):
    w=f'<div style="font-size:12.5px;color:{GRN};margin-top:2px">Гарантия до {war}</div>' if war else ''
    return f'<div style="background:#fff;border-radius:14px;padding:11px 12px;margin-bottom:8px;display:flex;gap:10px">{ic(icon,col,38,10)}<div style="flex:1;min-width:0"><b style="font-size:15px;display:block">{name}</b><div style="font-size:12.5px">{l1}</div><div class="mut">{l2}</div>{w}</div><div style="text-align:right;flex:none"><b style="font-size:15px">{price}</b><div style="margin-top:6px;color:{BLU}"><svg class="i" viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg></div></div></div>'
srch='<div style="background:#fff;border:1px solid #D0D5DD;border-radius:12px;padding:11px 12px;margin-bottom:10px;color:#526071;font-size:14px">🔍 Поиск запчасти</div>'.replace('🔍 ','')
pl=p('Ремень поликлиновой','650 ₴','Contitech · 6PK1153 · 1 шт.','16.05.2026 · 188 916 км · «Деталь»')+p('Натяжитель ремня','2 000 ₴','INA · 534 0368 10 · 1 шт.','16.05.2026 · 188 916 км · «Деталь»','16.05.2027')+p('Моторное масло','2 290 ₴','Castrol EDGE 5W-30 LL · 4,5 л','21.03.2026 · 186 562 км · «Деталь»',None,'#A16207')
B['V26-3-parts.dc.html']=('Запчасти: цена не налезает',page26(3,'Запчасти: цена не налезает',top('Паспорт автомобиля','Демо · Октавия')+'<div style="padding:0 14px">'+seg(['Данные','Запчасти','Шины'],1)+srch+pl+'</div>',
'Было: «Натяжитель ремня<b>2 000 ₴</b>» — слова слипаются, название переносится. Стало: цена в своей колонке справа, название на всю ширину. Масло — «4,5 л», а не «4,5 шт.». «магазин:» убрано — и так понятно.'))
# 4 Menu
def t(name,bg,ti,sub):
    return f'<div style="background:#fff;border-radius:16px;padding:12px 6px;text-align:center;display:flex;flex-direction:column;align-items:center;gap:6px">{ic(name,bg,42)}<b style="font-size:13.5px">{ti}</b><span class="mut" style="font-size:11px;line-height:1.3">{sub}</span></div>'
grid='<div style="display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px;padding:0 14px">'+t('doc','#4F46E5','Документы','сроки')+t('car','#0EA5E9','Паспорт','данные, запчасти, шины')+t('bars','#16A34A','Статистика','месяц, год')+t('map','#F97316','Карта','АЗС, СТО')+t('warn','#E11D48','На дороге','осмотр, ДТП, граница')+'</div>'
def li(txt,col='#14213D'):
    return f'<div style="padding:12px 20px;font-size:15px;color:{col};border-top:1px solid #EEF1F5">{txt}</div>'
acts='<div style="margin:12px 14px 0;background:#fff;border-radius:16px;overflow:hidden">'+li('Обновить пробег').replace('border-top:1px solid #EEF1F5','')+li('Отчёт для покупателя (PDF)')+li('Передать историю новому владельцу')+li('Настроить нижнюю панель','#526071')+'</div>'
B['V26-4-menu.dc.html']=('Меню: плитки вместо списка',page26(4,'Меню: плитки вместо списка',top('Меню','Демо · Октавия')+grid+acts,
'Было: 5 заголовков на 9 строк («Анализ» над одной строкой). Стало: разделы — плитками, действия — одним списком. <b>«Удалить автомобиль»</b> уходит из быстрого меню в Паспорт → Изменить, в самый низ: случайно не нажмёшь.','Меню'))
# 5 Stats month
st=top('Статистика','Демо · Октавия')+'<div style="padding:0 14px">'+seg(['Месяц','Год','Всё время'],0)+'''<div style="display:flex;align-items:center;justify-content:space-between;margin:2px 6px 8px;font-weight:700;font-size:16px"><span>‹</span>Ноябрь 2026<span>›</span></div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><div class="mut">Потрачено</div><div style="font-size:24px;font-weight:800">5 966 ₴</div><div style="font-size:13px">на 3 779 ₴ больше, чем в октябре</div></div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><b>Из чего сложилось</b>'''+kv('Заправка','4 766 ₴')+kv('Шины','950 ₴')+kv('Мойка','250 ₴')+'''</div>
<div style="background:#fff;border-radius:14px;padding:12px;margin-bottom:10px"><b>Цена топлива</b>'''+kv('Дизель','58,27 ₴/л')+kv('За месяц / за год','+1% / +7%')+kv('Дешевле всего','ОККО Измаил · 58,07')+'</div></div>'
B['V26-5-stats.dc.html']=('Статистика: читается с первого взгляда',page26(5,'Статистика: читается с первого взгляда',st,
'Было: слово «Дизель» сломалось в столбик (Д·из·ел·ь) — ошибка вёрстки. Суммы без копеек: 5 966 ₴, а не 5 966,17 ₴. «Сэкономили бы ~16,57 ₴» показываем, только если больше 100 ₴ — иначе это шум.'))
# 6 Plan
def pi(ic_,bg,name,line1,line2,pill,pcol):
    return f'<div style="display:flex;gap:10px;align-items:flex-start;padding:10px 0;border-top:1px solid #EEF1F5">{ic(ic_,bg,38,10)}<div style="flex:1"><b style="font-size:15px">{name}</b><div style="font-size:12.5px;color:{pcol};font-weight:600">{line1}</div><div class="mut">{line2}</div></div><span class="chip" style="background:{pcol}1A;color:{pcol}">{pill}</span></div>'
plan=top('План','Демо · Октавия')+'<div style="padding:0 14px">'+seg(['Регламент','Бюджет','Жалобы · 1'],0)+'<div style="background:#fff;border-radius:14px;padding:4px 12px 4px;margin-bottom:10px"><div style="display:flex;padding:8px 0"><b style="flex:1">Регулярно</b><span class="chip red">2 просрочено</span></div>'+pi('speed','#0284C7','Антифриз','просрочено на 16 914 км','каждые 60 000 км или 4 года','срок',RED)+pi('gear','#9A3412','Масло в МКПП','просрочено на 12 314 км','каждые 90 000 км','срок',RED)+pi('gear','#A16207','Масло и фильтр','осталось 4 248 км · до 21.03','каждые 15 000 км или 12 мес.','91 дн.',GRN)+'</div><div style="display:flex;gap:8px"><span style="flex:1;text-align:center;border:1.5px dashed #98A2B3;border-radius:14px;padding:11px 0;font-weight:700;color:#1565C0;font-size:13.5px">+ Пункт</span><span style="flex:1;text-align:center;border:1.5px dashed #98A2B3;border-radius:14px;padding:11px 0;font-weight:700;color:#1565C0;font-size:13.5px">+ Один раз</span></div></div>'
B['V26-6-plan.dc.html']=('План: главное — первой строкой',page26(6,'План: главное — первой строкой',plan,
'Под названием сначала <b>что с ним</b> (просрочено на 16 914 км, цветом), потом мелко — как часто менять. Красная плашка сверху убрана, счётчик в заголовке. Кнопки «добавить» — под списком: ими пользуются редко, а место наверху самое ценное.','План'))
for f,(ti,h) in B.items(): open('/home/claude/design/project/'+f,'w').write(h)
