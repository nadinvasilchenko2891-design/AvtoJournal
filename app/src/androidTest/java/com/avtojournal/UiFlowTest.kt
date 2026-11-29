package com.avtojournal

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    @get:Rule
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
        rule.waitForIdle()
    }

    // ---------------- помощники ----------------

    private fun SemanticsNodeInteraction.scrollSafe(): SemanticsNodeInteraction {
        try {
            performScrollTo()
        } catch (_: Throwable) {
        }
        return this
    }

    private fun waitFor(text: String, substring: Boolean = false, timeout: Long = 10_000) {
        rule.waitUntil(timeout) {
            rule.onAllNodes(hasText(text, substring = substring) or hasContentDescription(text, substring = substring))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun click(text: String, substring: Boolean = false) {
        waitFor(text, substring)
        rule.onNode(
            (hasText(text, substring = substring) or hasContentDescription(text, substring = substring)) and hasClickAction()
        ).scrollSafe().performClick()
        rule.waitForIdle()
    }

    private fun clickDesc(desc: String) {
        rule.onNode(hasContentDescription(desc) and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    private fun tab(name: String) {
        waitFor(name)
        rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .scrollSafe().performClick()
        rule.waitForIdle()
    }

    private fun type(label: String, text: String) {
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasSetTextAction() and hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasSetTextAction() and hasText(label)).scrollSafe().performTextInput(text)
        rule.waitForIdle()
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

    private fun addFuel(odo: String, liters: String, cost: String) {
        click("Запись")
        click("Заправка")
        type("Стоимость", cost)
        type("Пробег", odo)
        type("Литры", liters)
        save()
        waitFor("Журнал")
    }

    // ---------------- сценарий ----------------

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

    @Test
    fun fullUserJourney() = dumpOnFailure {
        // 1. Пустой список
        waitFor("Пока нет автомобилей")
        shot("empty_list")

        // 2. Новая машина с ГБО
        click("Добавить авто")
        type("Название *", "Тестовая Октавия")
        type("Марка", "Skoda")
        type("Модель", "Octavia")
        type("Год", "2015")
        type("Гос. номер", "AA1234BB")
        type("Пробег при добавлении", "100000")
        click("Бензин")
        click("Установлено ГБО (второе топливо)")
        type("Расход без ГБО", "9")
        shot("vehicle_edit")
        save()

        // 3. Список машин → карточка
        waitFor("Тестовая Октавия")
        shot("vehicle_list")
        click("Тестовая Октавия")
        waitFor("Журнал")
        shot("vehicle_journal_empty")

        // 4. Регламент — типовой список
        tab("Регламент")
        click("Добавить типовой регламент")
        waitFor("Моторное масло и масляный фильтр")
        shot("maintenance")

        // 5. Запись ТО с запчастью и отметкой регламента
        tab("Журнал")
        click("Запись")
        click("ТО")
        type("Название работ / покупки", "Замена масла")
        type("Стоимость", "1500")
        type("Пробег", "100500")
        click("Моторное масло и масляный фильтр")
        click("Запчасть", substring = true)
        type("Название *", "Масляный фильтр")
        type("Производитель", "MANN")
        type("Артикул", "W 712/95")
        type("Магазин", "Autodoc")
        type("Цена", "350")
        shot("part_dialog")
        click("Готово")
        waitFor("Масляный фильтр")
        shot("record_edit")
        save()
        waitFor("Замена масла")

        // 6. Две заправки до полного бака → расход 8 л/100
        addFuel("100600", "40", "2000")
        addFuel("101100", "40", "2100")
        shot("journal_with_records")

        // 7. Регламент пересчитался от записи
        tab("Регламент")
        waitFor("Следующее", substring = true)
        shot("maintenance_after_service")

        // 8. Напоминание
        tab("Напоминания")
        click("Напоминание")
        type("Что сделать", "Купить щётки")
        save()
        waitFor("Купить щётки")
        shot("reminders")

        // 9. Документ
        tab("Документы")
        click("Документ")
        type("Номер / серия", "AB-123456")
        shot("document_edit")
        save()
        waitFor("Страховка (ОСАГО)")
        shot("documents")

        // 10. Шины
        tab("Шины")
        click("Комплект")
        type("Производитель", "Michelin")
        type("Размер", "205/55 R16")
        type("Где хранятся", "Гараж")
        save()
        waitFor("Michelin", substring = true)
        click("Поставить")
        waitFor("на машине", substring = true)
        shot("tires")

        // 11. История запчастей
        tab("Запчасти")
        waitFor("Масляный фильтр")
        shot("parts")

        // 12. Статистика: расход должен быть 8 л/100
        tab("Статистика")
        waitFor("Всего потрачено")
        shot("stats_top")
        rule.onNodeWithText("Средний расход", substring = true).scrollSafe()
        waitFor("8 л/100")
        shot("stats_fuel")

        // 13. Обновление пробега
        click("Пробег")
        type("Пробег с приборной панели", "101500")
        save()
        waitFor("101", substring = true)

        // 14. Меню → PDF-диалог
        clickDesc("Меню")
        click("PDF-отчёт (история)")
        waitFor("Показывать цены")
        shot("pdf_dialog")
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()

        // 15. Настройки
        clickDesc("Назад")
        waitFor("Мои автомобили")
        clickDesc("Настройки")
        waitFor("Резервная копия в файл")
        shot("settings_top")
        rule.onNodeWithText("Защита входа").scrollSafe()
        shot("settings_bottom")
    }
}
