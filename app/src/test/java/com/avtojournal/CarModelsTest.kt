package com.avtojournal

import com.avtojournal.data.CarModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Марка → модель → год из списка. */
class CarModelsTest {
    @Test
    fun list_isClean() {
        assertTrue(CarModels.brands.size >= 60)
        assertEquals("марки без повторов", CarModels.brands.size, CarModels.brands.map { it.lowercase() }.toSet().size)
        assertTrue(CarModels.popular.all { it in CarModels.brands })
        for (b in CarModels.brands) {
            val m = CarModels.models(b)
            assertTrue(b, m.isNotEmpty() && m.all { it.isNotBlank() && it == it.trim() })
            assertEquals("повтор модели у $b", m.size, m.map { it.lowercase() }.toSet().size)
        }
    }

    @Test
    fun oldNames_stillWork() {
        assertTrue("Octavia" in CarModels.models("skoda"))
        assertTrue("Vesta" in CarModels.models("Lada (ВАЗ)"))
        assertTrue("2107" in CarModels.models("ВАЗ"))
        assertTrue(CarModels.models("").isEmpty())
        assertTrue(CarModels.models("Неизвестная").isEmpty())
    }

    @Test
    fun brands_cyrillicAndTypos() {
        for ((q, b) in listOf(
            "шкода" to "Skoda", "skoda" to "Skoda", "бмв" to "BMW", "фольц" to "Volkswagen", "vw" to "Volkswagen", "мерс" to "Mercedes-Benz",
            "рено" to "Renault", "пежо" to "Peugeot", "хендай" to "Hyundai", "ваз" to "Lada", "форд" to "Ford", "тайота" to "Toyota",
            )) assertEquals(q, b, CarModels.searchBrands(q).firstOrNull())
        assertTrue(CarModels.searchBrands("кврц").isEmpty())
    }

    @Test
    fun models_octaviaHoweverWritten() {
        for (q in listOf("октавия", "Актавия", "актав", "Octavia", "oktavia", "октав")) assertEquals(q, "Octavia", CarModels.searchModels("Skoda", q).firstOrNull())
        assertEquals("Passat", CarModels.searchModels("Volkswagen", "пасат").first())
        assertEquals("Golf", CarModels.searchModels("Volkswagen", "гольф").first())
        assertEquals("Jetta", CarModels.searchModels("Volkswagen", "джетта").first())
        assertEquals("Duster", CarModels.searchModels("Renault", "дастер").first())
        assertEquals("5 серии", CarModels.searchModels("BMW", "5").first())
        // цифры — не опечатка
        assertEquals(listOf("207"), CarModels.searchModels("Peugeot", "207"))
        assertTrue(CarModels.searchModels("Skoda", "Мустанг").isEmpty())
    }

    @Test
    fun years_newestFirst() {
        val y = CarModels.years(2026)
        assertEquals("2027", y.first()); assertEquals("1950", y.last())
    }
}
