package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.MapKinds
import com.avtojournal.data.MapLogic
import com.avtojournal.data.MapPlace
import com.avtojournal.data.PlaceEdit
import com.avtojournal.data.MapPlacesResponse
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class MapLogicTest {
    private val okko = MapPlace("osm:node/1", "fuel", name = "OKKO", openingHours = "24/7", fuels = listOf("ДТ", "А-95"), lat = 45.3556, lon = 28.8408)
    private val noName = MapPlace("osm:node/2", "fuel", fuels = listOf("А-95"), lat = 45.3511, lon = 28.8371)
    private val wog = MapPlace("osm:node/3", "fuel", brand = "WOG", fuels = listOf("ДТ"), lat = 45.3866, lon = 28.8527)
    private val sto = MapPlace("osm:way/4", "car_repair", name = "Мотор", services = listOf("дизель"), lat = 45.36, lon = 28.83)

    @Test
    fun parsesServerJson() {
        val text = """{"items":[{"id":"osm:node/7","kind":"fuel","name":"OKKO","brand":"OKKO","phone":"","website":"x",
            "opening_hours":"24/7","address":"","services":["круглосуточно"],"fuels":["ДТ","Газ"],"lat":45.35,"lon":28.84,"distance_m":629,"extra":1}]}"""
        val r = Json { ignoreUnknownKeys = true }.decodeFromString(MapPlacesResponse.serializer(), text).items.single()
        assertEquals("24/7", r.openingHours)
        assertEquals(629, r.distanceM)
        assertEquals(listOf("ДТ", "Газ"), r.fuels)
    }

    @Test
    fun titlesAndHours() {
        assertEquals("OKKO", MapLogic.title(okko))
        assertEquals("АЗС", MapLogic.title(noName))
        assertTrue(MapLogic.unnamed(noName))
        assertEquals("WOG", MapLogic.title(wog))
        assertEquals("круглосуточно", MapLogic.hours(okko))
        assertEquals("Пункт пропуска", MapKinds.single("border"))
        assertEquals(PlaceKind.SHOP, MapKinds.toLocalKind("car_parts"))
    }

    @Test
    fun distances() {
        val d = MapLogic.distanceM(45.3516, 28.8370, 45.3556, 28.8408)
        assertTrue(d in 500.0..600.0)
        assertEquals("520 м", MapLogic.distanceText(527.0))
        assertEquals("4,2 км", MapLogic.distanceText(4187.0))
        assertEquals("15 км", MapLogic.distanceText(15400.0))
    }

    @Test
    fun dieselFirstThenNearest() {
        val diesel = Vehicle(name = "T", fuelType = "Дизель")
        val sorted = MapLogic.sortForVehicle(listOf(noName, wog, okko), diesel, 45.3516, 28.8370)
        assertEquals(listOf("osm:node/1", "osm:node/3", "osm:node/2"), sorted.map { it.id })
        // бензин: без приоритета дизеля — по расстоянию, но А-95 вперёд
        val petrol = Vehicle(name = "P", fuelType = "Бензин")
        assertEquals("osm:node/2", MapLogic.sortForVehicle(listOf(wog, okko, noName), petrol, 45.3516, 28.8370).first().id)
        assertEquals("ДТ", MapLogic.myFuel(diesel))
    }

    @Test
    fun filters() {
        assertTrue(MapLogic.matches(okko, "24/7", null))
        assertTrue(!MapLogic.matches(wog, "24/7", null))
        assertTrue(MapLogic.matches(sto, null, "дизель"))
        assertTrue(!MapLogic.matches(sto, null, "кузовной ремонт"))
    }

    @Test
    fun myPriceAndVisits() {
        val mine = Place(name = "OKKO Измаил", kind = PlaceKind.FUEL, mapId = "osm:node/1")
        val recs = listOf(
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = 1000, cost = 2224.0, liters = 40.0, place = "OKKO Измаил"),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = 2000, cost = 2335.2, liters = 42.0, place = "okko измаил"),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = 3000, cost = 1000.0, liters = 20.0, place = "WOG"),
        )
        val linked = MapLogic.linkedPlace(okko, listOf(mine))
        assertEquals(mine, linked)
        assertNull(MapLogic.linkedPlace(wog, listOf(mine)))
        val (price, date) = MapLogic.myFuelPrice(linked, recs)!!
        assertEquals(55.6, price, 0.001)
        assertEquals(2000L, date)
        assertEquals("55,60", MapLogic.priceLabel(price))
        assertEquals(2, MapLogic.myVisits(linked, recs).first)
    }

    @Test
    fun dimOnlyWhenFuelKnownAndMissing() {
        val diesel = Vehicle(name = "T", fuelType = "Дизель")
        val gasOnly = MapPlace(id = "a", kind = "fuel", fuels = listOf("Газ"), lat = 45.0, lon = 28.0)
        val unknown = MapPlace(id = "b", kind = "fuel", lat = 45.0, lon = 28.0)
        val withDt = MapPlace(id = "c", kind = "fuel", fuels = listOf("ДТ", "А-95"), lat = 45.0, lon = 28.0)
        val sto = MapPlace(id = "d", kind = "car_repair", lat = 45.0, lon = 28.0)
        assertTrue(MapLogic.dim(gasOnly, diesel))
        assertFalse(MapLogic.dim(unknown, diesel))
        assertFalse(MapLogic.dim(withDt, diesel))
        assertFalse(MapLogic.dim(sto, diesel))
        assertFalse(MapLogic.dim(gasOnly, null))
    }

    @Test
    fun mapLabelHidesUnnamed() {
        val noName = MapPlace(id = "a", kind = "fuel", lat = 45.0, lon = 28.0)
        val okko = MapPlace(id = "b", kind = "fuel", brand = "Окко", lat = 45.0, lon = 28.0)
        assertEquals("", MapLogic.mapLabel(noName, null))
        assertEquals("Окко", MapLogic.mapLabel(okko, null))
        assertEquals("52,90", MapLogic.mapLabel(noName, 52.9))
    }

    @Test
    fun buildEditSendsOnlyChanges() {
        val p = MapPlace(id = "osm:node/5", kind = "car_repair", phone = "+380 1", services = listOf("ходовая"), lat = 45.0, lon = 28.0)
        val none = MapLogic.buildEdit(p, "", "+380 1", "", setOf("ходовая"), emptySet(), null, 1L)
        assertTrue(none.isEmpty)
        val e = MapLogic.buildEdit(p, " Эталон ", "+380 1", "Пн–Сб 8–19", setOf("ходовая", "электрика", "диагностика"), setOf("ДТ"), null, 1L)
        assertEquals("Эталон", e.name)
        assertEquals(null, e.phone)
        assertEquals("Пн–Сб 8–19", e.openingHours)
        assertEquals(listOf("диагностика", "ходовая", "электрика"), e.services)
        assertEquals(null, e.fuels) // у СТО топлива нет
        val closed = MapLogic.buildEdit(p, "", "+380 1", "", setOf("ходовая"), emptySet(), "closed", 1L)
        assertEquals("closed", closed.report)
        assertFalse(closed.isEmpty)
    }

    @Test
    fun pendingOverlayAndFixedText() {
        val p = MapPlace(id = "a", kind = "fuel", lat = 45.0, lon = 28.0)
        val other = MapPlace(id = "b", kind = "fuel", name = "WOG", lat = 45.0, lon = 28.0)
        val out = MapLogic.applyPending(listOf(p, other), listOf(PlaceEdit(id = 1, placeId = "a", name = "Окко", fuels = listOf("ДТ"), at = 5)))
        assertEquals("Окко", out[0].name)
        assertEquals(listOf("ДТ"), out[0].fuels)
        assertEquals("WOG", out[1].name)
        val day = 86_400_000L
        assertEquals("Уточнил водитель · сегодня", MapLogic.fixedText(10 * day, 10 * day + 5))
        assertEquals("Уточнил водитель · 3 дня назад", MapLogic.fixedText(0, 3 * day))
        assertEquals("Уточнил водитель · 5 дней назад", MapLogic.fixedText(0, 5 * day))
        assertEquals(null, MapLogic.fixedText(null, 5))
    }

    @Test
    fun newPlacesPendingDuplicatesAndAddress() {
        val okko = MapPlace(id = "osm:node/1", kind = "fuel", name = "OKKO", lat = 45.35, lon = 28.84, address = "22")
        val mine = PlaceEdit(id = 7, placeId = "drv:7", name = "Моя СТО", kind = "car_repair", lat = 45.36, lon = 28.85, newPlace = true, at = 1)
        val out = MapLogic.applyPending(listOf(okko), listOf(mine))
        assertEquals(listOf("drv:7", "osm:node/1"), out.map { it.id })
        assertTrue(MapLogic.byDriver(out[0]))
        // когда сервер уже вернул принятое место — не дублируем
        assertEquals(1, MapLogic.applyPending(listOf(okko.copy(id = "drv:7")), listOf(mine)).size)
        val d = MapLogic.duplicateNear(listOf(okko), "fuel", 45.3502, 28.84)
        assertEquals("OKKO", d?.first?.name)
        assertEquals(null, MapLogic.duplicateNear(listOf(okko), "car_repair", 45.3502, 28.84))
        assertEquals(null, MapLogic.duplicateNear(listOf(okko), "fuel", 45.36, 28.84))
        assertEquals("", MapLogic.addressText(okko))
        assertEquals("Добавил водитель · вчера", MapLogic.fixedText(0, 86_400_000L, added = true))
    }

    @org.junit.Test
    fun start_showsMyPointsWhenFarAway() {
        val izmail = 45.352 to 28.84; val odessa = 46.48 to 30.72
        assertEquals(MapLogic.Start.ME, MapLogic.start(45.36 to 28.83, listOf(izmail, odessa), mine = true))
        assertEquals(MapLogic.Start.MY_POINTS, MapLogic.start(37.42 to -122.08, listOf(izmail), mine = true))
        assertEquals(MapLogic.Start.MY_POINTS, MapLogic.start(null, listOf(izmail), mine = true))
        assertEquals(MapLogic.Start.ME, MapLogic.start(odessa, listOf(izmail), mine = false))
        assertEquals(MapLogic.Start.ME, MapLogic.start(odessa, emptyList(), mine = true))
        assertEquals(MapLogic.Start.STAY, MapLogic.start(null, emptyList(), mine = true))
    }
}
