package com.avtojournal

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avtojournal.backup.ImportMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Проверка крупного шрифта (как на телефонах с увеличенным текстом).
 * Запускается отдельно, после `adb shell settings put system font_scale 1.3` (см. .github/run-ui-tests.sh).
 * На демо-машине проходит главные экраны и вкладки и проверяет каждую надпись:
 *  - слово разорвано на строки (как «Д·из·ел·ь» в Статистике) — ОШИБКА, тест падает;
 *  - надпись обрезана «…» — предупреждение в отчёте bigfont-report.txt (иногда так задумано).
 */
@RunWith(AndroidJUnit4::class)
class BigFontTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val shotsDir by lazy { File(ctx.filesDir, "test-output").apply { mkdirs() } }
    private val broken = LinkedHashSet<String>()
    private val cut = LinkedHashSet<String>()
    private var shotNo = 0

    @Before
    fun loadDemo() {
        val app = ctx.applicationContext as AvtoApp
        app.container.settings.setOnboardingDone(true)
        app.container.settings.setMapOfferClosed(false)
        app.container.settings.setHintsSeen(com.avtojournal.ui.vehicle.CarSection.entries.map { it.name }) // подсказки разделов мешали бы проходу
        runBlocking {
            app.container.db.clearAllTables()
            ins.context.assets.open("AvtoJournal_demo.zip").use { app.container.backup.import(it, ImportMode.MERGE) }
        }
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Пропустить").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Пропустить").performClick(); rule.waitForIdle()
        }
    }

    // ---------- помощники ----------

    private fun waitFor(text: String) {
        rule.waitUntil(15_000) {
            rule.onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Список под клавиатурой ещё едет: ждём, пока строка не постоит на месте секунду (иначе нажатие мимо, 26.12). */
    private fun settled(text: String) {
        val m = hasText(text) and hasClickAction() and hasSetTextAction().not()
        val end = System.currentTimeMillis() + 15_000
        var last: Rect? = null; var same = 0
        while (same < 5 && System.currentTimeMillis() < end) {
            rule.waitForIdle()
            val now = rule.onAllNodes(m).fetchSemanticsNodes().singleOrNull()?.boundsInRoot
            if (now != null && now == last) same++ else same = 0
            last = now; Thread.sleep(200)
        }
    }

    /** Нажать первый нажимаемый элемент с таким текстом (или подписью). */
    private fun click(text: String, role: Role? = null, last: Boolean = false) {
        waitFor(text)
        var m = (hasText(text) or hasContentDescription(text)) and hasClickAction() and hasSetTextAction().not()
        if (role != null) m = m and SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
        rule.waitUntil(10_000) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        val all = rule.onAllNodes(m)
        val node = all[if (last) all.fetchSemanticsNodes().size - 1 else 0]
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
        Thread.sleep(300)
    }

    // пункт меню — в выдвижной панели поверх экрана: берём последний найденный (панель в дереве позже экрана)
    private fun fromMenu(item: String) { click("Ещё"); click(item, last = true) }

    private fun shot(name: String) {
        runCatching {
            val roots = rule.onAllNodes(isRoot())
            val bmp = roots[roots.fetchSemanticsNodes().size - 1].captureToImage().asAndroidBitmap()
            shotNo++
            FileOutputStream(File(shotsDir, "big_%02d_%s.png".format(shotNo, name))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Проверить все надписи на экране. */
    private fun check(screen: String) {
        rule.waitForIdle()
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        for (n in nodes) {
            if (n.config.contains(SemanticsProperties.EditableText)) continue // поля ввода не проверяем
            val res = ArrayList<TextLayoutResult>()
            runCatching { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(res) }
            val l = res.firstOrNull() ?: continue
            val text = l.layoutInput.text.text
            for (i in 0 until l.lineCount - 1) {
                val e = l.getLineEnd(i)
                if (e in 1 until text.length && text[e - 1].isLetter() && text[e].isLetter()) {
                    broken += "$screen: «$text» — слово разорвано на строки (строк: ${l.lineCount})"
                    break
                }
            }
            if (l.lineCount > 0 && l.isLineEllipsized(l.lineCount - 1)) cut += "$screen: «$text»"
        }
    }

    /** Проверить экран целиком: сверху и после нескольких прокруток вниз. */
    private fun checkScreen(screen: String) {
        check(screen)
        shot(screen)
        repeat(3) { step ->
            val lists = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            if (lists.isEmpty()) return
            // самый большой прокручиваемый список — содержимое экрана (а не строка чипов)
            val idx = lists.indices.maxBy { area(lists[it].boundsInRoot) }
            runCatching { rule.onAllNodes(hasScrollAction())[idx].performTouchInput { swipeUp() } }
            rule.waitForIdle()
            check(screen)
            if (step == 1) shot("${screen}_низ")
        }
    }

    private fun area(r: Rect) = r.width * r.height

    // ---------- проход ----------

    @Test
    fun bigFont_noBrokenWords() {
        val scale = ctx.resources.configuration.fontScale
        android.util.Log.w("BigFontTest", "fontScale=$scale")

        waitFor("Демо · Октавия")
        checkScreen("гараж")
        click("Настройки"); click("Спрашивать пробег"); waitFor("Не спрашивать"); checkScreen("настройки_пробег"); click("Назад"); waitFor("Демо · Октавия")
        // V34: «Мой гараж» с длинными названиями
        val gr = (ctx.applicationContext as AvtoApp).container.repository
        runBlocking {
            val car = gr.getVehicles().first().id
            gr.saveStock(com.avtojournal.data.StockItem(id = "big-s", name = "Комплект тормозных колодок передних", brand = "TRW Automotive", price = 14500.0, unit = "компл.", location = "Гараж, верхняя полка",
                vehicleIds = car, returnUntil = System.currentTimeMillis() + 5 * 86_400_000L))
            gr.saveStock(com.avtojournal.data.StockItem(name = "Моторное масло 5W-30 504/507", price = 1500.0, quantity = 5.0, unit = "л"))
            gr.saveEntry(com.avtojournal.data.GarageEntry(kind = "COST", title = "Аренда гаража на Болградской", amount = 12800.0))
            gr.saveEntry(com.avtojournal.data.GarageEntry(kind = "BUY", title = "Щётки стеклоочистителя 600/475", vehicleId = car))
            gr.saveEntry(com.avtojournal.data.GarageEntry(kind = "NOTE", title = "Код от ворот — у Саши"))
        }
        waitFor("Мой гараж"); checkScreen("мои_машины"); click("Мой гараж"); checkScreen("мой_гараж")
        click("Склад"); waitFor("Комплект тормозных колодок передних"); checkScreen("склад")
        click("Комплект тормозных колодок передних"); waitFor("Что с ней сделать"); checkScreen("деталь")
        click("Поставил на машину"); waitFor("На какую машину?"); check("поставил"); click("Отмена")
        click("Назад"); click("+ Положить на склад"); waitFor("Что купили *"); checkScreen("на_склад"); click("Назад")
        click("Назад"); waitFor("Кто и где"); click("Купить"); checkScreen("купить"); click("Купил: Щётки стеклоочистителя 600/475"); check("купил_куда"); click("Отмена"); click("Назад")
        click("Общие расходы"); checkScreen("общие_расходы"); click("Назад")
        click("Мастера"); checkScreen("мастера_магазины"); click("Назад"); waitFor("Кто и где"); click("Назад")
        click("Демо · Октавия")

        checkScreen("главная")
        click("Журнал", Role.Tab); checkScreen("журнал")
        click("План", Role.Tab)
        val hidden = runBlocking {
            val pr = (ctx.applicationContext as AvtoApp).container.repository
            pr.getAllMaintenance().filter { !it.oneTime }.take(2).forEach { pr.saveMaintenance(it.copy(enabled = false)) }
            pr.getAllMaintenance().count { !it.enabled }
        }
        waitFor("Регулярно"); checkScreen("план")
        click("Скрытые ($hidden)"); checkScreen("план_скрытые")
        val title = runBlocking { (ctx.applicationContext as AvtoApp).container.repository.getAllMaintenance().first { !it.enabled }.title }
        click(title); waitFor("Изменить пункт"); check("план_пункт"); shot("план_пункт"); click("Отмена")
        click("Бюджет"); checkScreen("план_бюджет")
        click("Регламент")

        click("Ещё"); check("меню"); shot("меню"); click("Документы", last = true); checkScreen("документы")

        fromMenu("Паспорт"); click("Данные"); checkScreen("паспорт_данные")
        click("Запчасти"); checkScreen("паспорт_запчасти")
        click("Шины"); checkScreen("паспорт_шины")

        fromMenu("Статистика"); click("Месяц"); checkScreen("статистика_месяц")
        click("Год"); checkScreen("статистика_год")
        click("Всё время"); checkScreen("статистика_всё")

        // V33: мастер — из справочника мест машины-примера
        val repo = (ctx.applicationContext as AvtoApp).container.repository
        val shop = runBlocking {
            repo.savePoint(com.avtojournal.data.MyPoint(id = "big-p", name = "Гаражи на Болградской, бокс 14", lat = 45.35, lon = 28.84, notes = "Въезд со двора, работает до 18:00"))
            repo.getPlaces().first { it.name.startsWith("Автосервис") }.also { repo.movePlace(it.id, repo.getPoints().first()) }
        }
        (ctx.applicationContext as AvtoApp).container.offlineMaps.run { cities.value.orEmpty().forEach { delete(it.id) } }
        fromMenu("Карта")
        waitFor("Скачать карту?"); check("карта_скачать"); shot("карта_скачать"); click("Не сейчас")
        runBlocking { (ctx.applicationContext as AvtoApp).container.offlineMaps.store.putCity(com.avtojournal.data.SavedCity("big-c", "Белгород-Днестровский", 46.19, 30.34, 30.0, 1_700_000_000_000, 23_000_000, true)); (ctx.applicationContext as AvtoApp).container.offlineMaps.reload() }
        click("Карты в телефоне"); waitFor("Обновить"); checkScreen("карты_в_телефоне"); click("Скачать ещё город"); waitFor("Какой город скачать?"); check("город"); shot("город"); click("Отмена"); click("Назад")
        click("Список"); waitFor("Гаражи на Болградской, бокс 14"); checkScreen("мои_точки")
        click("Гаражи на Болградской, бокс 14"); waitFor("Кто здесь работает"); check("точка"); shot("точка")
        click(shop.name); waitFor("Что делал"); checkScreen("мастер")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

        fromMenu("На дороге"); click("Осмотр"); checkScreen("на_дороге_осмотр")
        click("ДТП"); checkScreen("на_дороге_дтп")
        click("Граница"); checkScreen("на_дороге_граница")

        // ---- обучение (V28): список тем и каждый шаг каждой темы ----
        click("?"); waitFor("Что умеет АвтоЖурнал"); check("темы"); shot("темы")
        click(com.avtojournal.ui.tour.Guides.fuel.title)
        var first = true
        for (t in com.avtojournal.ui.tour.Guides.all) {
            if (!first) { click("?"); waitFor("Что умеет АвтоЖурнал"); click(t.title) }
            first = false
            val n = t.steps.size
            for (i in 1..n) {
                waitFor("${t.label} · шаг $i из $n")
                Thread.sleep(500)
                check("тема_${t.id}_$i")
                if (i == 1) shot("тема_${t.id}")
                click(if (i == n) t.finishLabel else "Дальше")
            }
        }

        // ---- форма заправки и первый запуск (25.12: «Электро» ломалось по буквам на первом экране) ----
        click("Новая запись"); waitFor("Заправка"); check("окно_плюс"); shot("окно_плюс")
        rule.onAllNodes(hasText("Покупка") and hasClickAction())[0].performClick()
        waitFor("Куда покупку?"); check("куда_покупку"); shot("куда_покупку")
        rule.onNode(hasContentDescription("Назад к выбору")).performClick(); waitFor("Что записать?")
        rule.onAllNodes(hasText("литры, сумма, пробег") and hasClickAction())[0].performClick()
        waitFor("Сохранить запись"); checkScreen("форма_заправки")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        click("Новая запись"); waitFor("Заправка")
        rule.onAllNodes(hasText("работа, запчасти, коды ошибок") and hasClickAction())[0].performClick()
        waitFor("Кто делал"); checkScreen("форма_ремонта")
        // V39: простая покупка и «Ещё не поставили?» — меняем тип в этой же форме
        click("Тип записи"); click("Покупка", last = true)
        waitFor("Производитель"); checkScreen("форма_покупки")
        rule.onNode(hasText("Что купили") and hasSetTextAction()).performTextInput("Фильтр масляный")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); Thread.sleep(800)
        click("+ Ещё деталь"); waitFor("Готово и ещё одну"); check("окно_детали"); shot("окно_детали")
        rule.onNode(hasText("Название *") and hasSetTextAction()).performTextInput("Свечи зажигания")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); Thread.sleep(800)
        click("Готово"); waitFor("Итого"); click("По-разному"); checkScreen("покупка_списком")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Не сохранять"); check("вопрос_назад"); shot("вопрос_назад"); click("Не сохранять"); click("Главная"); waitFor("Обновить")
        click("Обновить"); waitFor("Текущий пробег"); check("окно_пробега"); shot("окно_пробега"); click("Отмена")
        // V41: незаконченная запись на Главной и в «＋»
        run {
            val c = (ctx.applicationContext as AvtoApp).container
            val car = runBlocking { c.repository.observeVehicles().first() }.first()
            c.drafts.save(com.avtojournal.data.Draft("big-d", car.id, type = "PARTS", title = "Покупка: фильтр масляный, масло 5W-30, свечи зажигания и ещё 2", amount = 12750.0, photos = 3))
            waitFor("Незаконченная запись"); checkScreen("черновик_главная")
            c.drafts.clear()
        }
        val app = ctx.applicationContext as AvtoApp
        app.container.settings.setOnboardingDone(false)
        runBlocking { app.container.db.clearAllTables() }
        repeat(40) {
            if (rule.onAllNodesWithText("Мои машины").fetchSemanticsNodes().isEmpty()) {
                rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.waitForIdle(); Thread.sleep(200)
            }
        }
        waitFor("Пока нет автомобилей"); checkScreen("пустой_гараж")
        click("Добавить свою машину"); waitFor("Топливо"); checkScreen("знакомство_1")
        click("Выбрать: Марка"); waitFor("Поиск марки"); check("выбор_марки"); shot("выбор_марки")
        rule.onNode(hasText("Поиск марки") and hasSetTextAction()).performTextInput("мерс")
        settled("Mercedes-Benz"); click("Mercedes-Benz"); waitFor("Модель Mercedes-Benz"); check("выбор_модели"); shot("выбор_модели")
        settled("A-класс"); click("A-класс"); waitFor("Год цифрами"); check("выбор_года"); shot("выбор_года")
        rule.onNode(hasText("Год цифрами") and hasSetTextAction()).performTextInput("2015")
        settled("2015"); click("2015"); checkScreen("знакомство_1_машина")
        rule.onNode(hasText("Пробег сейчас, км *") and hasSetTextAction()).performTextInput("196000")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        Thread.sleep(1500)
        click("Дальше"); waitFor("Когда меняли?"); checkScreen("знакомство_2")

        val report = buildString {
            append("Крупный шрифт: fontScale=$scale\n\n")
            append("РАЗОРВАННЫЕ СЛОВА (ошибка): ${broken.size}\n")
            broken.forEach { append("  ").append(it).append('\n') }
            append("\nОБРЕЗАНО «…» (проверить, задумано ли): ${cut.size}\n")
            cut.forEach { append("  ").append(it).append('\n') }
        }
        File(shotsDir, "bigfont-report.txt").writeText(report)
        android.util.Log.w("BigFontTest", report)

        assertTrue("Шрифт не увеличен (fontScale=$scale) — проверка не имеет смысла", scale >= 1.25f)
        assertTrue("При крупном шрифте слова разорваны на строки:\n" + broken.joinToString("\n"), broken.isEmpty())
    }
}
