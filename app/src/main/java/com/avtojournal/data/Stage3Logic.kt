package com.avtojournal.data

// ======================= Поиск запчасти по артикулу =======================

data class PartStore(val name: String, val template: String) {
    fun url(query: String): String = template.replace("{q}", java.net.URLEncoder.encode(query.trim(), "UTF-8"))
}

object PartSearch {
    /** По умолчанию — поиск по сайту магазина через Google: работает всегда, даже если сайт сменит адреса. */
    val defaults = listOf(
        PartStore("Autodoc", "https://www.google.com/search?q={q}+site%3Aautodoc.ua"),
        PartStore("Exist.ua", "https://www.google.com/search?q={q}+site%3Aexist.ua"),
        PartStore("Elit.ua", "https://www.google.com/search?q={q}+site%3Aelit.ua"),
    )

    fun parse(s: String): List<PartStore> = s.split('\n').mapNotNull { l ->
        val i = l.indexOf('|')
        if (i <= 0) null else PartStore(l.substring(0, i).trim(), l.substring(i + 1).trim())
    }.filter { it.template.contains("{q}") }

    fun format(list: List<PartStore>) = list.joinToString("\n") { "${it.name}|${it.template}" }

    /** Что искать: артикул, а если его нет — производитель + название. */
    fun query(name: String, brand: String, number: String): String =
        if (number.isNotBlank()) listOf(brand, number).filter { it.isNotBlank() }.joinToString(" ")
        else listOf(brand, name).filter { it.isNotBlank() }.joinToString(" ")
}

// ======================= Способы оплаты =======================

object PayMethods {
    val defaults = listOf("Наличные", "Карта")
    fun parse(s: String) = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    fun format(l: List<String>) = l.joinToString(";")
}
