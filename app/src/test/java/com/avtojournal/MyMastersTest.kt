package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.MapLogic
import com.avtojournal.data.MyMasters
import com.avtojournal.data.MyPoint
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.PlaceStats
import com.avtojournal.data.Places
import com.avtojournal.data.RecordType
import com.avtojournal.data.SignalKind
import com.avtojournal.data.Signals
import com.avtojournal.data.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V33: мои точки и мастера. */
class MyMastersTest {
    private val gar = MyPoint(id = "gar", name = "Гаражи", lat = 45.35, lon = 28.84)
    private val box = MyPoint(id = "box", name = "Бокс 7", lat = 45.36, lon = 28.83)
    private val sasha = Place(id = "s1", name = "Саша", pointId = "gar", createdAt = 1)
    private val sasha2 = Place(id = "s2", name = "Саша", createdAt = 2)
    private fun rec(id: String, who: String, title: String, date: Long = 1000, name: String = "Саша", type: RecordType = RecordType.REPAIR, cost: Double = 100.0) =
        CarRecord(id = id, vehicleId = "v", type = type, title = title, date = date, place = name, placeId = who, cost = cost)

    @Test
    fun twoSashas_doNotMix() {
        val list = listOf(rec("1", "s1", "Стойки"), rec("2", "s2", "Генератор"), rec("3", "", "Старая запись", name = " саша "))
        assertEquals(listOf("1", "3"), MyMasters.records(sasha, list).map { it.id }.sorted())
        assertEquals(listOf("2", "3"), MyMasters.records(sasha2, list).map { it.id }.sorted()) // до связывания — по имени
        assertEquals(sasha.id, Places.byName(listOf(sasha2, sasha), "саша", PlaceKind.SERVICE)!!.id) // первый заведённый
        assertNull(Places.byName(listOf(sasha), "Юра", PlaceKind.SERVICE))
        assertEquals(2, PlaceStats.spend(list.take(2)).size)
        // нарочно заведённых тёзок не предлагаем склеить
        assertTrue(Places.duplicates(listOf(sasha, sasha2)).isEmpty())
    }

    @Test
    fun move_keepsOldPlaceForOldDates() {
        val now = 1_000 * DAY_MS
        val moved = MyMasters.move(sasha, "Гаражи", box, now)
        assertEquals("box", moved.pointId)
        assertEquals(listOf("gar"), MyMasters.moves(moved).map { it.pointId })
        val pts = listOf(gar, box)
        assertEquals("gar" to "Гаражи", MyMasters.whereAt(moved, pts, now - DAY_MS))
        assertEquals("box" to "Бокс 7", MyMasters.whereAt(moved, pts, now + DAY_MS))
        assertEquals("Бокс 7", MyMasters.where(moved, pts))
        assertEquals(listOf(moved), MyMasters.at(box, listOf(moved, sasha2), emptyList()))
        assertEquals(listOf(moved to now), MyMasters.formerAt(gar, listOf(moved, sasha2)))
        // нажали по ошибке и вернули обратно — следа нет
        val back = MyMasters.move(moved, "Бокс 7", gar, now + 1000)
        assertEquals("gar", back.pointId)
        assertTrue(MyMasters.moves(back).isEmpty())
        // уехал неизвестно куда
        val gone = MyMasters.move(sasha, "Гаражи", null, now)
        assertEquals("", gone.pointId)
        assertEquals("", MyMasters.where(gone, pts))
    }

    @Test
    fun specialty_fromRecords() {
        assertEquals("ходовая", MyMasters.work(rec("1", "s1", "Передние стойки и опоры")))
        assertEquals("сварка", MyMasters.work(rec("1", "s1", "Сварка порога")))
        assertEquals("замена масла", MyMasters.work(rec("1", "s1", "ТО: масло, все фильтры")))
        assertEquals("электрика", MyMasters.work(rec("1", "s1", "Ремонт генератора")))
        assertEquals("диагностика", MyMasters.work(rec("1", "s1", "Что-то", type = RecordType.DIAG)))
        assertNull(MyMasters.work(rec("1", "s1", "Мойка машины")))
        assertEquals("ходовая, сварка", MyMasters.does(listOf(rec("1", "s1", "Рычаги"), rec("2", "s1", "Ступица"), rec("3", "s1", "Сварка порога"))))
    }

    @Test
    fun suggest_startsWithFirst() {
        val list = listOf(Place(id = "a", name = "Автосалон"), sasha, Place(id = "f", name = "Самара АЗС", kind = PlaceKind.FUEL))
        assertEquals(listOf("s1", "a"), MyMasters.suggest("са", list, emptyMap()).map { it.id })
        assertEquals("a", MyMasters.suggest("", list, mapOf("a" to 5)).first().id)
    }

    @Test
    fun merge_sameMasterFromOtherPhone() {
        // то же СТО завели на двух телефонах — одно, записи переводим на своё
        val mine = Place(id = "m", name = "СТО Мотор")
        val (save, same) = Places.merge(listOf(mine), listOf(Place(id = "x", name = "сто мотор")))
        assertTrue(save.isEmpty())
        assertEquals(mapOf("x" to "m"), same)
        // в копии два Саши, один из них уже есть здесь — второй добавляется
        val (save2, same2) = Places.merge(listOf(sasha), listOf(sasha, sasha2))
        assertEquals(listOf("s2"), save2.map { it.id })
        assertTrue(same2.isEmpty())
    }

    @Test
    fun points_visibilityAndNear() {
        assertTrue(gar.visibleFor("v"))
        assertFalse(gar.copy(vehicleIds = "x").visibleFor("v"))
        assertTrue(gar.copy(vehicleIds = "x,v").visibleFor("v"))
        assertEquals("gar", MyMasters.nearPoint(listOf(gar, box), 45.35001, 28.84001)?.id)
        assertNull(MyMasters.nearPoint(listOf(gar, box), 45.40, 28.84))
        val linked = MapLogic.myLinked(listOf(sasha, Place(id = "f", name = "ОККО", kind = PlaceKind.FUEL, mapId = "osm:1", lat = 45.0, lon = 28.0)), emptyList())
        assertEquals(listOf("fuel"), linked.map { it.kind })
    }

    @Test
    fun workWarranty_signal() {
        val now = 1_000 * DAY_MS
        val v = Vehicle(id = "v", name = "Тест")
        fun signals(until: Long) = Signals.build(v, listOf(rec("1", "s1", "Стойки").copy(workWarrantyUntil = until)), emptyList(), OdometerInfo.compute(v, emptyList(), emptyList()), null, nowMs = now)
            .filter { it.kind == SignalKind.WARRANTY }
        assertEquals("Гарантия на работу — ещё 10 дн.", signals(now + 10 * DAY_MS).single().title)
        assertTrue(signals(now + 10 * DAY_MS).single().warn) // приходит и уведомлением
        assertTrue(signals(now + 20 * DAY_MS).isEmpty())
        assertTrue(signals(now - DAY_MS).isEmpty())
    }
}
