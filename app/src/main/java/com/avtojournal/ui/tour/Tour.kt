package com.avtojournal.ui.tour

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Экскурсия по примеру (V27): затемнение, «светлое окно» над нужным местом и подпись рядом.
 * Места помечаются [tourTarget] — где бы они ни были на экране; без экскурсии метки ничего не делают.
 */
/** Где на экране сейчас помеченные места (координаты корня окна). Меток мало — держим всегда. */
object TourRects {
    val rects = mutableStateMapOf<String, Rect>()
}

/** Где в приложении показывается шаг: экран машины или открытая запись примера. */
enum class GuideScreen { CAR, RECORD_FUEL, RECORD_SERVICE, SETTINGS }

/**
 * Шаг экскурсии: [key] — помеченное место (null — подпись по центру), [section]/[page] — какой раздел машины
 * открыть (имена CarSection и вкладки), [screen] — открыть запись примера (заправку или ТО).
 */
data class TourStep(
    val key: String?, val title: String, val text: String,
    val section: String? = null, val page: String? = null,
    val screen: GuideScreen = GuideScreen.CAR,
)

/** Тема обучения (V28): знакомство или мини-экскурсия по одной возможности. */
data class GuideTopic(
    val id: String,
    val title: String,
    /** Короткое имя над шагом («Заправка · шаг 1 из 4»); пусто — просто «Шаг 1 из 6». */
    val label: String,
    val steps: List<TourStep>,
    val finishLabel: String = "Готово",
    /** В конце — к своей машине (знакомство). */
    val addCarAtEnd: Boolean = false,
)

/** Идущая экскурсия — одна на всё приложение: шаги бывают и на экране машины, и в записи. */
object Guide {
    var topic by mutableStateOf<GuideTopic?>(null)
        private set
    var step by mutableStateOf(-1)
    var vehicleId: String? = null
        private set
    /** Экскурсия сама открыла запись — сама её и закроет. */
    var openedRecord = false
    val active get() = topic != null && step >= 0
    val current: TourStep? get() = topic?.steps?.getOrNull(step)
    fun start(t: GuideTopic, vid: String) { vehicleId = vid; topic = t; step = 0 }
    fun stop() { step = -1; topic = null }
}

private const val CAR = "HOME"

/** Все темы. Новые добавлять сюда — список «Что умеет АвтоЖурнал» соберётся сам. */
object Guides {
    val intro = GuideTopic(
        "intro", "Знакомство: где что лежит", "",
        listOf(
            TourStep("attention", "Главное — сверху", "Что просрочено и что скоро. Нажмите на строку — откроется, что делать.", CAR),
            TourStep("plus", "＋ — добавить запись", "Заправка, ТО, ремонт, мойка. Можно голосом или сфотографировать чек.", CAR),
            TourStep("nav_MAINTENANCE", "План", "Когда менять масло, ремень, антифриз. Считает по пробегу и сам напомнит.", CAR),
            TourStep("doc_first", "Документы", "Страховка, техосмотр, права. Предупредим заранее, когда срок подходит к концу.", "DOCUMENTS"),
            TourStep("part_first", "Подержите палец на запчасти", "Артикул скопируется — вставьте его в сообщение магазину.", "PASSPORT", "PARTS"),
            TourStep("demo_plaque", "Это был пример", "Добавьте свою машину — 3 шага. Пример уберёте кнопкой «Удалить» на жёлтой плашке.", CAR),
        ),
        finishLabel = "Добавить свою машину", addCarAtEnd = true,
    )
    val fuel = GuideTopic(
        "fuel", "Заправка и расход", "Заправка",
        listOf(
            TourStep("plus", "Три способа записать заправку", "Нажмите ＋ → «Заправка». Или скажите голосом: «заправил 40 литров на 2 260». Или сфотографируйте чек — цифры подставятся сами.", CAR),
            TourStep("fuel_full", "«До полного» — важная галочка", "Расход считается между двумя полными баками. Заправили не до полного — снимите галочку, и расход не исказится.", screen = GuideScreen.RECORD_FUEL),
            TourStep("stats_km", "Всё считается само", "Сколько стоит 1 км: со всеми расходами и только топливо. Вам — только литры, сумма и пробег. Странный расход на одном участке — подскажем на Главной.", "STATS", "ALL"),
            TourStep("stats_azs", "Где дешевле", "Средняя цена литра на каждой АЗС. Ниже — средний расход и график по заправкам.", "STATS", "ALL"),
        ),
    )
    val plan = GuideTopic(
        "plan", "План и напоминания", "План",
        listOf(
            TourStep("plan_first", "Как читать План", "Цветом — что с пунктом: зелёный — в порядке, жёлтый — скоро, красный — пора. Мелко — как часто. Срок — по пробегу или по времени, что наступит раньше.", "MAINTENANCE", "MAINTENANCE"),
            TourStep(null, "Своё добавить просто", "Внизу списка — «Добавить пункт» для регулярного и «Один раз» для разовых дел: купить щётки, записаться на СТО. Нажмите на пункт — его можно изменить.", "MAINTENANCE", "MAINTENANCE"),
            TourStep("rec_items", "Сделали — отметьте", "Поменяли масло — запишите ТО и выберите пункты регламента. План сам пересчитает следующий срок.", screen = GuideScreen.RECORD_SERVICE),
            TourStep(null, "Напомним заранее", "За 7 дней до срока — уведомлением на телефоне и в Telegram, если он подключён. (У примера напоминаний нет — он тихий.)", "MAINTENANCE", "MAINTENANCE"),
        ),
    )
    val docs = GuideTopic(
        "docs", "Документы и сроки", "Документы",
        listOf(
            TourStep("doc_first", "Документы по срокам", "Сверху — у которых срок ближе. Крупно — что это, мелко — номер и до какого числа. Скоро истекает — жёлтым, истёк — красным.", "DOCUMENTS"),
            TourStep(null, "Добавить документ", "Кнопка — внизу списка. Сфотографируйте полис: фото всегда под рукой, даже без интернета.", "DOCUMENTS"),
            TourStep(null, "Напомним заранее", "За 14 дней до конца срока — уведомлением и в Telegram. Число дней меняется в самом документе: «Напомнить заранее за».", "DOCUMENTS"),
        ),
    )
    val parts = GuideTopic(
        "parts", "Запчасти и артикулы", "Запчасти",
        listOf(
            TourStep("parts_search", "Поиск по истории", "Артикул или название — найдёт по всем записям этой машины.", "PASSPORT", "PARTS"),
            TourStep("part_first", "Что, где и почём", "Название, марка, артикул, когда и на каком пробеге поставили, сколько стоило. Подержите палец — артикул скопируется. Нажмите — откроется запись.", "PASSPORT", "PARTS"),
            TourStep(null, "Откуда берутся", "Запчасти вписываются в записи ТО и ремонта — блок «Запчасти». Укажите гарантию — напомним за 14 дней до конца.", "PASSPORT", "PARTS"),
        ),
    )
    val money = GuideTopic(
        "money", "Куда уходят деньги", "Деньги",
        listOf(
            TourStep("month_head", "Каждый месяц", "Стрелками листайте месяцы. Видно, сколько потратили, из чего сложилось и больше или меньше, чем в прошлом месяце.", "STATS", "MONTH"),
            TourStep("stats_12m", "Год столбиками", "Расходы за 12 месяцев. Цвет показывает, на что ушли деньги.", "STATS", "ALL"),
            TourStep("stats_km", "Цена 1 км", "Честная цифра: все траты на машину, делённые на пробег. Рядом — только топливо.", "STATS", "ALL"),
            TourStep(null, "И ещё", "Ниже — по категориям, по годам, по местам и по способу оплаты. Сводку за месяц пришлём и в Telegram 1–3 числа.", "STATS", "ALL"),
        ),
    )
    val copies = GuideTopic(
        "copies", "Копия и новый телефон", "Копии",
        listOf(
            TourStep("set_file", "Файл копии", "Весь журнал одним файлом: машины, записи, фото, документы. Выгрузите или отправьте себе в Telegram или на почту.", screen = GuideScreen.SETTINGS),
            TourStep("set_folder", "Автокопия в папку", "Приложение само сохраняет копию раз в несколько дней. Выберите папку Google Диска — копия будет и вне телефона.", screen = GuideScreen.SETTINGS),
            TourStep("set_file", "Пароль на копию", "Внутри «Файл копии». Защищает все копии: файл, папку, облако и Telegram. Не забудьте пароль — без него копию не открыть.", screen = GuideScreen.SETTINGS),
            TourStep(null, "Новый телефон", "Поставьте АвтоЖурнал → Настройки → «Файл копии» → «Загрузить из файла» → «Заменить всё». Журнал вернётся. Настройки и Telegram подключите заново.", screen = GuideScreen.SETTINGS),
        ),
    )
    val telegram = GuideTopic(
        "telegram", "Telegram: напоминания и сводка", "Telegram",
        listOf(
            TourStep("set_tg", "Подключить один раз", "Нажмите здесь, а в Telegram — «Старт» у бота @AvtoJournal_bot.", screen = GuideScreen.SETTINGS),
            TourStep(null, "Что будет приходить", "Копия журнала по расписанию. Напоминания о ТО и документах — дублем: доходят, даже если телефон спрятал уведомление. 1–3 числа — сводка за месяц.", screen = GuideScreen.SETTINGS),
            TourStep(null, "Всё настраивается", "Что присылать — выбирается здесь же, в Настройках, после подключения. Отключить можно в любой момент.", screen = GuideScreen.SETTINGS),
        ),
    )
    val road = GuideTopic(
        "road", "На дороге: осмотр, ДТП, граница", "На дороге",
        listOf(
            TourStep("insp_top", "Осмотр перед поездкой", "Пройдите по списку: «Норма» или «Проблема». Проблемы можно сразу добавить в жалобы мастеру.", "SITUATIONS", "INSPECTION"),
            TourStep("acc_sos", "ДТП", "Сверху — звонок 112, 103, 102 одним нажатием. Ниже — что делать по шагам, фото, номер полиса из Документов и когда можно европротокол.", "SITUATIONS", "ACCIDENT"),
            TourStep("border_top", "Граница", "Список того, что взять, с галочками и дата возврата. Документы из раздела «Документы» проверяются по срокам сами.", "SITUATIONS", "BORDER"),
        ),
    )
    val map = GuideTopic(
        "map", "Карта: АЗС и СТО", "Карта",
        listOf(
            TourStep("map_kinds", "Что рядом", "АЗС, СТО, шиномонтаж, мойки. Выберите вид — останутся только они.", "MAP"),
            TourStep("map_list", "Списком", "Те же места строкой — ближние сверху. Для АЗС — фильтр по топливу, видно ваши чеки: где заправлялись и почём.", "MAP"),
            TourStep("map_add", "Нет места или ошибка?", "Подержите палец на карте — добавить место. В карточке места — «Исправить». Остальные увидят после проверки.", "MAP"),
        ),
    )
    val all = listOf(intro, fuel, plan, docs, parts, money, copies, telegram, road, map)
    /** На своей машине — всё, кроме знакомства с примером. */
    val own = all - intro

    /** Подсказка при первом входе в раздел своей машины (V28-9): текст и тема для «Подробнее» (null — список тем). */
    fun hint(section: String): Pair<String, GuideTopic?>? = when (section) {
        "HOME" -> "Это Главная. Сверху — что пора сделать, ниже — сигналы и последние записи. Кнопка «?» вверху — короткие экскурсии." to null
        "JOURNAL" -> "Это Журнал — все записи. Новая — кнопкой ＋ внизу: заправка, ТО, ремонт. Можно голосом или по фото чека." to fuel
        "MAINTENANCE" -> "Это План. Здесь всё, что меняется по пробегу или времени. Приложение напомнит заранее." to plan
        "DOCUMENTS" -> "Это Документы: страховка, техпаспорт, права — с фото и сроком. Напомним, пока срок не кончился." to docs
        "PASSPORT" -> "Это Паспорт: данные машины, запчасти и шины. Подержите палец на запчасти — артикул скопируется." to parts
        "STATS" -> "Это Статистика: сколько потратили, на что и сколько стоит 1 км." to money
        "MAP" -> "Это Карта: АЗС, СТО, шиномонтаж рядом. Подержите палец на карте — добавить место." to map
        "SITUATIONS" -> "Это «На дороге»: осмотр перед поездкой, что делать при ДТП, что взять на границу." to road
        else -> null
    }
}

/** «1 шаг», «4 шага», «6 шагов». */
fun stepsWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "$n шаг"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n шага"
    else -> "$n шагов"
}

/** «?» → «Что умеет АвтоЖурнал» (V28-1): список тем, пройденные — с галочкой. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicsSheet(done: Set<String>, onPick: (GuideTopic) -> Unit, onDismiss: () -> Unit, topics: List<GuideTopic> = Guides.all) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Что умеет АвтоЖурнал", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(if (topics.contains(Guides.intro)) "Короткие экскурсии на примере. Выберите любую." else "Короткие экскурсии по вашей машине. Выберите любую.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val n = topics.count { it.id in done }
            Text("Изучено $n из ${topics.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            LinearProgressIndicator(progress = { n / topics.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp))
            topics.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(stepsWord(t.steps.size) + if (t.id in done) " · изучено" else " · около минуты",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (t.id in done) "✓" else "›", fontWeight = FontWeight.Bold,
                        color = if (t.id in done) Color(0xFF1B7F3B) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Пометить место на экране для экскурсии. Когда до него дошёл шаг — прокрутить к нему. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tourTarget(key: String): Modifier = composed {
    val req = remember { BringIntoViewRequester() }
    val want = Guide.current?.key == key
    LaunchedEffect(want) {
        if (want) { kotlinx.coroutines.delay(150); runCatching { req.bringIntoView() } }
    }
    DisposableEffect(key) { onDispose { TourRects.rects.remove(key) } }
    this.bringIntoViewRequester(req).onGloballyPositioned { TourRects.rects[key] = it.boundsInRoot() }
}

@Composable
fun TourOverlay(onSkip: () -> Unit, onFinish: () -> Unit) {
    val topic = Guide.topic ?: return
    val steps = topic.steps
    val i = Guide.step
    if (i !in steps.indices) return
    val step = steps[i]
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = step.key?.let { TourRects.rects[it] }?.translate(-origin)
    val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
    val yellow = Color(0xFFFBBF24)
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(Unit) { detectTapGestures { } } // пока идёт экскурсия, нажатия под затемнением не проходят
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color(0xFF0F172A).copy(alpha = 0.62f))
            if (hole != null) {
                val r = Rect(hole.left - pad, hole.top - pad, hole.right + pad, hole.bottom + pad)
                val c = CornerRadius(16.dp.toPx())
                drawRoundRect(Color.Black, r.topLeft, Size(r.width, r.height), c, blendMode = BlendMode.Clear)
                drawRoundRect(yellow, r.topLeft, Size(r.width, r.height), c, style = Stroke(3.dp.toPx()))
            }
        }
        // пузырь: под окном, если окно в верхней половине экрана, иначе над ним
        Layout(content = {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(if (topic.label.isEmpty()) "Шаг ${i + 1} из ${steps.size}" else "${topic.label} · шаг ${i + 1} из ${steps.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (topic.label.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                    Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                    Text(step.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            steps.indices.forEach { k ->
                                Box(Modifier.size(7.dp).clip(CircleShape).background(if (k == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                            }
                        }
                        val last = i == steps.lastIndex
                        if (!last) TextButton(onClick = onSkip) { Text(if (topic.label.isEmpty()) "Пропустить" else "Закрыть") }
                        Spacer(Modifier.width(4.dp))
                        Button(onClick = { if (last) onFinish() else Guide.step = i + 1 }) { Text(if (last) topic.finishLabel else "Дальше") }
                    }
                }
            }
        }) { measurables, cs ->
            val side = 16.dp.roundToPx()
            val p = measurables.first().measure(Constraints(maxWidth = (cs.maxWidth - 2 * side).coerceAtLeast(0), maxHeight = cs.maxHeight))
            layout(cs.maxWidth, cs.maxHeight) {
                val gap = 14.dp.roundToPx()
                val y = when {
                    hole == null -> (cs.maxHeight - p.height) / 2
                    hole.center.y < cs.maxHeight / 2f -> (hole.bottom + pad).toInt() + gap
                    else -> (hole.top - pad).toInt() - gap - p.height
                }.coerceIn(side, (cs.maxHeight - p.height - side).coerceAtLeast(side))
                p.place(side, y)
            }
        }
    }
}

/** Жёлтая плашка над экраном примера (V27-2). */
@Composable
fun DemoPlaque(onDelete: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .tourTarget("demo_plaque")
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFFEF3C7))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Это пример — данные ненастоящие", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFF3F2E00))
            Text("Напоминаний о нём не будет", style = MaterialTheme.typography.bodySmall, color = Color(0xFF7A5A00))
        }
        TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFB42318), fontWeight = FontWeight.Bold) }
    }
}

/** Подсказка раздела на своей машине (V28-9): 1–2 строки, «Понятно» — навсегда, «Подробнее» — тема. */
@Composable
fun SectionHint(text: String, onOk: () -> Unit, onMore: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
    ) {
        Text("💡", modifier = Modifier.padding(end = 8.dp, top = 1.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Row {
                TextButton(onClick = onOk) { Text("Понятно", fontWeight = FontWeight.Bold) }
                TextButton(onClick = onMore) { Text("Подробнее", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
