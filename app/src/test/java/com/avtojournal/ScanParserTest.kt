package com.avtojournal

import com.avtojournal.data.FuelScan
import com.avtojournal.data.ScanParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Чек и колонка. Буквы — как их отдаёт ML Kit (латиницей), номера выдуманы. */
class ScanParserTest {
    private val zone = ZoneId.of("Europe/Kiev")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 28, 10, 44)

    // чек владельца 28.12.2026: в «Сумму» попал налоговый номер
    private val left = "TOB BOY A3C\nA3C No 07-01\npocn. Mupa, 187\nПH 123456789012\nYEK No 763921\nKaca: 01 3MiHa: 0457\nOnepaтop: I.B.\nДП EBpo5\n50.00 n x 95.50 rpH/n\n"
    private val low = "CYMA\nБe3roтiBKoBa\nKapткa\ny т.ч. ПДB A=20%\nФH 3001234567\nPH 000001234567\n27.12.2026 14:36:27\n"
    private val right = "A\n4 775.00\n4 775.00 rpH\n4 775.00\n795.83\n"

    @Test
    fun receipt_anyColumnOrder() {
        val want = FuelScan(50.0, 4775.0, 95.5)
        for (t in listOf(left + right + low, left + low + right, right + left + low, low + right + left))
            for (last in listOf(70.0, 52.0, 95.5, null)) for (tank in listOf(50.0, 60.0, null))
                assertEquals("last=$last tank=$tank\n$t", want, ScanParser.fuel(t, last, tank))
        // подписи «л» не прочитались — литры и цену различает бак
        assertEquals(want, ScanParser.fuel((left + low + right).replace(" n ", " ").replace("rpH/n", ""), 70.0, 50.0))
    }

    @Test
    fun receipt_cyrillicAndBrokenNumbers() {
        assertEquals(FuelScan(50.0, 4775.0, 95.5), ScanParser.fuel("ДП Євро5\n50,00 л × 95,50 грн/л\n4 775, 00\nСУМА 4 775,00 грн", 70.0))
        assertEquals(FuelScan(38.17, 2000.11, 52.4), ScanParser.fuel("ДП 52,40 x 38,17\n= 2000,11\nСУМА 2000,11 ГРН\n12.12.2026", null))
        assertEquals(FuelScan(40.0, 2096.0, 52.4), ScanParser.fuel("CYMA 2096.00\nJIITPИ 40.00\nЦIHA 52.40", 51.9))
    }

    @Test
    fun receipt_discountTakesPaidSum() {
        assertEquals(FuelScan(50.0, 4675.0, 95.5), ScanParser.fuel("50.00 л x 95.50 грн/л 4 775.00\nЗНИЖКА -100.00\nСУМА 4 675.00 грн", 90.0))
        // «без ПДВ» — это не заплаченная сумма
        assertEquals(4775.0, ScanParser.fuel("50.00 л x 95.50 грн/л 4 775.00\nСУМА без ПДВ 3 979.17\nПДВ 795.83", 90.0).sum!!, 0.001)
    }

    /** Чек 2018 года: «цена × литры», скидка, кассовый шрифт, дата через «/». Номера выдуманы. */
    @Test
    fun oldReceipt_priceFirstWithDiscount() {
        val top = "AЗC 3 MATA3HHOM\nПОЛТАВА, 2 A\nФH 3000111222\nIA 41000111\nПH 410001112223\n4EK N 45729\n6034 TPH3. ПPK 01-04\nKOA YKT3EA:2710194300\nMUSTANG AП-Л-EBP05-B0\n"
        val low = "ПAB *A 20.00%\nKAPTKA: 777777*****0458\nHAPAXOBAHO: 0 ГPH.\nMAП: +10 010 БOHYCIB\n45729 06/11/18 12:59 ФH:3000111222\n"
        val amounts = "1676.17-A\n-35.17-A\n273.50\n"
        for (row in listOf("33.49*   50.05 ЛIТP =", "33,49* 50,05 NITP =", "33.49*\n50.05 /IITP =", "33.49* 50.05 JITP"))
            for (sum in listOf("СУМА 1641,00 ГРН", "CYMA 1641.00 rPH", "C9MA 1641,00 TPH", "??? 1641,00"))
                for (t in listOf("$top$row $amounts$sum\n$low", "$top$row\n$sum\n$low$amounts"))
                    for (last in listOf(null, 33.0, 70.0, 95.5))
                        assertEquals("last=$last\n$t", FuelScan(50.05, 1641.0, 33.49), ScanParser.fuel(t, last, 50.0))
        assertEquals(at(2018, 11, 6, 12, 59), ScanParser.receiptDate(low, now, zone))
        // подписи не прочитались, а прошлая цена далека от обоих чисел: литры не угадываем
        assertEquals(FuelScan(null, 1641.0, null), ScanParser.fuel("33.49x 50.05\n1676.17\n-35.17\nCYMA 1641,00", 70.0, 50.0))
    }

    @Test
    fun notSure_leavesEmpty() {
        val none = FuelScan(null, null, null)
        assertEquals(none, ScanParser.fuel("ПH 123456789012\nYEK No 763921\nФH 3001234567", 70.0))
        assertEquals(none, ScanParser.fuel("07-01 187 763921 0457 5 20% 14:36:27", 70.0))
        assertEquals(none, ScanParser.fuel("4 775.00\n795.83\n312.40", 70.0))
    }

    @Test
    fun partial_onlyWhatIsLabelled() {
        assertEquals(FuelScan(50.0, 4775.0, 95.5), ScanParser.fuel("50.00 л x 95.50 грн/л", 70.0))
        assertEquals(FuelScan(null, 4775.0, null), ScanParser.fuel("СУМА 4 775.00 грн\nПН 123456789012", 70.0))
        assertEquals(FuelScan(40.0, 2096.0, null), ScanParser.fuel("2096.00\n40.00", 51.0))
    }

    @Test
    fun receiptDate() {
        assertEquals(at(2026, 12, 27, 14, 36), ScanParser.receiptDate(left + low + right, now, zone))
        assertEquals(at(2026, 12, 27, 14, 36), ScanParser.receiptDate("27-12-26 14:36", now, zone))
        // время в другом столбце, времени нет вовсе
        assertEquals(at(2026, 12, 27, 14, 36), ScanParser.receiptDate("27.12.2026\nФH 3001234567\nchek 14:36:27", now, zone))
        assertEquals(at(2026, 12, 27, 12, 0), ScanParser.receiptDate("27.12.2026", now, zone))
        assertEquals(now, ScanParser.receiptDate("28.12.2026", now, zone))
        // карта лояльности «до 2027» и акции не мешают
        assertEquals(at(2026, 12, 27, 14, 36), ScanParser.receiptDate("дiє до 31.12.2027\n27.12.2026 14:36", now, zone))
        listOf("", "50.00 л", "45.13.2026 10:00", "31.12.2027 10:00", "01.02.2019", "01.02.1999 10:00", "01.12.2026 - 15.12.2026")
            .forEach { assertNull(it, ScanParser.receiptDate(it, now, zone)) }
    }
}
