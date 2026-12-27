package com.avtojournal

import com.avtojournal.data.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ItemKindTest {
    @Test fun titles() {
        assertEquals(ItemKind.GEAR_OIL, ItemKind.of("Масло в МКПП"))
        assertEquals(ItemKind.OIL, ItemKind.of("Моторное масло и масляный фильтр"))
        assertEquals(ItemKind.OIL, ItemKind.of("Замена масла и фильтра"))
        assertEquals(ItemKind.FILTER, ItemKind.of("Масляный фильтр"))
        assertEquals(ItemKind.AIR, ItemKind.of("Воздушный фильтр"))
        assertEquals(ItemKind.COOLANT, ItemKind.of("Антифриз"))
        assertEquals(ItemKind.BRAKES, ItemKind.of("Тормозные колодки передние"))
        assertEquals(ItemKind.OIL, ItemKind.of("Castrol EDGE 5W-30", isPart = true))
        assertEquals(ItemKind.PART, ItemKind.of("Ремень поликлиновой", isPart = true))
        assertEquals(ItemKind.PART, ItemKind.of("Ремень ГРМ"))
        assertEquals(ItemKind.SERVICE, ItemKind.of("Что-то непонятное"))
    }
}
