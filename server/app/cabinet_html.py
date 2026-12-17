"""Страница кабинета /mini/cabinet (одна страница, без сборки)."""

HTML = r"""<!doctype html><html lang="ru"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>Кабинет</title><script src="https://telegram.org/js/telegram-web-app.js"></script>
<style>
:root{--bg:var(--tg-theme-secondary-bg-color,#F5F8FC);--card:var(--tg-theme-bg-color,#fff);--tx:var(--tg-theme-text-color,#14213D);--mu:var(--tg-theme-hint-color,#526071);--ac:var(--tg-theme-button-color,#1565C0);--act:var(--tg-theme-button-text-color,#fff)}
*{box-sizing:border-box}body{margin:0;font:15px/1.4 -apple-system,Roboto,sans-serif;background:var(--bg);color:var(--tx);padding-bottom:70px}
.top{display:flex;gap:6px;padding:10px;align-items:center}.top h2{flex:1;margin:0;font-size:18px}
.role{display:flex;background:rgba(127,127,127,.15);border-radius:11px;padding:3px;gap:3px;margin:0 10px}
.role button,.sub button{flex:1;border:0;background:none;padding:8px 0;border-radius:9px;font-weight:700;color:inherit;font-size:13px}
.role button.on,.sub button.on{background:var(--card);color:var(--ac);box-shadow:0 1px 2px #0002}
.sub{display:flex;gap:3px;margin:8px 10px 0}
.box{background:var(--card);border-radius:14px;padding:12px;margin:10px}
.it{background:var(--card);border-radius:14px;padding:11px 12px;margin:8px 10px;display:block}
.it b{display:block}.mu{color:var(--mu);font-size:13px}.pill{display:inline-block;font-size:11px;font-weight:700;padding:2px 8px;border-radius:9px;background:rgba(21,101,192,.12);color:var(--ac);margin-right:4px}
.pill.g{background:rgba(46,125,50,.14);color:#2E7D32}.pill.o{background:rgba(239,108,0,.14);color:#EF6C00}.pill.r{background:rgba(198,40,40,.13);color:#C62828}
.nav{position:fixed;bottom:0;left:0;right:0;display:flex;background:var(--card);border-top:1px solid rgba(127,127,127,.2)}
.nav button{flex:1;border:0;background:none;padding:8px 0 10px;font-size:11px;color:var(--mu);font-weight:600}.nav button span{display:block;font-size:19px}
.nav button.on{color:var(--ac)}
.btn{display:block;width:100%;border:0;border-radius:22px;padding:12px;font-weight:700;font-size:15px;background:var(--ac);color:var(--act);margin-top:8px}
.btn2{display:inline-block;border:1.5px solid rgba(127,127,127,.35);background:none;color:var(--ac);border-radius:10px;padding:7px 10px;font-weight:700;margin:4px 4px 0 0}
input,select{font:inherit;width:100%;border:1px solid rgba(127,127,127,.4);border-radius:10px;padding:9px;background:none;color:inherit;margin-top:6px}
.grid{display:grid;grid-template-columns:1fr 1fr;gap:8px}.st{background:var(--card);border-radius:14px;padding:10px}.st b{font-size:22px;display:block}
.row{display:flex;justify-content:space-between;gap:8px;padding:6px 0;border-bottom:1px solid rgba(127,127,127,.15)}
#err{margin:30px 20px;text-align:center}.back{border:0;background:none;color:var(--ac);font-weight:700;font-size:15px;padding:0}
.empty{text-align:center;color:var(--mu);padding:30px 10px}
</style></head><body>
<div class="top"><h2 id="ttl">Кабинет</h2></div>
<div class="role" id="roles"></div>
<div id="view"></div>
<div class="nav" id="nav"></div>
<script>
const tg=window.Telegram&&Telegram.WebApp;tg&&tg.ready();tg&&tg.expand();
const H={"X-Tg-Init":tg?tg.initData:""};
const E=s=>String(s??"").replace(/[&<>"]/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]));
const money=v=>v==null?"":Math.round(v).toLocaleString("ru-RU").replace(/,/g," ")+" ₴";
const ago=ms=>{const m=Math.round((Date.now()-ms)/60000);return m<60?m+" мин назад":m<1440?Math.round(m/60)+" ч назад":Math.round(m/1440)+" дн назад"};
async function api(p,body){const r=await fetch(p,{method:body?"POST":"GET",headers:{...H,"Content-Type":"application/json"},body:body?JSON.stringify(body):undefined});
 const j=await r.json().catch(()=>({}));if(!r.ok)throw new Error(j.detail||"Ошибка");return j}
let S={roles:[],role:null,tab:null,sub:null,me:null};
const TABS={shop:[["req","📨","Запросы"],["prices","📋","Мой прайс"],["week","📈","Неделя"],["prof","⚙️","Профиль"]],
 master:[["bk","🗓","Записи"],["sch","📅","График"],["week","📈","Неделя"],["prof","⚙️","Профиль"]],
 driver:[["dreq","🔎","Запросы"],["dbk","🔧","Записи"]],
 admin:[["adm","🩺","Состояние"],["admctl","🗺","Управление"],["admed","📝","Правки"]]};
const RN={shop:"Магазин",master:"Мастер",driver:"Водитель",admin:"Админ"};
const V=h=>document.getElementById("view").innerHTML=h;
function chrome(){document.getElementById("roles").innerHTML=S.roles.length>1?S.roles.map(r=>`<button class="${r==S.role?"on":""}" onclick="setRole('${r}')">${RN[r]}</button>`).join(""):"";
 document.getElementById("nav").innerHTML=TABS[S.role].map(([k,i,t])=>`<button class="${k==S.tab?"on":""}" onclick="go('${k}')"><span>${i}</span>${t}</button>`).join("");
 document.getElementById("ttl").textContent=S.role=="driver"?"Мои запросы и записи":S.role=="admin"?"Управление":(S.me[S.role]||{}).name||"Кабинет"}
function setRole(r){S.role=r;S.tab=TABS[r][0][0];S.sub=null;chrome();show()}
function go(t){S.tab=t;S.sub=null;chrome();show()}
function err(e){V(`<div id="err">${E(e.message||e)}</div>`)}
async function show(){try{await ({req:shopReq,prices:shopPrices,week:S.role=="shop"?shopWeek:masterWeek,prof:profile,bk:masterBk,sch:masterSch,dreq:drvReq,dbk:drvBk,adm:admState,admctl:admCtl,admed:admEdits})[S.tab]()}catch(e){err(e)}}
function subbar(opts){return `<div class="sub">${opts.map(([k,t])=>`<button class="${k==S.sub?"on":""}" onclick="S.sub='${k}';show()">${t}</button>`).join("")}</div>`}

/* ---------- магазин ---------- */
async function shopReq(){S.sub=S.sub||"new";const j=await api("/v1/cab/shop/requests?tab="+S.sub);
 const K={new:["","Новый"],answered:["g","Отвечено"],chosen:["o","Выбрали вас"],missed:["r","Пропущен"]};
 V(subbar([["new","Новые"],["answered","Отвечено"],["chosen","Выбрали вас"]])+(j.items.length?j.items.map(r=>`<a class="it" onclick="shopOne(${r.id})">
 <span class="pill ${K[r.kind][0]}">${K[r.kind][1]}</span><span class="mu">№${r.id} · ${ago(r.at)}</span><b>${E(r.what)}</b><span class="mu">${E(r.car)} · ${E(r.urgency)} · ответили магазинов: ${r.shops}</span></a>`).join(""):`<div class="empty">Здесь пусто</div>`))}
async function shopOne(id){const r=await api("/v1/cab/shop/request/"+id);
 V(`<div class="box"><button class="back" onclick="show()">‹ Назад</button><h3 style="margin:8px 0 2px">${E(r.what)}</h3><div class="mu">№${r.id} · ${E(r.car)}${r.vin?" · VIN "+E(r.vin):""}<br>${E(r.urgency)} · ${E(r.quality)}</div>
 ${r.others.count?`<div class="mu" style="margin-top:6px">Другие магазины: ${r.others.count}, от ${money(r.others.min)}</div>`:""}</div>
 <div class="box"><b>Ваши ответы</b>${r.mine.length?r.mine.map(a=>`<div class="row"><span>${a.variant}. ${E(a.note||a.status_t)} ${a.auto?'<span class="pill">из прайса</span>':""}${a.chosen?'<span class="pill o">выбран</span>':""}</span><b>${money(a.price)||E(a.status_t)}</b></div>`).join(""):`<div class="mu">ещё не отвечали</div>`}</div>
 ${r.price_hits.length?`<div class="box"><b>Нашлось в вашем прайсе</b>${r.price_hits.map(p=>`<div class="row"><span>${E(p.note)}</span><a class="btn2" onclick="fill(${p.price},'${E(p.note).replace(/'/g,"")}')">${money(p.price)}</a></div>`).join("")}</div>`:""}
 ${r.can_add?`<div class="box"><b>${r.mine.length?"Добавить вариант":"Ответить"}</b>
 <select id="st"><option value="have">Есть в наличии</option><option value="order">Под заказ</option></select>
 <input id="pr" inputmode="decimal" placeholder="Цена, ₴"><input id="nt" placeholder="Бренд, артикул (например Bosch 0986…)">
 <button class="btn" onclick="ans(${r.id})">Отправить водителю</button>${r.mine.length?"":`<button class="btn2" onclick="ans(${r.id},'none')">Нет в наличии</button>`}</div>`:(r.open?"":`<div class="box mu">Запрос закрыт</div>`)}`)}
function fill(p,n){document.getElementById("pr").value=p;document.getElementById("nt").value=n}
async function ans(id,none){try{await api(`/v1/cab/shop/request/${id}/answer`,none?{status:"none"}:{status:st.value,price:pr.value,note:nt.value});tg&&tg.HapticFeedback&&tg.HapticFeedback.notificationOccurred("success");shopOne(id)}catch(e){alertMsg(e.message)}}
function alertMsg(m){tg&&tg.showAlert?tg.showAlert(m):alert(m)}
async function shopPrices(q){const j=await api("/v1/cab/shop/prices?q="+encodeURIComponent(q||""));
 V(`<div class="grid" style="margin:10px"><div class="st"><b>${j.count}</b><span class="mu">позиций${j.updated?" · от "+new Date(j.updated).toLocaleDateString("ru-RU"):""}</span></div>
 <div class="st"><b>${j.auto_week}</b><span class="mu">автоответов за неделю</span></div></div>
 <div class="box"><b>Поиск по прайсу</b><input id="q" value="${E(q||"")}" placeholder="артикул или название" onkeydown="if(event.key=='Enter')shopPrices(this.value)">
 ${j.found.map(p=>`<div class="row"><span>${E(p.brand)} ${E(p.article)}<br><span class="mu">${E(p.name)}</span></span><b>${money(p.price)}</b></div>`).join("")}
 ${q&&!j.found.length?`<div class="mu" style="margin-top:8px">Не нашлось</div>`:""}</div>
 ${j.skipped?`<div class="box"><b>Пропущено строк: ${j.skipped}</b><div class="mu">без цены или без названия/артикула — исправьте в файле</div>${j.skipped_rows.map(s=>`<div class="row mu">${E(s)}</div>`).join("")}</div>`:""}
 <div class="box mu">Обновить прайс — пришлите файл Excel или CSV боту в чат.</div>`)}
async function shopWeek(){const j=await api("/v1/cab/shop/week");
 V(`<div class="grid" style="margin:10px"><div class="st"><b>${j.got}</b><span class="mu">пришло запросов</span></div><div class="st"><b>${j.answered}</b><span class="mu">вы ответили</span></div>
 <div class="st"><b>${j.chosen}</b><span class="mu">выбрали вас</span></div><div class="st"><b>${j.reply_min??"—"}${j.reply_min!=null?" мин":""}</b><span class="mu">обычно отвечаете</span></div></div>
 <div class="box"><b>Что спрашивают, а у вас нет</b>${j.missing.length?j.missing.map(m=>`<div class="row"><span>${E(m.what)}</span><b>${m.n}</b></div>`).join(""):`<div class="mu">всё закрыто 👍</div>`}</div>`)}

/* ---------- мастер ---------- */
async function masterBk(){S.sub=S.sub||"today";const j=await api("/v1/cab/master/bookings?tab="+S.sub);
 const st={new:["o","Новая"],callback:["o","Перезвонить"],proposed:["","Предложено"],confirmed:["g","Подтверждена"],done:["","Сделано"]};
 V(subbar([["today","Сегодня"],["tomorrow","Завтра"],["week","Неделя"],["pending","Ждут"+(j.pending?" ("+j.pending+")":"")]])+
 (S.sub=="today"?`<div class="box"><div class="mu">Сегодня: ${j.today.hours?E(j.today.hours):"выходной"}${j.today.closed?" · приём закрыт":""}</div>
 <button class="btn2" onclick="delay()">⏱ Задерживаюсь</button><button class="btn2" onclick="act('finish')">🏁 Закончил</button><button class="btn2" onclick="away()">🚗 Уехал до…</button></div>`:"")+
 (j.items.length?j.items.map(b=>`<a class="it" onclick="bkOne(${b.id})"><span class="pill ${(st[b.state]||["",""])[0]}">${(st[b.state]||["",b.state])[1]}</span>
 <span class="mu">${E(b.when||"")}</span><b>${E(b.car||"")}</b><span class="mu">${E((b.items||[]).join(", "))}</span></a>`).join(""):`<div class="empty">Записей нет</div>`))}
async function delay(){const v=prompt("На сколько минут сдвинуть следующих? (30, 60, 90…)","30");if(!v)return;try{alertMsg((await api("/v1/cab/master/action",{action:"delay",minutes:+v})).text)}catch(e){alertMsg(e.message)}}
async function away(){const v=prompt("До скольки вас не будет? (например 15:30)","");if(!v)return;try{alertMsg((await api("/v1/cab/master/action",{action:"away",until:v})).text)}catch(e){alertMsg(e.message)}}
async function act(a){try{alertMsg((await api("/v1/cab/master/action",{action:a})).text)}catch(e){alertMsg(e.message)}}
async function bkOne(id){const b=await api("/v1/cab/master/booking/"+id);
 const ex={asked:"ждём ответа",yes:"согласовано",later:"не сейчас",call:"позвонит"};
 V(`<div class="box"><button class="back" onclick="show()">‹ Назад</button><h3 style="margin:8px 0 2px">${E(b.car||"")}</h3><div class="mu">№${b.id} · ${E(b.when||"")}</div>
 ${(b.items||[]).map(i=>`<div class="row"><span>${E(i)}</span></div>`).join("")}
 <div style="margin-top:8px">${E(b.driver_name||"")} ${b.driver_phone?`<a class="btn2" href="tel:${E(b.driver_phone)}">📞 ${E(b.driver_phone)}</a>`:""}${b.phone_ok?'<span class="pill g">номер подтверждён</span>':""}</div></div>
 ${b.extras.length?`<div class="box"><b>Доп. работа</b>${b.extras.map(e=>`<div class="row"><span>${E(e.text)}</span><span class="mu">${ex[e.state]||e.state}</span></div>`).join("")}</div>`:""}
 ${b.done?`<div class="box"><b>Сделано</b>${(b.done.lines||[]).map(l=>`<div class="row"><span>${E(l.name)}</span><b>${money(l.price)}</b></div>`).join("")}${b.done.total?`<div class="row"><b>Итого</b><b>${money(b.done.total)}</b></div>`:""}</div>`:""}
 <div class="box"><b>История у вас</b>${b.history.length?b.history.map(h=>`<div class="row"><span>${E(h.date||"")}<br><span class="mu">${E(h.items.join(", "))}</span></span><b>${money(h.total)}${h.stars?" · "+"★".repeat(h.stars):""}</b></div>`).join(""):`<div class="mu">первый визит</div>`}</div>
 <div class="box mu">Подтвердить, перенести или отметить «Готово» — кнопками в чате с ботом.</div>`)}
async function masterSch(){const j=await api("/v1/master/days");
 const K={tpl:["","как обычно"],own:["o","свои часы"],off:["r","выходной"],off_tpl:["r","выходной"],closed:["r","закрыто"]};
 V(`<div class="box"><b>Ближайшие 2 недели</b><div class="mu">нажмите на день, чтобы поменять только его</div>
 ${j.items.map(d=>`<div class="row" onclick="dayEdit('${d.date}','${d.from||"9:00"}','${d.to||"18:00"}')"><span>${E(d.title)}<br><span class="pill ${K[d.kind][0]}">${K[d.kind][1]}</span>${d.away?`<span class="mu">нет ${E(d.away)}</span>`:""}</span><b>${E(d.hours||"—")}</b></div>`).join("")}
 <button class="btn2" onclick="copyWeek()">Следующая неделя как эта</button></div>
 <button class="btn" style="width:calc(100% - 20px);margin:10px" onclick="location.href='/mini/schedule'">Обычная неделя, обед, режим записи</button>`)}
async function dayEdit(d,f,t){const v=prompt("Часы на "+d+": например 10-16, «выходной» или «как обычно»",f+"-"+t);if(!v)return;
 let b={date:d};const s=v.trim().toLowerCase();if(s.startsWith("выход"))b.kind="off";else if(s.startsWith("как"))b.kind="tpl";else{const m=s.match(/(\d{1,2})(?::(\d\d))?\s*-\s*(\d{1,2})(?::(\d\d))?/);if(!m)return alertMsg("Не понял часы");b.kind="hours";b.from=m[1]+":"+(m[2]||"00");b.to=m[3]+":"+(m[4]||"00")}
 try{await api("/v1/master/days",b);masterSch()}catch(e){alertMsg(e.message)}}
async function copyWeek(){try{await api("/v1/master/days",{copy_week:true});masterSch()}catch(e){alertMsg(e.message)}}
async function masterWeek(){const j=await api("/v1/cab/master/week");
 V(`<div class="grid" style="margin:10px"><div class="st"><b>${j.got}</b><span class="mu">заявок</span></div><div class="st"><b>${j.confirmed}</b><span class="mu">подтвердили</span></div>
 <div class="st"><b>${j.done}</b><span class="mu">сделано</span></div><div class="st"><b>${money(j.total)||"0 ₴"}</b><span class="mu">по отметкам «Готово»</span></div>
 <div class="st"><b>${j.stars??"—"}</b><span class="mu">оценка водителей</span></div><div class="st"><b>${j.extras_yes}</b><span class="mu">доп. работ согласовали</span></div></div>`)}

/* ---------- профиль ---------- */
async function profile(save){const p="/v1/cab/"+S.role+"/profile";const j=save?await api(p,save):await api(p);
 V(`<div class="box"><b>Профиль</b><input id="pn" value="${E(j.name)}" placeholder="Название"><input id="pa" value="${E(j.address)}" placeholder="Адрес"><input id="pp" value="${E(j.phone)}" placeholder="Телефон">
 <label class="row" style="border:0;margin-top:8px"><span>${S.role=="shop"?"Получать запросы":"Принимать записи"}</span><input type="checkbox" id="pac" style="width:auto" ${j.active?"checked":""}></label>
 <button class="btn" onclick="profile({name:pn.value,address:pa.value,phone:pp.value,active:pac.checked})">Сохранить</button>${save?'<div class="mu" style="text-align:center;margin-top:6px">Сохранено ✅</div>':""}</div>
 <div class="box mu">Роли: ${S.roles.map(r=>RN[r]).join(", ")}. Подключить ещё роль — по ссылке-приглашению от администратора.</div>`)}

/* ---------- водитель (основа) ---------- */
async function drvReq(){const j=await api("/v1/cab/driver");
 V(j.requests.length?j.requests.map(r=>`<div class="it"><span class="pill ${r.state=="open"?"":"g"}">${r.state=="open"?"Открыт":"Закрыт"}</span><span class="mu">${ago(r.created_at)}</span><b>${E(r.what)}</b><span class="mu">предложений: ${r.offers}</span></div>`).join("")
 :`<div class="empty">Запросов пока нет. Запросить запчасть можно в приложении АвтоЖурнал.</div>`)}
async function drvBk(){const j=await api("/v1/cab/driver");
 V(j.bookings.length?j.bookings.map(b=>`<div class="it"><span class="pill">${E(b.state_text||b.state)}</span><b>${E((b.master||{}).name||"")}</b><span class="mu">${E(b.when||"")}</span></div>`).join("")
 :`<div class="empty">Записей к мастерам пока нет.</div>`)}

/* ---------- админ (только владелец) ---------- */
const row2=(l,r,c)=>`<div class="row"><span>${l}</span><b${c?` style="color:${c}"`:""}>${r}</b></div>`;
const askYes=m=>new Promise(r=>tg&&tg.showConfirm?tg.showConfirm(m,r):r(confirm(m)));
async function admState(){const j=await api("/v1/cab/admin/state");const d=j.day,dash=v=>v==null?"—":v;
 const cert=j.cert_days==null?"не проверить":(j.cert_days<14?"⚠️ ":"")+"ещё "+j.cert_days+" дн.";
 V(`<div class="box"><b>🩺 Сервер</b> <span class="pill g">работает</span>${row2("Версия",E(j.version))}${row2("Копия базы",E(j.backup.text.replace(/^[^ ]+ /,"")),j.backup.ok?"#2E7D32":"#C62828")}
 ${row2("Диск",E(j.disk.replace("диск: ","")))}${row2("Сертификат сайта",cert,j.cert_days!=null&&j.cert_days<14?"#C62828":"")}</div>
 <div class="box"><b>За сутки</b>${row2("Новых водителей в Telegram",dash(d.drivers_new))}${row2("Запросов запчастей",dash(d.requests))}${row2("Записей к мастерам",dash(d.bookings))}</div>
 <div class="box" style="${j.crashes?"background:#FEF2F2":""}"><b>💥 Ошибки приложения за неделю: ${j.crashes}</b><div class="mu">${j.crashes?"подробности — в сообщениях бота":"вылетов не было 👍"}</div></div>
 <div class="box" style="${j.edits_pending?"background:#FFF7ED":""}"><b>⏳ Правки карты ждут проверки: ${j.edits_pending}</b>${j.edits_pending?`<button class="btn" onclick="go('admed')">Проверить</button>`:`<div class="mu">всё проверено 👍</div>`}</div>`)}
const MN={on:"вкл",pilot:"пилот",off:"выкл"},MC={on:"#16A34A",pilot:"#2563EB",off:"#DC2626"};
function tri(what,cur){return `<span style="display:inline-flex;background:rgba(127,127,127,.15);border-radius:9px;padding:2px;gap:2px">${["on","pilot","off"].map(m=>`<button onclick="setSec('${what}','${m}','${cur}')" style="border:0;border-radius:7px;padding:5px 9px;font-weight:700;font-size:12px;${m==cur?`background:${MC[m]};color:#fff`:"background:none;color:var(--mu)"}">${MN[m]}</button>`).join("")}</span>`}
async function admCtl(){const j=await api("/v1/cab/admin/state"),m=j.map;
 V(`<div class="box"><b>🗺 Карта</b>${row2("Мест",m.places.toLocaleString("ru-RU")+(m.driver_places?` <span class="mu">(от водителей ${m.driver_places})</span>`:""))}${row2("Зона",E(m.zone))}
 ${row2("Обновлена",m.updated?E(m.updated)+" · найдено "+m.found:"—")}${row2("Следующее",E(m.next))}
 <button class="btn" ${m.running?"disabled":""} onclick="mapUpd()">${m.running?"⏳ Обновляется…":"🔄 Обновить сейчас"}</button><div class="mu" style="text-align:center;margin-top:4px">1–3 минуты, итог придёт в чат</div></div>
 <div class="box"><b>Разделы для водителей</b>
 <div class="row"><span><b>🛒 Магазины</b><br><span class="mu">подключено: ${j.parts.count}</span></span>${tri("parts",j.parts.mode)}</div>
 <div class="row" style="border:0"><span><b>🔧 Мастера</b><br><span class="mu">подключено: ${j.masters.count}</span></span>${tri("masters",j.masters.mode)}</div>
 <div class="mu" style="font-size:12px">пилот — работает, у водителей пометка «Пилот»; вкл — без пометки; выкл — скрыто, партнёрам «на паузе»</div></div>
 <div class="box"><b>Пригласить</b><div><button class="btn2" onclick="inv('shop')">🛒 Ссылка магазину</button><button class="btn2" onclick="inv('master')">🔧 Ссылка мастеру</button></div><div id="invl" class="mu" style="margin-top:6px;word-break:break-all"></div></div>`)}
const SECN={parts:"магазины",masters:"мастеров"};
const SECT={on:"Водители увидят раздел, партнёрам снова пойдут запросы и сводки.",pilot:"Водители увидят раздел с пометкой «Пилот», партнёрам снова пойдут запросы и сводки.",off:"Раздел скроется у водителей, партнёрам бот будет отвечать «на паузе»."};
async function setSec(what,m,cur){if(m==cur)return;if(!await askYes(`${m=="off"?"Выключить":"Включить"} ${SECN[what]} (${MN[m]})?\n\n${SECT[m]}`))return;
 try{await api("/v1/cab/admin/section",{what,mode:m});admCtl()}catch(e){alertMsg(e.message)}}
async function mapUpd(){if(!await askYes("Обновить карту из OpenStreetMap сейчас? Наши правки и точки водителей не пострадают."))return;
 try{alertMsg((await api("/v1/cab/admin/map_update",{})).text);admCtl()}catch(e){alertMsg(e.message)}}
async function inv(k){try{const j=await api("/v1/cab/admin/invite",{kind:k});document.getElementById("invl").innerHTML=`Одноразовая ссылка — перешлите ${k=="shop"?"продавцу":"мастеру"}:<br><b>${E(j.link)}</b>`;
 try{await navigator.clipboard.writeText(j.link);document.getElementById("invl").innerHTML+="<br>скопировано ✅"}catch(e){}}catch(e){alertMsg(e.message)}}
const SAFE=h=>String(h).replace(/<(?!\/?(b|i|s)>)/g,"&lt;");
async function admEdits(){const j=await api("/v1/cab/admin/edits");
 V(j.items.length?j.items.map(e=>`<div class="box" id="ed${e.id}"><div class="mu">${ago(e.at)}</div><div style="white-space:pre-line">${SAFE(e.html)}</div>
 ${e.lat!=null?`<a class="btn2" href="https://www.openstreetmap.org/?mlat=${e.lat}&mlon=${e.lon}#map=18/${e.lat}/${e.lon}" target="_blank">🗺 На карте</a>`:""}
 <div style="display:flex;gap:6px;margin-top:6px"><button class="btn" style="flex:1;margin:0" onclick="dec(${e.id},'accept')">✅ Принять</button><button class="btn2" style="flex:1;margin:0" onclick="dec(${e.id},'reject')">❌ Отклонить</button></div>
 <button class="btn2" style="color:#C62828" onclick="dec(${e.id},'ban')">🚫 Заблокировать водителя</button></div>`).join(""):`<div class="empty">Правок на проверке нет 👍</div>`)}
async function dec(id,a){if(a=="ban"&&!await askYes("Заблокировать водителя? Все его правки на проверке будут отклонены, новые сюда не придут."))return;
 try{const r=await api("/v1/cab/admin/edits/"+id,{action:a});const el=document.getElementById("ed"+id);if(el)el.innerHTML=`<b>${E(r.text)}</b>`}catch(e){alertMsg(e.message)}}

(async()=>{try{S.me=await api("/v1/cab/me");S.roles=S.me.roles;
 const h=location.hash.slice(1);let role=S.roles.includes("admin")?"admin":S.roles[0];
 if(/^r\d+$/.test(h)&&S.roles.includes("shop"))role="shop";if(/^b\d+$/.test(h)&&S.roles.includes("master"))role="master";if(h=="prices")role="shop";
 setRole(role);if(/^r\d+$/.test(h))shopOne(+h.slice(1));if(/^b\d+$/.test(h))bkOne(+h.slice(1));if(h=="prices")go("prices")}catch(e){err(e)}})();
</script></body></html>"""
