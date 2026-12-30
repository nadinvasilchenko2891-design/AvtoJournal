package com.avtojournal

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * «Робот-тестировщик»: проходит приложение как человек — добавляет машину, записи,
 * запчасти, регламент, документ, шины; открывает все вкладки и настройки.
 * На каждом шаге сохраняет скриншот (они прикладываются к сборке на GitHub).
 */
@RunWith(AndroidJUnit4::class)
class UiFlowTest {

    @get:Rule(order = 0)
    val perms: androidx.test.rule.GrantPermissionRule = androidx.test.rule.GrantPermissionRule.grant(
        android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val shotsDir by lazy {
        File(ctx.filesDir, "test-output").apply { mkdirs() }
    }
    private var shotNo = 0

    @Before
    fun clean() {
        val app = ctx.applicationContext as AvtoApp
        runBlocking { app.container.db.clearAllTables() }
        app.container.drafts.clear()
        app.container.settings.setMapOfferClosed() // «Скачать карту?» — в своём сценарии
        app.container.settings.setOnboardingDone(true) // основной сценарий — с пустого гаража
        app.container.settings.clearGuideDone()
        app.container.settings.setHintsSeen(com.avtojournal.ui.vehicle.CarSection.entries.map { it.name }) // подсказки разделов — только в своём сценарии
        rule.waitForIdle()
        // при самом первом запуске приложение могло открыть мастер раньше, чем мы поставили отметку
        if (rule.onAllNodesWithText("Пропустить").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Пропустить").performClick(); rule.waitForIdle()
        }
    }

    // ---------------- помощники ----------------

    private fun SemanticsNodeInteraction.scrollSafe(): SemanticsNodeInteraction {
        try {
            performScrollTo()
        } catch (_: Throwable) {
        }
        return this
    }

    private fun waitFor(text: String, substring: Boolean = false, timeout: Long = 20_000) {
        rule.waitUntil(timeout) {
            rule.onAllNodes(hasText(text, substring = substring) or hasContentDescription(text, substring = substring))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private var keyboardSeen = false

    private fun keyboardVisible(): Boolean = runCatching {
        androidx.core.view.ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
    }.getOrDefault(false)

    /**
     * После ввода дождаться клавиатуры. На только что включённом телефоне она выезжает с опозданием на секунды и
     * поднимает кнопку «Сохранить» — робот нажимал туда, где кнопка была раньше (редкие сбои Android 16, 22.12.2026).
     * В окнах поверх экрана клавиатура отсюда не видна — там ждём недолго.
     */
    private fun waitKeyboard() {
        val end = System.currentTimeMillis() + if (keyboardSeen) 2_000 else 10_000
        while (!keyboardVisible() && System.currentTimeMillis() < end) Thread.sleep(100)
        keyboardSeen = true
    }

    /** Дождаться, пока элемент перестанет двигаться (клавиатура, переход между экранами). */
    private fun waitStill(m: SemanticsMatcher) {
        val end = System.currentTimeMillis() + 5_000
        var last: androidx.compose.ui.geometry.Rect? = null
        while (System.currentTimeMillis() < end) {
            val now = runCatching { rule.onNode(m).fetchSemanticsNode().boundsInRoot }.getOrNull()
            if (now != null && now == last) return
            last = now
            Thread.sleep(150)
        }
    }

    private fun click(text: String, substring: Boolean = false) {
        waitFor(text, substring)
        // поле ввода с таким же текстом — не кнопка: имя машины есть и в уходящей форме, и на карточке в гараже
        val m = (hasText(text, substring = substring) or hasContentDescription(text, substring = substring)) and
            hasClickAction() and hasSetTextAction().not()
        // экран мог ещё переключаться (уходит форма, приходит список) — ждём кликабельный узел и повторяем
        rule.waitUntil(20_000) { rule.onAllNodes(m).fetchSemanticsNodes().size == 1 }
        waitStill(m)
        var last: Throwable? = null
        repeat(3) {
            try {
                rule.onNode(m).scrollSafe().performClick()
                rule.waitForIdle()
                return
            } catch (e: Throwable) {
                last = e; Thread.sleep(400); rule.waitForIdle()
            }
        }
        throw last!!
    }

    private fun clickDesc(desc: String) {
        waitFor(desc)
        rule.onNode(hasContentDescription(desc) and hasClickAction()).scrollSafe().performClick()
        rule.waitForIdle()
    }

    /** Выбрать место в поле-справочнике: открыть список, ввести название, «Добавить …». */
    private fun pickPlace(field: String, name: String) {
        clickDesc(field)
        type("Поиск или новое место", name)
        click("Добавить «$name»")
    }

    private fun tab(name: String) {
        waitFor(name)
        rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .scrollSafe().performClick()
        rule.waitForIdle()
    }

    private fun type(label: String, text: String) {
        // 20 с: на медленном эмуляторе CI поле иногда появляется дольше 10 с (ложные падения 20.12)
        rule.waitUntil(20_000) {
            rule.onAllNodes(hasSetTextAction() and hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
        val node = rule.onNode(hasSetTextAction() and hasText(label)).scrollSafe()
        node.performTextClearance()
        node.performTextInput(text)
        rule.waitForIdle()
        waitKeyboard()
    }

    /** Марка → модель → год: списки открываются друг за другом, поиск понимает кириллицу и опечатки. */
    private fun pickCar(brandQuery: String, brand: String, modelQuery: String, model: String, year: String, shots: Boolean = false) {
        clickDesc("Выбрать: Марка")
        waitFor("Поиск марки")
        if (shots) screen("pick_brand", 1000)
        type("Поиск марки", brandQuery)
        click(brand)
        waitFor("Модель $brand")
        type("Поиск модели", modelQuery)
        waitFor(model)
        if (shots) screen("pick_model", 1000)
        click(model)
        type("Год цифрами", year)
        click(year)
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Год цифрами")).fetchSemanticsNodes().isEmpty() }
    }

    private fun save() = click("Сохранить", substring = true)

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(300)
        try {
            val roots = rule.onAllNodes(isRoot())
            val count = roots.fetchSemanticsNodes().size
            val bmp = roots[count - 1].captureToImage().asAndroidBitmap()
            shotNo++
            val file = File(shotsDir, "%02d_%s.png".format(shotNo, name))
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Throwable) {
            android.util.Log.w("UiFlowTest", "screenshot $name failed", e)
        }
    }

    /** Подождать, не останавливая приложение: при простом Thread.sleep экран в тесте не перерисовывается (урок 26.12: «пустая» карта). */
    private fun idle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { rule.waitForIdle(); Thread.sleep(150) }
        rule.waitForIdle()
    }

    /** Снимок всего экрана телефона: карта (OpenGL), выезжающие листы и клавиатура — обычный снимок их не берёт. */
    private fun screen(name: String, waitMs: Long = 800) {
        idle(waitMs)
        runCatching {
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            shotNo++
            FileOutputStream(File(shotsDir, "%02d_%s.png".format(shotNo, name))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /**
     * Выбрать чип и убедиться, что он выбран. Пока открыта клавиатура, окно сдвигается,
     * и нажатие робота иногда приходится мимо — тогда повторяем.
     */
    private fun selectChip(text: String) {
        repeat(4) {
            rule.waitForIdle()
            if (rule.onAllNodes(hasText(text) and isSelected()).fetchSemanticsNodes().isNotEmpty()) return
            click(text)
            Thread.sleep(300)
        }
        rule.waitUntil(3_000) { rule.onAllNodes(hasText(text) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Окно «+»: дождаться его и выбрать пункт (по подписи — она уникальна). */
    private fun openAdd(option: String) {
        click("Новая запись")
        waitFor("Что записать?")
        rule.waitForIdle()
        click(option)
    }

    /** Прокрутить ленивый список до текста (элемент мог быть ещё не показан). */
    /**
     * Прокрутить список до строки и дождаться её. После «Сохранить» экран ещё переключается
     * (форма уходит, список приходит и обновляется из базы) — поэтому пробуем несколько раз
     * и во всех прокручиваемых контейнерах, а не в первом попавшемся.
     */
    private fun scrollTo(text: String, substring: Boolean = false, timeout: Long = 15_000) {
        val target = hasText(text, substring = substring)
        val end = System.currentTimeMillis() + timeout
        var last: Throwable? = null
        while (System.currentTimeMillis() < end) {
            rule.waitForIdle()
            val n = rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().size
            for (i in 0 until n) {
                try {
                    rule.onAllNodes(hasScrollToNodeAction())[i].performScrollToNode(target)
                    rule.waitForIdle()
                    if (rule.onAllNodes(target).fetchSemanticsNodes().isNotEmpty()) return
                } catch (e: Throwable) { last = e }
            }
            if (n == 0 && rule.onAllNodes(target).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(500)
        }
        throw AssertionError("Не дождался строки «$text» в списке", last)
    }

    private fun scrollToDesc(desc: String) {
        rule.waitForIdle()
        runCatching { rule.onNode(hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasContentDescription(desc)) }
    }

    private fun lazyScroll(text: String) {
        rule.waitForIdle()
        runCatching { rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true)) }
    }

    private fun addFuel(odo: String, liters: String, cost: String) {
        openAdd("литры, сумма, пробег")
        type("Сумма", cost)
        type("Пробег", odo)
        type("Литры", liters)
        save()
        // итог после заправки
        waitFor("Заправка сохранена")
        click("Понятно")
        waitFor("Журнал")
    }

    /** Открыть раздел из меню ☰ (если его нет на нижней панели). */
    private fun fromMenu(item: String) {
        clickDesc("Ещё")
        click(item)
    }

    /** При ошибке — скриншот и «карта» всех элементов экрана для разбора. */
    private fun dumpOnFailure(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            shot("FAILED")
            runCatching {
                val roots = rule.onAllNodes(isRoot())
                val n = roots.fetchSemanticsNodes().size
                val sb = StringBuilder("Ошибка: ${e.message}\n\n")
                for (i in 0 until n) {
                    sb.append("===== root $i (merged) =====\n").append(roots[i].printToString(Int.MAX_VALUE)).append("\n")
                }
                val unmerged = rule.onAllNodes(isRoot(), useUnmergedTree = true)
                for (i in 0 until unmerged.fetchSemanticsNodes().size) {
                    sb.append("===== root $i (unmerged) =====\n").append(unmerged[i].printToString(Int.MAX_VALUE)).append("\n")
                }
                File(shotsDir, "ui-tree.txt").writeText(sb.toString())
            }
            throw e
        }
    }

    /** Первый запуск: машина → «когда меняли?» → готовый план → карточка машины с регламентом. */
    @Test
    fun onboardingCreatesPlan() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        app.container.settings.setOnboardingDone(false)
        waitFor("Пока нет автомобилей")
        click("Добавить свою машину")
        waitFor("Привет! Расскажите про машину")
        shot("onboarding_1")
        pickCar("шкода", "Skoda", "актав", "Octavia", "2015", shots = true)
        type("Пробег сейчас, км *", "196000")
        click("Дизель")
        click("Дальше")
        waitFor("Когда меняли?")
        // первый пункт — моторное масло: «недавно» (кнопок «недавно» по одной на каждый пункт)
        rule.onAllNodes(hasText("недавно") and hasClickAction())[0].performClick()
        rule.waitForIdle()
        shot("onboarding_2")
        click("Дальше")
        waitFor("Готово! Вот ваш план")
        waitFor("Проверить в первую очередь")
        waitFor("По графику")
        shot("onboarding_3")
        click("Открыть машину")
        waitFor("Skoda Octavia", substring = true)
        val v = runBlocking { app.container.repository.getVehicles() }.single()
        val items = runBlocking { app.container.repository.getMaintenance(v.id) }
        org.junit.Assert.assertTrue(items.any { it.title == "Замена масла и фильтра" && it.lastDoneOdometer == 196000 })
        org.junit.Assert.assertTrue(items.none { it.title == "Свечи зажигания" })   // дизель
        org.junit.Assert.assertTrue(app.container.settings.onboardingDone)
    }

    /** Мои точки действительно нарисованы: на снимке экрана есть их розовый цвет. */
    private fun waitPink(name: String) {
        var pink = 0
        val mapEnd = System.currentTimeMillis() + 60_000
        while (pink <= 60 && System.currentTimeMillis() < mapEnd) {
            idle(3000)
            pink = 0
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            for (y in bmp.height / 4 until bmp.height * 3 / 4 step 2) for (x in 0 until bmp.width step 2) if ((bmp.getPixel(x, y) and 0xFFFFFF) == 0xDB2777) pink++
        }
        screen(name, 3000)
        android.util.Log.w("UiFlowTest", "$name: розовых точек на карте: $pink")
        if (pink <= 60) {
            val w = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("dumpsys window")
                .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText() }
            throw AssertionError("Мои точки не видны на карте (розовых пикселей: $pink). Поверх экрана: " + w.lines().filter { "mCurrentFocus" in it }.joinToString { it.trim() })
        }
    }

    /** Карта не загрузилась (сайт карт недоступен) — мои точки всё равно видны; сайт ожил — карта появилась сама. */
    @Test
    fun mapOffline_myPointsVisible() = dumpOnFailure {
        val styles = com.avtojournal.data.MapStyles(java.io.File(ctx.noBackupFilesDir, "map"))
        val real = com.avtojournal.data.MapStyles.base
        styles.clear()
        com.avtojournal.data.MapStyles.base = "https://127.0.0.1:9/"
        // человек в другом городе (Калифорния) — карта всё равно открывается на его точках в Измаиле
        com.avtojournal.ui.map.fakeLocation = 37.422 to -122.084
        try {
            openTestCar()
            runBlocking {
                val repo = (ctx.applicationContext as AvtoApp).container.repository
                repo.savePoint(com.avtojournal.data.MyPoint(id = "p-gar", name = "Гаражи, Болградская", lat = 45.3520, lon = 28.8400))
                repo.savePoint(com.avtojournal.data.MyPoint(id = "p-box", name = "Клушина, бокс 7", lat = 45.3600, lon = 28.8300))
            }
            fromMenu("Карта") // открывается сразу на «Мои»
            waitFor("Карта не загрузилась", substring = true)
            waitPink("map_offline")
            // сайт карт «ожил»: отвечает только если есть интернет — без него проверка на этом заканчивается
            com.avtojournal.data.MapStyles.base = real
            if (com.avtojournal.data.MapStyles(java.io.File(ctx.cacheDir, "map_probe")).download(false) != null) {
                rule.waitUntil(60_000) { rule.onAllNodes(hasText("Карта не загрузилась", substring = true)).fetchSemanticsNodes().isEmpty() }
                waitPink("map_back")
            }
        } finally {
            com.avtojournal.ui.map.fakeLocation = null
            com.avtojournal.data.MapStyles.base = real
        }
    }

    /** V36: предложение → скачать город → выключить интернет по-настоящему → улицы и точки на месте → удалить. */
    @Test
    fun mapDownload_worksWithoutInternet() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val maps = app.container.offlineMaps
        // сайт карт с этого компьютера недоступен — проверять нечего
        if (com.avtojournal.data.MapStyles(java.io.File(ctx.cacheDir, "map_probe")).download(false) == null) return@dumpOnFailure
        val km = com.avtojournal.data.OfflineMaps.radiusKm
        com.avtojournal.data.OfflineMaps.radiusKm = 3.0 // бесплатный сайт зря не нагружаем
        try {
            app.container.settings.setMapOfferClosed(false)
            openTestCar()
            runBlocking {
                app.container.repository.savePoint(com.avtojournal.data.MyPoint(id = "p-gar", name = "Гаражи, Болградская", lat = 45.3520, lon = 28.8400))
                app.container.repository.savePoint(com.avtojournal.data.MyPoint(id = "p-box", name = "Клушина, бокс 7", lat = 45.3600, lon = 28.8300))
            }
            fromMenu("Карта")
            waitFor("Скачать карту?", timeout = 40_000)
            screen("map_offer", 4000)
            click("Скачать")
            runCatching { waitFor("Скачиваю", substring = true, timeout = 5_000); screen("map_downloading", 200) }
            val end = System.currentTimeMillis() + 120_000
            while (maps.cities.value.orEmpty().none { it.done }) {
                check(System.currentTimeMillis() < end) { "город не скачался: ${maps.error.value} ${maps.progress.value}" }
                idle(300)
            }
            val city = maps.cities.value!!.single()
            org.junit.Assert.assertEquals("Измаил", city.name)
            clickDesc("Карты в телефоне")
            waitFor("3 км вокруг", substring = true)
            screen("maps_list")
            click("Скачать ещё город")
            waitFor("Какой город скачать?")
            type("Название города", "Белг")
            waitFor("Белгород-Днестровский")
            screen("city_pick")
            click("Отмена")
            // настоящий «режим без интернета», и просмотренное раньше тоже забыто: остаётся только скачанное
            val cleared = java.util.concurrent.CountDownLatch(1)
            rule.runOnUiThread {
                org.maplibre.android.offline.OfflineManager.getInstance(ctx).clearAmbientCache(object : org.maplibre.android.offline.OfflineManager.FileSourceCallback {
                    override fun onSuccess() { cleared.countDown() }
                    override fun onError(message: String) { cleared.countDown() }
                })
            }
            cleared.await(20, java.util.concurrent.TimeUnit.SECONDS)
            shell("svc wifi disable"); shell("svc data disable")
            maps.served.set(0)
            clickDesc("Назад")
            waitFor("Без интернета", timeout = 40_000)
            waitPink("map_no_internet")
            screen("map_no_internet_later", 12_000)
            val served = maps.served.get()
            android.util.Log.w("UiFlowTest", "из телефона отдано: $served")
            check(served > 5) { "карта не берёт кусочки из телефона: $served" }
            // улицы действительно нарисованы: один цвет не занимает весь экран
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            val colors = HashMap<Int, Int>()
            for (y in bmp.height / 3 until bmp.height * 2 / 3 step 3) for (x in 0 until bmp.width step 3) bmp.getPixel(x, y).let { c -> colors[c] = (colors[c] ?: 0) + 1 }
            val top = colors.values.max() * 100 / colors.values.sum()
            check(top < 93) { "без интернета на карте пусто: один цвет занимает $top%" }
            clickDesc("Карты в телефоне")
            clickDesc("Удалить: Измаил")
            click("Удалить карту")
            waitFor("Скачать город")
            check(runBlocking { maps.store.tile(com.avtojournal.data.Tile(0, 0, 0)) } == null) { "после удаления кусочки остались" }
        } finally {
            shell("svc wifi enable"); shell("svc data enable")
            maps.cities.value.orEmpty().forEach { maps.delete(it.id) }
            com.avtojournal.data.OfflineMaps.radiusKm = km
            app.container.settings.setMapOfferClosed()
        }
    }

    /** Тестовая машина с полной историей (только для робота, в приложение не входит). */
    private fun openTestCar() {
        val app = ctx.applicationContext as AvtoApp
        runBlocking {
            InstrumentationRegistry.getInstrumentation().context.assets.open("AvtoJournal_demo.zip")
                .use { app.container.backup.import(it, com.avtojournal.backup.ImportMode.MERGE) }
        }
        click("Демо · Октавия")
    }

    /** V28: «?» у машины → «Что умеет АвтоЖурнал» → темы «Заправка» (с переходом в запись) и «План». */
    @Test
    fun demoTopics() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        openTestCar()
        click("?")
        waitFor("Что умеет АвтоЖурнал")
        shot("topics")
        click("Заправка и расход")
        waitFor("Заправка · шаг 1 из 4")
        for (n in 2..4) {
            click("Дальше")
            waitFor("Заправка · шаг $n из 4", timeout = 30_000)
            shot("topic_fuel_$n")
        }
        click("Готово")
        waitFor("Демо · Октавия")
        org.junit.Assert.assertTrue("fuel" in app.container.settings.guideDone)
        click("?")
        click("План и напоминания")
        waitFor("План · шаг 1 из 4")
        for (n in 2..4) {
            click("Дальше")
            waitFor("План · шаг $n из 4", timeout = 30_000)
            if (n == 3) shot("topic_plan_3")
        }
        click("Готово")
        waitFor("Демо · Октавия")
        org.junit.Assert.assertTrue("plan" in app.container.settings.guideDone)
    }

    /**
     * V33: мои точки и мастера. В гаражах трое, истории не смешиваются; мастер переезжает — старая запись помнит
     * прежнее место; в записи набрали «Са» — видны два Саши.
     */
    @Test
    fun myMasters() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        openTestCar()
        val vid = "7e57da7a-0000-4c28-b41a-000000000001"
        val day = 86_400_000L
        val t = System.currentTimeMillis()
        val garages = com.avtojournal.data.MyPoint(id = "p-gar", name = "Гаражи, Болградская", lat = 45.3520, lon = 28.8400)
        val box = com.avtojournal.data.MyPoint(id = "p-box", name = "Клушина, бокс 7", lat = 45.3600, lon = 28.8300)
        fun place(id: String, name: String, point: String) = com.avtojournal.data.Place(id = id, name = name, phone = "+380000000000", pointId = point)
        runBlocking {
            repo.savePoint(garages); repo.savePoint(box)
            listOf(place("m-sasha", "Саша", "p-gar"), place("m-sasha2", "Саша", "p-box"), place("m-yura", "Юра", "p-gar"), place("m-vitya", "Витя", "p-gar"))
                .forEach { repo.savePlace(it) }
            suspend fun rec(id: String, who: String, name: String, title: String, ago: Int, cost: Double, w: Long? = null, type: com.avtojournal.data.RecordType = com.avtojournal.data.RecordType.REPAIR) =
                repo.saveRecord(
                    com.avtojournal.data.CarRecord(id = id, vehicleId = vid, type = type, title = title, date = t - ago * day, odometer = 190_000 - ago * 40, cost = cost, place = name, placeId = who, workWarrantyUntil = w),
                    emptyList(), emptyList(), emptyList(), emptyList(),
                )
            rec("r-s1", "m-sasha", "Саша", "Ступичный подшипник", 300, 4100.0)
            rec("r-s2", "m-sasha", "Саша", "Передние стойки и опоры", 40, 3800.0, w = t + 10 * day)
            rec("r-e1", "m-sasha2", "Саша", "Ремонт генератора", 90, 1200.0)
            rec("r-y1", "m-yura", "Юра", "Диагностика двигателя", 70, 500.0, type = com.avtojournal.data.RecordType.DIAG)
            rec("r-v1", "m-vitya", "Витя", "Сварка порога", 110, 2400.0)
        }
        // Главная: гарантия на работу заканчивается
        scrollTo("Гарантия на работу", substring = true)

        // карта → «Мои» → список → точка с тремя мастерами
        fromMenu("Карта") // открывается сразу на «Мои»
        waitFor("Моих точек: 2", substring = true)
        waitPink("map_mine")
        click("Список")
        click("Гаражи, Болградская")
        waitFor("Кто здесь работает")
        waitFor("Юра"); waitFor("Витя"); waitFor("диагностика"); waitFor("сварка")
        screen("point_card")

        // карточка мастера: история только его, переезд
        click("Саша")
        waitFor("Что делал")
        waitFor("Передние стойки и опоры")
        check(rule.onAllNodesWithText("Ремонт генератора").fetchSemanticsNodes().isEmpty()) { "Истории двух Саш смешались" }
        check(rule.onAllNodesWithText("Сварка порога").fetchSemanticsNodes().isEmpty()) { "В истории Саши — работа Вити" }
        click("Переехал")
        waitFor("Куда переехал")
        screen("master_move")
        click("Клушина, бокс 7")
        waitFor("Где работал раньше")
        waitFor("Гаражи, Болградская")
        shot("master_card")
        runBlocking {
            val old = repo.getRecord("r-s2")!!
            org.junit.Assert.assertEquals("Гаражи, Болградская", old.placeWhere)
            org.junit.Assert.assertEquals("p-gar", old.pointId)
            org.junit.Assert.assertEquals("p-box", repo.getPlaces().first { it.id == "m-sasha" }.pointId)
        }
        // старая запись показывает прежнее место
        click("Передние стойки и опоры")
        waitFor("Гаражи, Болградская")
        shot("record_where")
        clickDesc("Назад")
        waitFor("Где работал раньше")
        clickDesc("Назад")

        // новая запись: «Са» — два Саши и «Новый»
        openAdd("работа, запчасти, коды ошибок")
        type("Что сделали", "Стойки стабилизатора")
        type("Сумма", "700")
        type("Кто делал", "Са")
        waitFor("Новый: «Са»")
        waitFor("электрика", substring = true)
        screen("record_who", 1500)
        // оба Саши и «Новый» видны над клавиатурой
        rule.onNode(hasText("Новый: «Са»")).assertIsDisplayed()
        rule.onNode(hasText("электрика", substring = true)).assertIsDisplayed()
        rule.onAllNodes(hasText("ходовая", substring = true) and hasClickAction())[0].performClick()
        waitFor("Клушина, бокс 7")
        click("Гарантия на работу")
        selectChip("6 месяцев")
        shot("record_warranty")
        save()
        val deadline = System.currentTimeMillis() + 15_000
        var saved: com.avtojournal.data.CarRecord? = null
        while (saved == null && System.currentTimeMillis() < deadline) {
            saved = runBlocking { repo.getRecords(vid) }.firstOrNull { it.title == "Стойки стабилизатора" }
            Thread.sleep(200)
        }
        org.junit.Assert.assertEquals("m-sasha", saved!!.placeId)
        org.junit.Assert.assertEquals("Клушина, бокс 7", saved.placeWhere)
        org.junit.Assert.assertNotNull(saved.workWarrantyUntil)
    }

    /** V34: купить → на склад → часть масла в ТО → остаток лежит, общая сумма не выросла; колодки на другую машину. */
    @Test
    fun myGarage() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun snap() = bg { repo.observeGarage().first() }
        fun left(name: String) = snap().let { g -> g.left(g.items.first { it.name == name }) }
        /** «Потрачено» со всеми машинами и гаражом, как считает первый экран. */
        fun total() = bg { repo.observeAllRecords().first() }.sumOf { it.cost } + snap().let { it.spent(0) - it.counted(0) }
        fun waitDb(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!ok()) { check(System.currentTimeMillis() < end) { "Не дождался: $what" }; rule.waitForIdle(); Thread.sleep(200) }
        }
        bg {
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "g-a", name = "BMW синяя", initialOdometer = 180000))
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "g-b", name = "Octavia белая", initialOdometer = 120000))
        }
        waitFor("Мои машины")
        waitFor("Склад, покупки, общие расходы")
        shot("cars_empty_garage")
        click("Мой гараж")
        waitFor("Кто и где")
        // список «Купить» → на склад
        click("Купить")
        click("Добавить в список")
        type("Что купить *", "Моторное масло 5W-30")
        click("Готово")
        waitFor("в гараж")
        shot("to_buy")
        clickDesc("Купил: Моторное масло 5W-30")
        screen("bought_where")
        click("На склад")
        waitFor("Положить на склад")
        type("Цена за всё", "1500")
        type("Сколько", "5")
        type("Где лежит", "полка 2")
        screen("stock_edit")
        click("Положить на склад")
        waitDb("масло на складе") { snap().items.size == 1 && snap().toBuy.isEmpty() }
        org.junit.Assert.assertEquals("л", snap().items.single().unit)
        clickDesc("Назад")
        click("Общие расходы")
        click("+ Расход")
        type("На что *", "Аренда гаража")
        type("Сумма *", "800")
        click("Готово")
        waitFor("Аренда гаража")
        shot("garage_costs")
        clickDesc("Назад")
        bg {
            repo.saveStock(com.avtojournal.data.StockItem(id = "g-pads", name = "Колодки передние", brand = "TRW", price = 1450.0, vehicleIds = "g-a,g-b", returnUntil = System.currentTimeMillis() + 9 * 86_400_000L))
            repo.saveStock(com.avtojournal.data.StockItem(id = "g-lamp", name = "Лампа H7", price = 200.0, quantity = 2.0, vehicleIds = "g-b"))
        }
        click("+ Добавить заметку")
        type("О чём *", "Код от ворот — у Саши")
        click("Готово")
        waitFor("Код от ворот — у Саши")
        shot("my_garage")
        click("Склад")
        waitFor("Колодки передние")
        shot("stock")
        org.junit.Assert.assertEquals(3950.0, total(), 0.01)
        clickDesc("Назад"); clickDesc("Назад")
        waitFor("Мои машины")
        shot("cars_with_garage")

        // ТО у BMW: «Есть на складе» → 4,3 л
        click("BMW синяя")
        openAdd("работа, запчасти, коды ошибок")
        type("Что сделали", "Замена масла")
        waitFor("Есть на складе")
        clickDesc("Взять со склада: Моторное масло 5W-30")
        type("Лежит 5 л", "4,3")
        screen("take_from_stock")
        click("Взять в запись")
        waitFor("Детали со склада уже посчитаны", substring = true)
        shot("record_with_stock")
        save()
        waitDb("запись с маслом") { left("Моторное масло 5W-30") == 0.7 }
        org.junit.Assert.assertEquals(1290.0, bg { repo.getRecords("g-a") }.single().cost, 0.01)
        org.junit.Assert.assertEquals("общая сумма не выросла", 3950.0, total(), 0.01)

        // со склада — сразу на вторую машину
        rule.waitForIdle()
        clickDesc("Назад")
        rule.waitForIdle()
        if (rule.onAllNodes(hasText("Мои машины")).fetchSemanticsNodes().isEmpty()) clickDesc("Назад")
        click("Мой гараж")
        click("Склад")
        click("Колодки передние")
        waitFor("Что с ней сделать")
        shot("stock_item")
        click("Поставил на машину")
        click("Octavia белая")
        screen("install")
        click("Дальше")
        waitFor("Кто делал")
        waitFor("Колодки передние")
        save()
        waitDb("колодки на машине") { left("Колодки передние") == 0.0 }
        waitFor("Куда ушло")
        waitFor("Octavia белая")
        org.junit.Assert.assertEquals(3950.0, total(), 0.01)
        clickDesc("Назад")
        // лишнюю лампу продали
        click("Лампа H7")
        click("Продал")
        type("Сколько", "1")
        type("За сколько продали *", "80")
        click("Готово")
        waitDb("лампа продана") { left("Лампа H7") == 1.0 }
        org.junit.Assert.assertEquals(3870.0, total(), 0.01)
        clickDesc("Назад")
        click("Ушло")
        waitFor("Колодки передние")
        shot("stock_gone")
    }

    /** V38: в «＋» только ручной ввод; «Покупка» — на машину, на склад, в общие расходы; к записи — несколько фото из галереи. */
    @Test
    fun purchaseAndPhotos() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun snap() = bg { repo.observeGarage().first() }
        fun records() = bg { repo.getRecords("p-a") }
        fun total() = bg { repo.observeAllRecords().first() }.sumOf { it.cost } + snap().let { it.spent(0) - it.counted(0) }
        fun waitDb(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!ok()) { check(System.currentTimeMillis() < end) { "Не дождался: $what" }; rule.waitForIdle(); Thread.sleep(200) }
        }
        fun photo(color: Int): android.net.Uri {
            val uri = app.container.photos.newCameraUri()
            val bmp = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            FileOutputStream(File(File(ctx.cacheDir, "camera"), uri.lastPathSegment!!)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            return uri
        }
        bg {
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "p-a", name = "BMW синяя", initialOdometer = 180000))
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "p-b", name = "Octavia белая", initialOdometer = 120000))
        }
        click("BMW синяя")
        androidx.test.espresso.intent.Intents.init()
        try {
            // вместо системной галереи сразу «выбираем» два снимка
            val two = listOf(photo(android.graphics.Color.RED), photo(android.graphics.Color.BLUE))
            androidx.test.espresso.intent.Intents.intending(org.hamcrest.Matchers.not(androidx.test.espresso.intent.matcher.IntentMatchers.isInternal()))
                .respondWithFunction {
                    val clip = android.content.ClipData.newRawUri("", two[0]).apply { addItem(android.content.ClipData.Item(two[1])) }
                    android.app.Instrumentation.ActivityResult(
                        android.app.Activity.RESULT_OK,
                        android.content.Intent().apply { clipData = clip; addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) },
                    )
                }
            // 1) окно «＋»: голоса и чтения по фото нет
            click("Новая запись"); waitFor("Что записать?")
            listOf("Сказать голосом", "Одометр", "Колонка, чек").forEach { rule.onAllNodes(hasText(it)).assertCountEquals(0) }
            screen("add_sheet_v38")
            click("Покупка"); waitFor("Куда покупку?"); screen("purchase_where")
            click("Назад к выбору"); waitFor("Что записать?")
            // 2) заправка вручную и два фото
            click("литры, сумма, пробег")
            waitFor("Литры")
            listOf("Сказать голосом", "Пробег по фото").forEach { rule.onAllNodes(hasContentDescription(it)).assertCountEquals(0) }
            type("Сумма", "2096"); type("Литры", "40")
            click("Фото или файл", substring = true); click("Галерея")
            idle(1500)
            shot("fuel_photos")
            save()
            waitDb("заправка") { records().size == 1 }
            org.junit.Assert.assertEquals("оба снимка у записи", 2, bg { repo.getPhotos(records().single().id) }.size)
            idle(1000)
            if (rule.onAllNodes(hasText("Понятно")).fetchSemanticsNodes().isNotEmpty()) click("Понятно")
            // 3) покупка на эту машину
            openAdd("на машину, в гараж или общий расход"); click("На эту машину")
            waitFor("Производитель"); idle(800)
            listOf("Работа", "Регламент", "Запчасть", "Пробег").forEach { rule.onAllNodes(hasText(it)).assertCountEquals(0) }
            type("Что купили", "Щётки стеклоочистителя"); type("Цена за всё", "640"); type("Производитель", "Bosch")
            shot("purchase_car")
            save()
            waitDb("покупка на машину") { records().any { it.type == com.avtojournal.data.RecordType.PARTS && it.cost == 640.0 } }
            // 4) в гараж, на склад — и обратно к машине
            openAdd("на машину, в гараж или общий расход"); click("В гараж, на склад")
            waitFor("Куда деталь")
            type("Что купили", "Фильтр салона"); type("Цена за всё", "380"); type("Где лежит", "Полка 2")
            screen("purchase_garage")
            click("Сохранить в гараж")
            waitDb("деталь на складе") { snap().items.singleOrNull()?.let { it.price == 380.0 && it.location == "Полка 2" } == true && records().none { it.title == "Фильтр салона" } }
            waitFor("Новая запись")
            // 5) общий расход
            openAdd("на машину, в гараж или общий расход"); click("Общий расход")
            type("На что *", "Перчатки"); type("Сумма *", "150")
            screen("purchase_cost")
            click("Готово")
            waitDb("общий расход") { snap().costs.singleOrNull()?.amount == 150.0 }
            org.junit.Assert.assertEquals("на машину попало только её", 2736.0, records().sumOf { it.cost }, 0.01)
            org.junit.Assert.assertEquals("каждая сумма один раз", 3266.0, total(), 0.01)
            // 6) «ДТП»: сразу несколько фото из галереи
            fromMenu("На дороге"); click("ДТП")
            waitFor("Фото с места")
            click("Галерея", substring = true)
            waitFor("Добавлено фото: 2")
        } finally { androidx.test.espresso.intent.Intents.release() }
    }

    /** V41: «Назад» спрашивает, только если есть что терять; приложение закрыли — черновик ждёт на Главной и в «＋», вместе с фото. */
    @Test
    fun nothingTypedIsLost() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        val drafts = app.container.drafts
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun records() = bg { repo.getRecords("d-a") }
        fun until(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!ok()) { check(System.currentTimeMillis() < end) { "Не дождались: $what" }; rule.waitForIdle(); Thread.sleep(200) }
        }
        fun systemBack() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        bg { repo.saveVehicle(com.avtojournal.data.Vehicle(id = "d-a", name = "Octavia белая", initialOdometer = 200000)) }
        click("Octavia белая")
        // ничего не вписали — выходим без вопросов
        openAdd("на машину, в гараж или общий расход"); click("На эту машину"); waitFor("Производитель"); idle(600)
        // под пустым полем названий нет; со второй буквы — подходящие, и в окне детали тоже
        fun none(t: String) = rule.onAllNodes(hasText(t)).assertCountEquals(0)
        none("Аккумулятор")
        type("Что купили", "колод"); waitFor("Колодки передние"); none("Аккумулятор")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); screen("hints_buy")
        click("Колодки передние"); idle(400); none("Колодки задние"); waitFor("Колодки передние")
        click("+ Ещё деталь"); waitFor("Готово и ещё одну"); none("Фильтр салона")
        type("Название *", "фильтр сал"); waitFor("Фильтр салона"); screen("hints_part"); click("Фильтр салона"); idle(400); waitFor("Фильтр салона")
        click("Отмена"); clickDesc("Назад"); waitFor("Не сохранять"); click("Не сохранять"); waitFor("Обновить")
        // открыли и ничего не вписали — выходим без вопросов
        openAdd("на машину, в гараж или общий расход"); click("На эту машину"); waitFor("Производитель"); idle(600)
        clickDesc("Назад"); waitFor("Обновить")
        // вписали — спрашивает и системная «Назад», и стрелка вверху
        openAdd("на машину, в гараж или общий расход"); click("На эту машину"); waitFor("Производитель")
        type("Что купили", "Фильтр масляный"); type("Цена за всё", "350")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); idle(600)
        systemBack(); waitFor("Сохранить запись?"); waitFor("Покупка: фильтр масляный", substring = true)
        screen("leave_ask")
        click("Продолжить ввод"); waitFor("Фильтр масляный")
        clickDesc("Назад"); waitFor("Сохранить запись?"); click("Не сохранять"); waitFor("Обновить"); idle(600)
        org.junit.Assert.assertTrue("не сохранили — ни записи, ни черновика", records().isEmpty() && drafts.all.value.isEmpty())
        // «Сохранить» прямо из вопроса
        openAdd("на машину, в гараж или общий расход"); click("На эту машину"); waitFor("Производитель")
        type("Что купили", "Щётки"); type("Цена за всё", "640")
        clickDesc("Назад"); waitFor("Сохранить запись?"); click("Сохранить")
        until("запись сохранена") { records().singleOrNull()?.cost == 640.0 }
        waitFor("Обновить")

        // две детали и фото; приложение закрыли на середине третьей
        androidx.test.espresso.intent.Intents.init()
        try {
            androidx.test.espresso.intent.Intents.intending(org.hamcrest.Matchers.not(androidx.test.espresso.intent.matcher.IntentMatchers.isInternal()))
                .respondWithFunction {
                    val uri = app.container.photos.newCameraUri()
                    val bmp = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(100, 116, 139)) }
                    FileOutputStream(File(File(ctx.cacheDir, "camera"), uri.lastPathSegment!!)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    android.app.Instrumentation.ActivityResult(
                        android.app.Activity.RESULT_OK,
                        android.content.Intent().apply { clipData = android.content.ClipData.newRawUri("", uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) },
                    )
                }
            openAdd("на машину, в гараж или общий расход"); click("На эту машину")
            type("Что купили", "Фильтр масляный"); type("Цена за всё", "350")
            click("Фото или файл", substring = true); click("Галерея"); idle(1500)
        } finally { androidx.test.espresso.intent.Intents.release() }
        click("+ Ещё деталь"); waitFor("Готово и ещё одну")
        type("Название *", "Масло 5W-30"); type("Цена за всё", "1500"); click("Готово и ещё одну"); idle(800)
        type("Название *", "Свечи"); type("Цена за всё", "900")
        until("черновик записан") { drafts.all.value.singleOrNull()?.state?.contains("Свечи") == true }
        val old = rule.activity
        rule.runOnUiThread { old.finish() }
        until("приложение закрыто") { old.isDestroyed }
        val again = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            waitFor("Незаконченная запись"); waitFor("Покупка: фильтр масляный, масло 5W-30", substring = true)
            org.junit.Assert.assertEquals("в Журнал и суммы не попало", listOf(640.0), records().map { it.cost })
            // уборка мусора при запуске не стирает снимок черновика, и с диска он читается
            bg { repo.cleanupOrphanPhotos() }
            val d = com.avtojournal.data.DraftStore(File(ctx.filesDir, "drafts")).all.value.single()
            org.junit.Assert.assertTrue(d.newPhotos.single().let { app.container.photos.file(it).length() > 0 })
            screen("draft_list")
            click("Octavia белая"); waitFor("Обновить"); waitFor("Незаконченная запись")
            screen("draft_home")
            clickDesc("Новая запись"); waitFor("Продолжить незаконченную")
            screen("draft_plus")
            click("Продолжить незаконченную", substring = true)
            // окно третьей детали открылось снова, вписанное на месте
            waitFor("Готово и ещё одну"); waitFor("Свечи"); click("Готово")
            waitFor("Продолжаем с того места, где остановились"); waitFor("Итого")
            waitFor(com.avtojournal.ui.Fmt.money(2750.0, "").trim(), substring = true)
            screen("draft_again")
            save()
            until("покупка сохранена") { records().any { it.cost == 2750.0 } }
            val r = records().first { it.cost == 2750.0 }
            org.junit.Assert.assertEquals(1, bg { repo.getPhotos(r.id) }.count { app.container.photos.file(it.fileName).exists() })
            until("черновика больше нет") { drafts.all.value.isEmpty() }
            waitFor("Обновить"); idle(500)
            rule.onAllNodes(hasText("Незаконченная запись")).assertCountEquals(0)
            // готовая запись: передумали — остаётся прежней
            tab("Журнал"); click("Щётки"); waitFor("Производитель"); type("Производитель", "Bosch")
            clickDesc("Назад"); waitFor("Сохранить изменения?"); click("Не сохранять"); idle(600)
            org.junit.Assert.assertEquals("", bg { repo.getParts(records().first { it.title == "Щётки" }.id) }.single().brand)
        } finally { again.close() }
    }

    /** V42: пробег только вписанный; прикидка — лишь вопрос (карточка, уведомление); срок вопроса — в Настройках. */
    @Test
    fun realMileage() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        val day = 86_400_000L
        val t = System.currentTimeMillis()
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun n(v: Int) = com.avtojournal.ui.Fmt.number(v)
        fun until(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 20_000
            while (!ok()) { check(System.currentTimeMillis() < end) { "Не дождались: $what" }; rule.waitForIdle(); Thread.sleep(200) }
        }
        fun none(s: String) = rule.onAllNodes(hasText(s, substring = true)).assertCountEquals(0)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        bg {
            // ~69 км в день, последняя запись 14 дней назад: по вписанному до масла 1 300 км, по расчёту — около 340
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "r-a", name = "Octavia белая", createdAt = t - 90 * day))
            repo.saveMaintenance(com.avtojournal.data.MaintenanceItem(id = "r-oil", vehicleId = "r-a", title = com.avtojournal.data.Maintenance.OIL_TITLE, intervalKm = 15_000, lastDoneOdometer = 189_454, lastDoneDate = t - 200 * day))
            listOf(60 to 200_000, 14 to 203_154).forEach { (ago, km) ->
                repo.saveRecord(
                    com.avtojournal.data.CarRecord(id = "r-$ago", vehicleId = "r-a", type = com.avtojournal.data.RecordType.FUEL, title = "Заправка", date = t - ago * day, odometer = km, liters = 40.0, cost = 2000.0),
                    emptyList(), emptyList(), emptyList(), emptyList(),
                )
            }
        }
        // список машин и Главная: настоящее число, когда вписано, и вопрос вместо «всё в порядке»
        waitFor("${n(203_154)} км · вписан 14 дней назад"); waitFor("Впишите пробег"); waitFor("впишите пробег"); none("всё в порядке")
        screen("odo_list")
        click("Octavia белая"); waitFor("${n(203_154)} км"); waitFor("вписан 14 дней назад, обновите")
        waitFor("Возможно, скоро менять масло"); waitFor("ещё ${n(1300)} км", substring = true)
        none("Всё в порядке"); none("~${n(204_000).take(3)}")
        screen("odo_ask")
        // План — от вписанного
        tab("План"); waitFor("Сроки — от ${n(203_154)} км, вписан 14 дней назад"); waitFor("через 1\u00A0300\u00A0км")
        screen("odo_plan"); tab("Главная")

        // новая запись: поле пустое, подсказка «Последний»; отметили масло без пробега — предупредили
        openAdd("работа, запчасти, коды ошибок"); waitFor("Последний: ${n(203_154)}")
        org.junit.Assert.assertEquals("", rule.onNode(hasSetTextAction() and hasText("Пробег")).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        type("Что сделали", "Лампочка"); type("Сумма", "120")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); screen("odo_record")
        save()
        until("запись сохранена") { bg { repo.getRecords("r-a") }.any { it.title == "Лампочка" } }
        org.junit.Assert.assertNull("прикидку в запись не пишем", bg { repo.getRecords("r-a") }.first { it.title == "Лампочка" }.odometer)
        waitFor("Обновить")
        // жалоба — без придуманного пробега
        openAdd("стучит, тянет…"); type("Что беспокоит", "Стук справа"); click("Сохранить")
        until("жалоба сохранена") { bg { repo.observeComplaints("r-a").first() }.isNotEmpty() }
        org.junit.Assert.assertNull(bg { repo.observeComplaints("r-a").first() }.single().odometer)

        // уведомление спрашивает раньше срока и объясняет зачем; ответ — прямо в нём
        bg { repo.saveVehicle(repo.getVehicle("r-a")!!.copy(odometerPromptDays = 30)) }
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        com.avtojournal.notify.DailyWorker.runNow(ctx, force = false)
        val id = com.avtojournal.notify.Notifier.odometerNotificationId("r-a")
        until("вопрос о пробеге") { nm.activeNotifications.any { it.id == id } }
        val x = nm.activeNotifications.first { it.id == id }.notification.extras
        org.junit.Assert.assertEquals("Octavia белая: какой сейчас пробег?", x.getCharSequence("android.title").toString())
        org.junit.Assert.assertTrue(x.getCharSequence("android.text").toString().startsWith("Возможно, скоро менять масло. Последний вписанный пробег: ${n(203_154)} км, 14 дней назад"))
        shell("cmd statusbar expand-notifications"); screen("odo_note", 2500); shell("cmd statusbar collapse"); idle(1000)
        fun answer(km: String) {
            val i = android.content.Intent(ctx, com.avtojournal.notify.OdometerReceiver::class.java).putExtra(com.avtojournal.notify.Notifier.EXTRA_VEHICLE_ID, "r-a")
            val input = androidx.core.app.RemoteInput.Builder(com.avtojournal.notify.Notifier.KEY_ODOMETER_INPUT).build()
            androidx.core.app.RemoteInput.addResultsToIntent(arrayOf(input), i, android.os.Bundle().apply { putCharSequence(com.avtojournal.notify.Notifier.KEY_ODOMETER_INPUT, km) })
            ctx.sendBroadcast(i)
        }
        answer("2039000"); idle(1500)
        org.junit.Assert.assertTrue("лишняя цифра не сохраняется", bg { repo.getReadings("r-a") }.isEmpty())
        answer("203900"); until("пробег из уведомления") { bg { repo.getReadings("r-a") }.any { it.odometer == 203_900 } }
        waitFor("${n(203_900)} км"); waitFor("вписан сегодня"); none("Возможно")
        // то же число — в окне «Обновить»; теперь масло действительно скоро
        click("Обновить"); waitFor("Последний: ${n(203_900)} км, вписан сегодня")
        type("Пробег с приборной панели", "2041000"); waitFor("Нет ли лишней цифры?", substring = true)
        type("Пробег с приборной панели", "204100"); click("Сохранить")
        waitFor("${n(204_100)} км"); waitFor("Замена масла и фильтра — 354\u00A0км")
        screen("odo_done")

        // вписали лишнюю цифру и сохранили — убираем; число из записи ведёт в запись
        click("Обновить"); type("Пробег с приборной панели", "2041000"); click("Сохранить"); waitFor("${n(2_041_000)} км")
        click("Обновить"); waitFor("Вписан неверно? Убрать"); screen("odo_wrong")
        click("Вписан неверно? Убрать"); waitFor("Последним станет ${n(204_100)} км", substring = true); screen("odo_remove")
        click("Убрать"); waitFor("Последний: ${n(204_100)} км, вписан сегодня"); click("Отмена"); waitFor("${n(204_100)} км")
        org.junit.Assert.assertEquals(listOf(203_900, 204_100), bg { repo.getReadings("r-a") }.map { it.odometer }.sorted())
        bg { repo.getReadings("r-a").forEach { repo.deleteReading(it.id) } }; waitFor("${n(203_154)} км")
        click("Обновить"); waitFor("Он из записи «Заправка»."); screen("odo_from_record"); click("Неверный? Открыть запись")
        waitFor("203154"); clickDesc("Назад"); waitFor("Обновить")

        // Настройки: срок вопроса у машины
        clickDesc("Назад"); clickDesc("Настройки")
        fun days() = bg { repo.getVehicle("r-a") }!!.odometerPromptDays
        click("Спрашивать пробег"); screen("odo_settings")
        for ((chip, d) in listOf("7 дней" to 7, "Не спрашивать" to 0, "14 дней" to 14)) { click(chip); until(chip) { days() == d } }
        click("Своё"); type("Через сколько дней", "21"); until("своё число") { days() == 21 }
        waitFor("раз в 21 день")
        androidx.test.espresso.Espresso.closeSoftKeyboard(); screen("odo_settings_own")
    }

    /** V40: несколько деталей одной покупкой: общий магазин и сумма, у каждой детали свои фото, чек отдельно. */
    @Test
    fun purchaseList() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun rec() = bg { repo.getRecords("l-a") }.singleOrNull()
        fun photo(color: Int): android.net.Uri {
            val uri = app.container.photos.newCameraUri()
            val bmp = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            FileOutputStream(File(File(ctx.cacheDir, "camera"), uri.lastPathSegment!!)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            return uri
        }
        bg { repo.saveVehicle(com.avtojournal.data.Vehicle(id = "l-a", name = "Octavia белая", initialOdometer = 200000)) }
        click("Octavia белая")
        androidx.test.espresso.intent.Intents.init()
        try {
            androidx.test.espresso.intent.Intents.intending(org.hamcrest.Matchers.not(androidx.test.espresso.intent.matcher.IntentMatchers.isInternal()))
                .respondWithFunction {
                    val clip = android.content.ClipData.newRawUri("", photo(android.graphics.Color.rgb(100, 116, 139)))
                    android.app.Instrumentation.ActivityResult(
                        android.app.Activity.RESULT_OK,
                        android.content.Intent().apply { clipData = clip; addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) },
                    )
                }
            openAdd("на машину, в гараж или общий расход"); click("На эту машину")
            // одна деталь — простая форма; её фото останется у неё
            type("Что купили", "Фильтр масляный"); type("Цена за всё", "350"); type("Производитель", "MANN")
            click("Фото или файл", substring = true); click("Галерея"); idle(1500)
            click("+ Ещё деталь")
            waitFor("Готово и ещё одну")
            type("Название *", "Масло 5W-30"); type("Цена за всё", "1500"); type("Сколько, л", "5")
            click("Готово и ещё одну"); idle(800)
            type("Название *", "Свечи зажигания"); type("Цена за всё", "900"); type("Сколько", "4")
            clickDesc("Фото детали"); click("Галерея"); idle(1500)
            screen("purchase_list_dialog")
            click("Готово"); waitFor("Итого"); waitFor(com.avtojournal.ui.Fmt.money(2750.0, "").trim(), substring = true)
            // чек — ко всей покупке
            click("Фото или файл", substring = true); click("Галерея"); idle(1500)
            screen("purchase_list")
            save()
            val end = System.currentTimeMillis() + 15_000
            while (rec() == null) { check(System.currentTimeMillis() < end) { "Не сохранилось" }; rule.waitForIdle(); Thread.sleep(200) }
        } finally { androidx.test.espresso.intent.Intents.release() }
        val r = rec()!!
        val parts = bg { repo.getParts(r.id) }.associateBy { it.name }
        fun photosOf(id: String) = bg { repo.getPhotos(r.id) }.count { it.partId == id }
        org.junit.Assert.assertEquals("Фильтр масляный, масло 5W-30, свечи зажигания", r.title)
        org.junit.Assert.assertEquals(2750.0, r.cost, 0.01)
        org.junit.Assert.assertEquals(listOf(1, 0, 1, 1), listOf(photosOf(parts["Фильтр масляный"]!!.id), photosOf(parts["Масло 5W-30"]!!.id), photosOf(parts["Свечи зажигания"]!!.id), photosOf("")))
        // открыли снова — тот же список
        tab("Журнал"); click(r.title); waitFor("Итого"); waitFor("Чек и общие фото")
        rule.onAllNodes(hasText("Работа")).assertCountEquals(0)
        // «По-разному»: свечи — в гараж, остальное на машине
        fun snap() = bg { repo.observeGarage().first() }
        click("По-разному"); clickDesc("Куда: Свечи зажигания"); waitFor("В гараж уйдёт", substring = true)
        screen("purchase_mix")
        click("Сохранить: машина 2, гараж 1")
        waitFor("Фильтр масляный, масло 5W-30")
        val candles = snap().items.single()
        org.junit.Assert.assertEquals("Свечи зажигания", candles.name)
        org.junit.Assert.assertEquals("своё фото и чек", listOf(1, 1), listOf(candles.photoFiles().size, candles.receiptFiles().size))
        org.junit.Assert.assertEquals(listOf(1850.0, 900.0), listOf(rec()!!.cost, snap().spent(0)))
        click("Фильтр масляный, масло 5W-30"); waitFor("Итого")
        // фото чека отнесли к маслу, масло удалили — фото ушло вместе с ним; деталь одна — снова простая форма
        clickDesc("Открыть фото 1")
        click("Чьё это фото: чек и общие ▾"); idle(500)
        // «Масло» есть и в списке под снимком — нужен пункт меню, он выше всех
        (hasText("Масло 5W-30") and hasClickAction()).let { m -> rule.onAllNodes(m)[rule.onAllNodes(m).fetchSemanticsNodes().size - 1].performClick() }; waitFor("Чьё это фото: Масло 5W-30 ▾")
        clickDesc("Закрыть")
        click("Масло 5W-30"); click("Удалить запчасть"); waitFor("Удалить запчасть?"); rule.onNode(hasText("Удалить") and hasClickAction()).performClick()
        waitFor("Производитель"); waitFor("Ещё не поставили?")
        save(); waitFor("Фильтр масляный")
        val t = System.currentTimeMillis() + 15_000
        while (rec()!!.cost != 350.0) { check(System.currentTimeMillis() < t) { "Сумма ${rec()!!.cost}" }; rule.waitForIdle(); Thread.sleep(200) }
        org.junit.Assert.assertEquals("Фильтр масляный", rec()!!.title)
        org.junit.Assert.assertEquals(listOf(1, 0), listOf(photosOf(parts["Фильтр масляный"]!!.id), photosOf("")))
    }

    /** V39: купленная, но не поставленная деталь — из Журнала на склад гаража; фото, цена и пробег целы, сумма та же. */
    @Test
    fun purchaseToStock() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        val repo = app.container.repository
        val photos = app.container.photos
        fun <T> bg(b: suspend () -> T): T = runBlocking { b() }
        fun snap() = bg { repo.observeGarage().first() }
        fun records() = bg { repo.getRecords("s-a") }
        fun total() = bg { repo.observeAllRecords().first() }.sumOf { it.cost } + snap().let { it.spent(0) - it.counted(0) }
        val day = System.currentTimeMillis() - 26 * 86_400_000L
        bg {
            repo.saveVehicle(com.avtojournal.data.Vehicle(id = "s-a", name = "Octavia белая", initialOdometer = 200000))
            // как у владельца: фирма вписана вместо названия детали, три фото
            listOf(0xFF64748B, 0xFF94A3B8, 0xFF7C8DA5).forEachIndexed { i, c ->
                val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(c.toInt()) }
                FileOutputStream(photos.file("s-$i.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
            repo.saveRecord(
                com.avtojournal.data.CarRecord(id = "s-r", vehicleId = "s-a", type = com.avtojournal.data.RecordType.PARTS, title = "Термостат", date = day, odometer = 210637, cost = 1300.0, laborCost = 0.0),
                (0..2).map { com.avtojournal.data.Photo(recordId = "s-r", fileName = "s-$it.jpg") }, emptyList(),
                listOf(com.avtojournal.data.Part(recordId = "s-r", name = "MAHLE", partNumber = "TI 15 87", shop = "Автомир", price = 1300.0, quantity = 1.0)), emptyList(),
            )
            // покупка с работой открывается подробной формой, как раньше
            repo.saveRecord(
                com.avtojournal.data.CarRecord(id = "s-w", vehicleId = "s-a", type = com.avtojournal.data.RecordType.PARTS, title = "Аккумулятор", date = day - 1000, cost = 3400.0, laborCost = 400.0),
                emptyList(), emptyList(), listOf(com.avtojournal.data.Part(recordId = "s-w", name = "Аккумулятор", price = 3000.0)), emptyList(),
            )
        }
        val was = total()
        click("Octavia белая"); tab("Журнал")
        click("Аккумулятор"); waitFor("Работа")
        rule.onAllNodes(hasText("Ещё не поставили?")).assertCountEquals(0)
        clickDesc("Назад")
        click("Термостат"); waitFor("Производитель")
        waitFor("MAHLE"); waitFor("Ещё не поставили?")
        rule.onAllNodes(hasText("Работа")).assertCountEquals(0)
        screen("purchase_record")
        click("Ещё не поставили?"); waitFor("Убрать на склад")
        waitFor("все 3 фото", substring = true)
        screen("purchase_ask")
        click("Убрать на склад")
        waitFor("Что с ней сделать")
        screen("purchase_stock")
        val item = snap().items.single()
        org.junit.Assert.assertEquals(listOf("Термостат", "MAHLE", "TI 15 87", "Автомир"), listOf(item.name, item.brand, item.partNumber, item.shop))
        org.junit.Assert.assertEquals(day, item.boughtAt)
        org.junit.Assert.assertEquals(3, item.photoFiles().size)
        item.photoFiles().forEach { org.junit.Assert.assertTrue("фото на месте", photos.file(it).length() > 0) }
        org.junit.Assert.assertEquals(listOf("s-w"), records().map { it.id })
        org.junit.Assert.assertEquals("пробег дня покупки цел", 210637, bg { repo.odometerInfo("s-a") }.lastOdometer)
        org.junit.Assert.assertEquals("общая сумма та же", was, total(), 0.01)
        // поставили — запись и сумма вернулись к машине, второй раз не посчитались
        click("Поставил на машину"); waitFor("На какую машину?"); click("Дальше")
        waitFor("Кто делал", substring = true)
        save()
        waitFor("Куда ушло")
        org.junit.Assert.assertEquals(1300.0, records().first { it.id != "s-w" }.cost, 0.01)
        org.junit.Assert.assertEquals(was, total(), 0.01)
    }

    /** V28: все остальные темы проходятся до конца (Настройки, разделы, карта) и отмечаются изученными. */
    @Test
    fun demoAllTopics() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        openTestCar()
        val rest = com.avtojournal.ui.tour.Guides.all.drop(2)
        for (t in rest) {
            click("?")
            click(t.title)
            val n = t.steps.size
            for (i in 1..n) {
                waitFor("${t.label} · шаг $i из $n", timeout = 30_000)
                if (i == 1) shot("topic_${t.id}")
                click(if (i == n) t.finishLabel else "Дальше")
            }
            waitFor("Демо · Октавия", timeout = 30_000)
        }
        val done = app.container.settings.guideDone
        rest.forEach { org.junit.Assert.assertTrue(it.id, it.id in done) }
    }

    /** V28-9: своя машина — подсказка при первом входе в раздел, «Подробнее» запускает тему, «?» со списком тем. */
    @Test
    fun ownCarHints() = dumpOnFailure {
        val app = ctx.applicationContext as AvtoApp
        app.container.settings.resetHints()
        click("Добавить автомобиль")
        type("Название *", "Мой Passat")
        type("Пробег при добавлении", "200000")
        save()
        click("Мой Passat")
        waitFor("Это Главная.", substring = true)
        shot("hint_home")
        click("Понятно")
        tab("План")
        waitFor("Это План.", substring = true)
        click("Подробнее")
        waitFor("План · шаг 1 из 4", timeout = 30_000)
        click("Закрыть")
        val seen = app.container.settings.hintsSeen.value
        org.junit.Assert.assertTrue("HOME" in seen && "MAINTENANCE" in seen)
        click("?")
        waitFor("Что умеет АвтоЖурнал")
        org.junit.Assert.assertTrue(rule.onAllNodes(hasText("Знакомство: где что лежит")).fetchSemanticsNodes().isEmpty())
        click("Документы и сроки")
        waitFor("Документы · шаг 1 из 3", timeout = 30_000)
        click("Закрыть")
    }

    // ---------------- замок (PIN) ----------------

    private fun shell(cmd: String) {
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        java.io.FileInputStream(out.fileDescriptor).use { it.readBytes() }
        out.close()
    }

    /** Есть ли текст среди видимых сейчас экранов и окон (экранов может и не быть — приложение свёрнуто). */
    private fun visible(text: String): Boolean = runCatching {
        rule.onAllNodes(hasText(text)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }.getOrDefault(false)

    private fun waitVisible(text: String) {
        val end = System.currentTimeMillis() + 30_000
        while (!visible(text)) {
            if (System.currentTimeMillis() > end) throw AssertionError("Не появилось: $text")
            Thread.sleep(300)
        }
    }

    private fun reopen() {
        shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${ctx.packageName}/com.avtojournal.MainActivity")
        Thread.sleep(1500)
    }

    /** Свернуть, подождать дольше 30 секунд и вернуться — приложение должно попросить PIN. */
    private fun leaveAndReturn() {
        shell("input keyevent KEYCODE_HOME")
        Thread.sleep(32_000)
        reopen()
        waitVisible("Введите PIN")
    }

    private fun enterPin(pin: String) { pin.forEach { click(it.toString()) } }

    private fun withPin(block: () -> Unit) {
        val app = ctx.applicationContext as AvtoApp
        click("Добавить автомобиль")
        type("Название *", "Под замком")
        type("Пробег при добавлении", "200000")
        save()
        click("Под замком")
        tab("План")
        waitFor("Жалобы")
        app.container.settings.setPin("1234")
        try { block() } finally { app.container.settings.setPin(null) }
    }

    /** «Назад» на экране PIN сворачивает приложение и не листает его под замком. */
    @Test
    fun lockBackButton() = dumpOnFailure {
        withPin {
            leaveAndReturn()
            shell("input keyevent KEYCODE_BACK")
            Thread.sleep(1500)
            reopen()
            waitVisible("Введите PIN")
            shot("lock")
            enterPin("1234")
            waitVisible("Жалобы") // остались там же, где были
        }
    }

    /** Кнопка «Заправка» виджета при запертом приложении: сначала PIN, потом форма. */
    @Test
    fun lockQuickAction() = dumpOnFailure {
        withPin {
            leaveAndReturn()
            shell("am start -f 0x34000000 -n ${ctx.packageName}/com.avtojournal.MainActivity --es quick_action FUEL")
            Thread.sleep(2500)
            waitVisible("Введите PIN")
            org.junit.Assert.assertFalse("форма поверх замка", visible("Литры"))
            enterPin("1234")
            waitVisible("Литры")
        }
    }

    /** Окно, открытое до блокировки, не видно и не нажимается поверх замка; после PIN оно на месте. */
    @Test
    fun lockCoversDialogs() = dumpOnFailure {
        withPin {
            clickDesc("Ещё")
            click("Обновить пробег")
            waitVisible("Отмена")
            leaveAndReturn()
            org.junit.Assert.assertFalse("окно поверх замка", visible("Отмена"))
            enterPin("1234")
            waitVisible("Отмена")
        }
    }

    @Test
    fun fullUserJourney() = dumpOnFailure {
        // 1. Пустой гараж
        waitFor("Пока нет автомобилей")
        shot("empty_garage")

        // 2. Новая машина с ГБО
        click("Добавить автомобиль")
        type("Название *", "Тестовая Октавия")
        pickCar("skoda", "Skoda", "octavia", "Octavia", "2015")
        type("Гос. номер", "AA1234BB")
        type("Пробег при добавлении", "100000")
        click("Бензин")
        click("Установлено ГБО (второе топливо)")
        type("Расход без ГБО", "9")
        shot("vehicle_edit")
        save()

        // 3. Гараж → карточка
        waitFor("Тестовая Октавия")
        waitFor("Потрачено в", substring = true)
        shot("garage")
        click("Тестовая Октавия")
        waitFor("Журнал")
        waitFor("Нажмите «+» внизу", substring = true)
        shot("home_empty")

        // 4. План → Регламент: рекомендуемые пункты и типовой список
        tab("План")
        waitFor("Знаете, когда менять масло?")
        shot("plan_recommended")
        lazyScroll("Добавить типовой регламент")
        click("Добавить типовой регламент")
        waitFor("Замена масла и фильтра")
        shot("maintenance")

        // 5. Запись ТО с запчастью и отметкой регламента — через большую «+»
        tab("Журнал")
        click("Новая запись")
        waitFor("Что записать?")
        waitFor("Покупка")
        shot("add_sheet")
        click("работа, запчасти, коды ошибок")
        type("Сумма", "1500")
        type("Пробег", "100500")
        type("Что сделали", "Замена масла")
        // оплата — в свёрнутой строке
        click("Оплата")
        selectChip("Карта")
        click("Замена масла и фильтра")
        click("Запчасть", substring = true)
        type("Название *", "Масляный фильтр")
        type("Производитель", "MANN")
        type("Артикул", "W 712/95")
        type("Цена за всё", "350")
        pickPlace("Магазин", "Autodoc")
        shot("part_dialog")
        click("Готово")
        waitFor("Масляный фильтр")
        waitFor("Итого")
        rule.onNodeWithText("Карта").scrollSafe()
        rule.waitUntil(3_000) { rule.onAllNodes(hasText("Карта") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        shot("record_edit")
        save()
        waitFor("Замена масла")
        waitFor("850 ₴", substring = true)

        // 6. Две заправки до полного бака → расход 8 л/100
        addFuel("100600", "40", "2000")
        // вторая заправка — итог с расходом
        openAdd("литры, сумма, пробег")
        type("Сумма", "2100")
        type("Пробег", "101100")
        type("Литры", "40")
        save()
        waitFor("Между заправками")
        waitFor("л/100 км", substring = true)
        shot("fill_report")
        click("Понятно")
        waitFor("Журнал")

        // проверка подозрительных цифр: лишний ноль в пробеге
        openAdd("литры, сумма, пробег")
        type("Сумма", "2000")
        type("Пробег", "1016000")
        type("Литры", "40")
        save()
        waitFor("Проверьте данные")
        waitFor("Возможно, лишняя цифра", substring = true)
        shot("check_dialog")
        click("Исправить")
        type("Пробег", "101600")
        save()
        waitFor("Заправка сохранена")
        click("Понятно")
        waitFor("Журнал")
        shot("journal_with_records")

        // 7. Регламент пересчитался от записи
        tab("План")
        waitFor("через", substring = true)
        shot("maintenance_after_service")

        // 8. Разовый пункт регламента (бывшие «Напоминания»); кнопки «добавить» — под списком (с 4.28.0)
        // V35: скрыть → «Отменить»; скрыть → вернуть с прежним сроком; удалить; лишних кнопок нет
        fun plan() = runBlocking { (ctx.applicationContext as AvtoApp).container.repository.getAllMaintenance() }
        fun waitPlan(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!ok()) { check(System.currentTimeMillis() < end) { "Не дождался: $what" }; rule.waitForIdle(); Thread.sleep(200) }
        }
        val oil = plan().single { it.title == "Замена масла и фильтра" }
        check(oil.lastDoneOdometer == 100500) { "масло не отмечено записью ТО: $oil" }
        click("Замена масла и фильтра")
        waitFor("Изменить пункт")
        screen("plan_item", 1000)
        click("Скрыть")
        waitFor("Пункт скрыт")
        shot("plan_hidden_undo")
        click("Отменить")
        waitPlan("отмена вернула пункт") { plan().all { it.enabled } }
        click("Замена масла и фильтра")
        click("Скрыть")
        waitPlan("пункт скрыт") { plan().single { it.id == oil.id }.enabled.not() }
        rule.waitUntil(20_000) { rule.onAllNodes(hasText("Пункт скрыт")).fetchSemanticsNodes().isEmpty() }
        scrollTo("Скрытые (1)")
        check(rule.onAllNodes(hasText("Добавить недостающие", substring = true)).fetchSemanticsNodes().isEmpty()) { "лишняя кнопка внизу Плана" }
        click("Скрытые (1)")
        scrollToDesc("Вернуть: Замена масла и фильтра")
        shot("plan_hidden_open")
        clickDesc("Вернуть: Замена масла и фильтра")
        waitPlan("пункт вернулся с прежним сроком") { plan().single { it.id == oil.id }.let { it.enabled && it.lastDoneOdometer == 100500 && it.lastDoneDate == oil.lastDoneDate } }
        scrollTo("Топливный фильтр")
        click("Топливный фильтр")
        click("Удалить")
        click("Удалить пункт")
        waitPlan("пункт удалён") { plan().none { it.title == "Топливный фильтр" } }

        scrollTo("Добавить пункт")
        click("Добавить пункт")
        click("Один раз")
        type("Что сделать", "Купить щётки")
        save()
        // разовые пункты — ниже регулярных: прокручиваем список (с повторами — список ещё обновляется)
        waitFor("Один раз")
        scrollTo("Купить щётки")
        shot("maintenance_one_time")

        // 8a. Диагностика: код ошибки, валюта, место
        tab("Журнал")
        openAdd("работа, запчасти, коды ошибок")
        // тип записи — одной строкой «ТО ▾», меняется через меню
        clickDesc("Тип записи")
        click("Диагностика")
        type("Сумма", "200")
        clickDesc("Валюта")
        click("лей (MDL)")
        type("Курс: ₴ за 1 лей", "2,35")
        type("Что сканировали", "Двигатель")
        click("+ Код")
        type("Код ошибки", "P0128")
        type("Описание (общее)", "Недогрев двигателя")
        type("Заметка для этой машины", "Термостат")
        shot("code_dialog")
        click("Готово")
        waitFor("P0128")
        type("Кто делал", "СТО Кишинёв")
        click("Новый: «СТО Кишинёв»")
        waitFor("Я сейчас у него")
        shot("diag_record")
        save()
        waitFor("200 лей", substring = true)
        waitFor("470 ₴", substring = true)
        shot("journal_currency")

        // 8b. Жалоба к мастеру и долив масла — через «+»
        openAdd("стучит, тянет…")
        type("Что беспокоит", "Стук справа на кочках")
        save()
        openAdd("сколько литров")
        type("Сколько долили", "0,5")
        save()
        waitFor("Долив масла")
        tab("План")
        click("Жалобы · 1")
        waitFor("Стук справа на кочках")
        shot("plan_complaints")
        click("Бюджет")
        waitFor("Бюджет на 12 месяцев")
        shot("plan_budget")
        click("Регламент")

        // 8c. Главная: пробег, жалобы в «Скоро»
        tab("Главная")
        waitFor("Жалобы к мастеру")
        shot("home")

        // 9. Документ
        fromMenu("Документы")
        click("Добавить документ")
        type("Номер / серия", "AB-123456")
        shot("document_edit")
        save()
        waitFor("ОСАГО")
        shot("documents")

        // 10. Шины — вкладка Паспорта (с 4.21.0 меню из 8 разделов)
        fromMenu("Паспорт")
        click("Шины")
        click("Добавить комплект")
        type("Производитель", "Michelin")
        type("Размер", "205/55 R16")
        type("Где хранятся", "Гараж")
        save()
        waitFor("Michelin", substring = true)
        click("Поставить")
        waitFor("на машине", substring = true)
        shot("tires")

        // 11. История запчастей — вкладка Паспорта
        click("Запчасти")
        waitFor("Масляный фильтр")
        shot("parts")
        type("Поиск запчасти", "W 712")
        waitFor("в вашей истории: 1")
        shot("parts_search")

        // 11a. Паспорт: «стоит сейчас» из запчастей
        click("Данные")
        lazyScroll("Характеристики")
        waitFor("Характеристики")
        lazyScroll("MANN W 712/95")
        waitFor("Стоит сейчас — обновляется само")
        waitFor("MANN W 712/95")
        shot("passport")

        // 11b. Паспорт: бак не указан → «Изменить» сразу на поле бака, выход без сохранения спрашивает
        lazyScroll("Объём бака")
        click("+ Укажите — появится запас хода", substring = true)
        waitFor("Изменение")
        type("Объём бака", "55")
        click("Размер шин")
        type("Размер шин", "205/55 R16")
        clickDesc("Назад")
        waitFor("Вы внесли изменения")
        shot("passport_leave")
        click("Сохранить изменения")
        lazyScroll("55 л")
        waitFor("55 л", substring = true)
        lazyScroll("205/55 R16")
        waitFor("205/55 R16", substring = true)
        shot("passport_saved")
        // ничего не меняли — выходим без вопросов
        lazyScroll("Изменить")
        click("Изменить", substring = true)
        waitFor("Изменение")
        clickDesc("Назад")
        lazyScroll("Характеристики")
        waitFor("Характеристики")

        // 12. Статистика (теперь в меню): расход должен быть 8 л/100
        fromMenu("Статистика")
        click("Всё время")
        waitFor("Всего потрачено")
        shot("stats_top")
        rule.onNodeWithText("Средний расход", substring = true).scrollSafe()
        waitFor("8 л/100")
        shot("stats_fuel")
        rule.onNodeWithText("По местам (СТО, мастера)").scrollSafe()
        waitFor("СТО Кишинёв")
        shot("stats_places")
        rule.onNodeWithText("По способу оплаты").scrollSafe()
        waitFor("По способу оплаты")

        // 12a. Итоги месяца
        click("Месяц")
        waitFor("Потрачено")
        waitFor("Из чего сложилось")
        shot("month_summary")

        // 13. Обновление пробега с Главной
        tab("Главная")
        click("Обновить")
        type("Пробег с приборной панели", "101700")
        save()
        waitFor("101", substring = true)

        // 14. Меню ☰ и PDF-диалог
        clickDesc("Ещё")
        waitFor("Настроить нижнюю панель")
        shot("menu")
        click("Отчёт для покупателя (PDF)")
        waitFor("Код истории", substring = true)
        waitFor("Показывать цены")
        shot("pdf_dialog")
        clickDesc("Закрыть")
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Показывать цены")).fetchSemanticsNodes().isEmpty() }

        // 14a. Этап 4: передать историю (код истории)
        fromMenu("Передать историю новому владельцу")
        waitFor("Код истории", substring = true)
        waitFor("Добавить документы (полисы, номера, фото)")
        shot("transfer")
        clickDesc("Закрыть")
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Добавить документы (полисы, номера, фото)")).fetchSemanticsNodes().isEmpty() }

        // 14b. Осмотр перед дорогой: 1 «Норма», 1 «Проблема» → запись + жалоба
        fromMenu("На дороге")
        click("Осмотр")
        waitFor("Проверено 0 из 12")
        rule.onAllNodes(hasText("Норма") and hasClickAction())[0].scrollSafe().performClick()
        rule.onAllNodes(hasText("Проблема") and hasClickAction())[1].scrollSafe().performClick()
        waitFor("Проверено 2 из 12")
        waitFor("Добавить замечания в жалобы мастеру")
        shot("inspection")
        click("Сохранить осмотр")
        waitFor("Проверено 0 из 12")
        waitFor("Прошлый осмотр", substring = true)

        // 14c. Помощник при ДТП
        click("ДТП")
        waitFor("Что делать по порядку")
        waitFor("Европротокол — без полиции")
        shot("accident")
        type("Номер машины", "BH1234AA")
        type("Где (адрес, перекрёсток)", "Измаил")
        click("Сохранить в журнал")

        // 14d. Подготовка к границе
        click("Граница")
        waitFor("Готово 0 из 10")
        waitFor("Зелёная карта")
        click("Загранпаспорт")
        waitFor("Готово 1 из 10")
        shot("border")

        // 14e. Общая карта: фильтр АЗС, список с фильтрами топлива, обратно на карту
        fromMenu("Карта")
        waitFor("Список")
        click("АЗС")
        click("Список")
        waitFor("AdBlue")
        shot("map_list")
        click("Карта")
        waitFor("Список")

        // записи этапа 4 в журнале, замечание — в жалобах
        tab("Журнал")
        waitFor("Осмотр перед дорогой — замечаний: 1")
        waitFor("ДТП с BH1234AA, Измаил")
        tab("План")
        click("Жалобы ·", substring = true)
        waitFor("Осмотр: Охлаждающая жидкость")
        click("Регламент")

        // 15. Настройка нижней панели: в ячейку 2 ставим «Паспорт», в нём — вкладка «Шины»
        fromMenu("Настроить нижнюю панель")
        waitFor("Ячейка 1 — выберите раздел")
        clickDesc("Ячейка 2: Журнал")
        click("Паспорт")
        waitFor("Ячейка 2: Паспорт")
        shot("nav_settings")
        click("Готово")
        tab("Паспорт")
        click("Шины")
        waitFor("на машине", substring = true)
        shot("custom_nav_tires")
        // Журнал теперь в меню
        fromMenu("Журнал")
        waitFor("Замена масла")
        // вернуть как было
        fromMenu("Настроить нижнюю панель")
        click("По умолчанию")
        click("Готово")
        tab("План")

        // 16. Настройки: «Назад» ведёт по разделам обратно, с главной машины — в Гараж
        // из «Плана» назад — на главную машины (не сразу в Гараж), ещё раз — в Гараж
        clickDesc("Назад")
        rule.waitForIdle()
        check(rule.onAllNodes(hasText("Мои машины")).fetchSemanticsNodes().isEmpty()) { "Назад из раздела сразу выкинул в Гараж" }
        clickDesc("Назад")
        waitFor("Мои машины")
        // места переехали из «Справочников» в гараж
        click("Мой гараж")
        click("Магазины")
        waitFor("Autodoc")
        shot("garage_places")
        clickDesc("Назад")
        click("Мастера")
        waitFor("СТО Кишинёв")
        clickDesc("Назад")
        waitFor("Кто и где")
        clickDesc("Назад")
        clickDesc("Настройки")
        waitFor("Копии данных")
        shot("settings_top")
        click("Коды ошибок, валюты, оплата")
        waitFor("Справочники")
        tab("Коды ошибок")
        waitFor("P0128")
        waitFor("Недогрев двигателя")
        shot("directories_codes")
        tab("Валюты")
        waitFor("последний курс", substring = true)
        shot("directories_currencies")
        tab("Оплата и поиск")
        waitFor("Exist.ua")
        waitFor("Наличные")
        shot("directories_pay_search")
        clickDesc("Назад")
        waitFor("Копии данных")
        // копия в Telegram: экран подключения (саму ссылку не открываем — это уйдёт в Telegram)
        click("Копия в Telegram")
        waitFor("Подключить Telegram")
        waitFor("Я уже нажал «Старт» — проверить")
        shot("telegram")
        clickDesc("Назад")
        waitFor("Копии данных")
        rule.onNodeWithText("Вход по PIN-коду").scrollSafe()
        shot("settings_bottom")
    }
}
