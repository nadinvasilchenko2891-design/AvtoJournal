package com.avtojournal.data

/**
 * Простая покупка (V39): в записи «Покупка» одна деталь, и название вводят один раз.
 * Внутри это та же запись с одной запчастью — история покупок и артикулы работают как раньше.
 */
object Purchase {
    data class Simple(val name: String, val brand: String, val shop: String)

    /** Названия «по умолчанию»: человек ничего не вписывал. */
    private val empty = setOf("", "покупка", "запчасти")

    /**
     * Можно ли показать запись простой формой, ничего не потеряв. null — открываем подробную, как раньше.
     * Без запчасти ([partName] = null) запись — это просто «что купили и за сколько».
     */
    fun simple(title: String, place: String, work: Double, partName: String?, partBrand: String = "", partShop: String = ""): Simple? {
        val t = title.trim(); val p = place.trim()
        if (partName == null) return Simple(if (t.lowercase() in empty) "" else t, "", p)
        if (work > 0) return null
        val n = partName.trim(); val b = partBrand.trim(); val s = partShop.trim()
        // купили в одном магазине, а в запчасти вписан другой — оба названия видны только в подробной форме
        if (p.isNotEmpty() && s.isNotEmpty() && !p.equals(s, ignoreCase = true)) return null
        val shop = p.ifEmpty { s }
        return when {
            t.lowercase() in empty -> Simple(n, b, shop)
            n.isEmpty() || n.equals(t, ignoreCase = true) -> Simple(t, b, shop)
            // «Термостат», а в запчасти вместо названия вписали фирму: «MAHLE»
            n.equals(b, ignoreCase = true) || (b.isEmpty() && isBrand(n)) -> Simple(t, n, shop)
            else -> null
        }
    }

    private fun isBrand(s: String) = Regex("[A-Za-z][A-Za-z&.\\-]+").matches(s)
}
