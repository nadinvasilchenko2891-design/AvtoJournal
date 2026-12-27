package com.avtojournal.data

/** Что за пункт регламента / запчасть — по названию. Нужно, чтобы подобрать понятный значок и цвет. */
enum class ItemKind { GEAR_OIL, OIL, COOLANT, AIR, FILTER, BRAKES, TIRES, BATTERY, SPARK, INSPECTION, WASH, PART, SERVICE;
    companion object {
        fun of(title: String, isPart: Boolean = false): ItemKind {
            val t = title.lowercase()
            fun has(vararg w: String) = w.any { t.contains(it) }
            return when {
                has("мкпп", "акпп", "коробк", "кпп", "трансмисс", "редуктор", "dsg", "atf") -> GEAR_OIL
                has("антифриз", "тосол", "охлажд", "coolant", "термостат") -> COOLANT
                has("воздушн", "салонн", "кондиц") -> AIR
                has("масло", "масла", "oil", "castrol", "mobil", "shell", "liqui", "5w", "0w", "10w") -> OIL
                has("фильтр") -> FILTER
                has("тормоз", "колодк", "диск", "суппорт") -> BRAKES
                has("шин", "резин", "колес", "покрышк", "балансир", "переобув") -> TIRES
                has("аккумулятор", "акб", "батаре") -> BATTERY
                has("свеч", "зажиган") -> SPARK
                has("осмотр", "проверк", "диагност", "техосмотр") -> INSPECTION
                has("мойк") -> WASH
                isPart -> PART
                has("ремень", "грм", "ролик", "натяжител", "помп", "подшипник", "сцеплен", "амортиз", "рычаг", "стойк", "шрус", "сайлент") -> PART
                else -> SERVICE
            }
        }
    }
}
