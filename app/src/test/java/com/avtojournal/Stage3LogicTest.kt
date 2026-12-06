package com.avtojournal

import com.avtojournal.data.PartSearch
import com.avtojournal.data.PartStore
import com.avtojournal.data.RecordType
import com.avtojournal.data.ScanParser
import com.avtojournal.data.VoiceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Этап 3: разбор голоса, распознанного фото и поиск по артикулу. */
class Stage3LogicTest {
    private val places = listOf("OKKO", "WOG Измаил", "Болградская СТО")

    @Test
    fun voice_fuelWithDigits() {
        val r = VoiceParser.parse("Заправил 40 литров дизеля на 2200, пробег 210900, ОККО", places, false, 210_000)
        assertEquals(RecordType.FUEL, r.type)
        assertEquals(40.0, r.liters!!, 0.001)
        assertEquals(2200.0, r.amount!!, 0.001)
        assertEquals(210900, r.odometer)
        assertEquals("OKKO", r.place)
        assertEquals(0, r.fuelKind)
    }

    @Test
    fun voice_wordsAndCurrency() {
        val r = VoiceParser.parse("заправил сорок литров газа на девятьсот лей пробег двести десять тысяч девятьсот", places, true, 210_000)
        assertEquals(RecordType.FUEL, r.type)
        assertEquals(40.0, r.liters!!, 0.001)
        assertEquals(900.0, r.amount!!, 0.001)
        assertEquals("MDL", r.currency)
        assertEquals(210900, r.odometer)
        assertEquals(1, r.fuelKind)
    }

    @Test
    fun voice_serviceTitleAndOil() {
        val s = VoiceParser.parse("Поменял масло Мотул 4 литра 1200 гривен в Болградской СТО", places, false, 0)
        assertEquals(RecordType.SERVICE, s.type)
        assertEquals(1200.0, s.amount!!, 0.001)
        assertEquals("", s.currency)
        assertEquals("Поменял масло мотул", s.title)
        assertEquals("Болградская СТО", s.place)
        val o = VoiceParser.parse("долил пол литра масла", places, false, 0)
        assertEquals(RecordType.OIL, o.type)
        assertEquals(0.5, o.liters!!, 0.001)
        // ничего не придумываем
        val n = VoiceParser.parse("просто проверка", places, false, 0)
        assertNull(n.amount); assertNull(n.odometer); assertNull(n.type)
    }

    @Test
    fun voice_numberWords() {
        assertTrue(VoiceParser.normalizeNumbers("двести десять тысяч девятьсот").contains("210900"))
        assertTrue(VoiceParser.normalizeNumbers("сорок пять запятая пять").contains("45.5"))
        assertTrue(VoiceParser.normalizeNumbers("210 637 км").contains("210637"))
        assertTrue(VoiceParser.normalizeNumbers("210 тысяч 900").contains("210900"))
    }

    @Test
    fun scan_odometer() {
        assertEquals(210637, ScanParser.odometer("ODO 210637 km\n12:45 -3°C", 210_000))
        assertEquals(210637, ScanParser.odometer("TRIP 523.4\n210 637", 210_000))
        assertEquals(98765, ScanParser.odometer("98765 km", 0))
    }

    @Test
    fun scan_fuelPumpAndReceipt() {
        // табло колонки: сумма, литры, цена (подписи распознались плохо)
        val pump = ScanParser.fuel("CYMA 2096.00\nJIITPИ 40.00\nЦIHA 52.40", 51.9)
        assertEquals(40.0, pump.liters!!, 0.001)
        assertEquals(2096.0, pump.sum!!, 0.01)
        assertEquals(52.4, pump.price!!, 0.001)
        val receipt = ScanParser.fuel("ДП 52,40 x 38,17\n= 2000,11\nСУМА 2000,11 ГРН\n12.12.2026", null)
        assertEquals(38.17, receipt.liters!!, 0.001)
        assertEquals(2000.11, receipt.sum!!, 0.01)
    }

    @Test
    fun partSearch() {
        assertEquals("MANN W 712/95", PartSearch.query("Фильтр", "MANN", "W 712/95"))
        assertEquals("MAHLE Термостат", PartSearch.query("Термостат", "MAHLE", ""))
        val url = PartSearch.defaults[1].url("W 712/95")
        assertTrue(url.startsWith("https://www.google.com/search?q=W+712%2F95"))
        assertTrue(url.contains("exist.ua"))
        val list = listOf(PartStore("Мой", "https://x.ua/s?q={q}"))
        assertEquals(list, PartSearch.parse(PartSearch.format(list)))
    }
}
