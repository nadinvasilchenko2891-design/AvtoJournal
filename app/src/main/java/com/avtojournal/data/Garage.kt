package com.avtojournal.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * «Мой гараж» (V34): то, что не относится к одной машине, — склад деталей, список «Купить», общие расходы, заметки.
 *
 * Деньги считаем ОДИН раз: деталь видна в общих тратах в месяц покупки, у машины — в день установки,
 * а в сумме «Потрачено» установленная со склада деталь второй раз не прибавляется ([GarageSnapshot.counted]).
 */
@Serializable
@Entity(tableName = "stock_items")
data class StockItem(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val brand: String = "",
    val partNumber: String = "",
    /** Цена за всё купленное количество, в основной валюте. */
    val price: Double = 0.0,
    /** Сколько купили. Остаток считается: купили − поставили − ушло. */
    val quantity: Double = 1.0,
    val unit: String = "шт.",
    val shop: String = "",
    val boughtAt: Long = now(),
    /** К каким машинам подходит (id через запятую); пусто — ещё не решили, подходит любой. */
    val vehicleIds: String = "",
    /** Где лежит: «Гараж, полка 2». */
    val location: String = "",
    /** До какого дня магазин примет обратно. */
    val returnUntil: Long? = null,
    val photoFile: String? = null,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    // ---- v11 ----
    /** Остальные фото (имена файлов через запятую); первое — [photoFile]. Читать и менять через [photoFiles]/[withPhotos]. */
    val morePhotos: String = "",
    /** Гарантия на деталь: переходит в запись, когда деталь поставят на машину. */
    val warrantyUntil: Long? = null,
    // ---- v12 ----
    /** Чек и общие фото покупки (копии, через запятую) — отдельно от фото самой детали. */
    val receiptPhotos: String = "",
) {
    fun receiptFiles(): List<String> = receiptPhotos.split(',').filter { it.isNotBlank() }
    /** Все файлы детали: для копии, удаления и уборки мусора. */
    fun allFiles(): List<String> = (photoFiles() + receiptFiles()).distinct()
    fun photoFiles(): List<String> = (listOfNotNull(photoFile) + morePhotos.split(',')).filter { it.isNotBlank() }.distinct()
    fun withPhotos(names: List<String>): StockItem = copy(photoFile = names.firstOrNull(), morePhotos = names.drop(1).joinToString(","))
    fun vehicles(): Set<String> = vehicleIds.split(',').filter { it.isNotBlank() }.toSet()
    fun fits(vehicleId: String): Boolean = vehicles().let { it.isEmpty() || vehicleId in it }
    val unitCost: Double get() = if (quantity > 0) price / quantity else price
}

/** Деталь ушла со склада не на машину. Поставленное на машину хранится в самой записи (Part.stockId). */
@Serializable
@Entity(tableName = "stock_outs", indices = [Index("itemId")])
data class StockOut(
    @PrimaryKey val id: String = newId(),
    val itemId: String,
    /** RETURNED / SOLD / LOST / CAR (машину удалили, деталь осталась на ней). */
    val kind: String,
    val quantity: Double,
    /** Сколько денег вернулось. */
    val amount: Double = 0.0,
    val date: Long = now(),
    val note: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

object OutKind {
    const val RETURNED = "RETURNED"
    const val SOLD = "SOLD"
    const val LOST = "LOST"
    const val CAR = "CAR"
    fun title(k: String) = when (k) {
        RETURNED -> "вернул в магазин"
        SOLD -> "продал"
        CAR -> "осталась на машине"
        else -> "возврата нет"
    }
}

/** Строка гаража: общий расход, покупка из списка «Купить» или заметка. */
@Serializable
@Entity(tableName = "garage_entries", indices = [Index("kind")])
data class GarageEntry(
    @PrimaryKey val id: String = newId(),
    /** COST / BUY / NOTE */
    val kind: String,
    val title: String,
    val text: String = "",
    /** «Купить»: для какой машины; пусто — в гараж. */
    val vehicleId: String = "",
    val amount: Double = 0.0,
    val date: Long = now(),
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

object EntryKind {
    const val COST = "COST"
    const val BUY = "BUY"
    const val NOTE = "NOTE"
}

/** Деталь со склада, поставленная на машину (строка запчасти в записи). */
data class StockUse(
    val partId: String,
    val stockId: String,
    val recordId: String,
    val vehicleId: String,
    val recordDate: Long,
    val recordTitle: String,
    val quantity: Double?,
    val price: Double?,
) {
    val qty: Double get() = quantity ?: 1.0
}

data class GarageSnapshot(
    val items: List<StockItem> = emptyList(),
    val outs: List<StockOut> = emptyList(),
    val uses: List<StockUse> = emptyList(),
    val entries: List<GarageEntry> = emptyList(),
) {
    private val outsBy by lazy { outs.groupBy { it.itemId } }
    private val usesBy by lazy { uses.groupBy { it.stockId } }
    fun outsOf(id: String) = outsBy[id].orEmpty()
    fun usesOf(id: String) = usesBy[id].orEmpty()

    /** Сколько лежит. 5 л − 4,3 л = 0,7 л ровно, без хвостов вычитания. */
    fun left(i: StockItem): Double = round3(i.quantity - outsOf(i.id).sumOf { it.quantity } - usesOf(i.id).sumOf { it.qty }).coerceAtLeast(0.0)
    fun leftCost(i: StockItem): Double = i.unitCost * left(i)

    val lying: List<StockItem> by lazy { items.filter { left(it) > 0 }.sortedByDescending { it.boughtAt } }
    val gone: List<StockItem> by lazy { items.filter { left(it) <= 0 }.sortedByDescending { it.updatedAt } }
    val worth: Double get() = lying.sumOf { leftCost(it) }

    fun of(kind: String) = entries.filter { it.kind == kind }
    val costs get() = of(EntryKind.COST).sortedByDescending { it.date }
    val toBuy get() = of(EntryKind.BUY).sortedBy { it.createdAt }
    val notes get() = of(EntryKind.NOTE).sortedByDescending { it.updatedAt }

    /** Траты гаража за время [from, to): куплено на склад + общие расходы − вернули и продали. */
    fun spent(from: Long, to: Long = Long.MAX_VALUE): Double =
        items.filter { it.boughtAt in from until to }.sumOf { it.price } +
            of(EntryKind.COST).filter { it.date in from until to }.sumOf { it.amount } -
            outs.filter { it.date in from until to }.sumOf { it.amount }

    /** Уже посчитано при покупке: стоимость деталей со склада внутри записей машин за это время. */
    fun counted(from: Long, to: Long = Long.MAX_VALUE): Double {
        val byId = items.associateBy { it.id }
        return uses.filter { it.recordDate in from until to }.sumOf { u ->
            val item = byId[u.stockId] ?: return@sumOf 0.0
            minOf(u.price ?: 0.0, item.unitCost * u.qty)
        }
    }

    /** Скоро нельзя будет вернуть: ближайшая дата среди лежащих деталей. */
    fun returnSoon(nowMs: Long, days: Int = 14): StockItem? =
        lying.filter { it.returnUntil != null && Math.floorDiv(it.returnUntil - nowMs, DAY_MS) in 0..days.toLong() }.minByOrNull { it.returnUntil!! }

    val isEmpty get() = items.isEmpty() && entries.isEmpty()

    companion object {
        fun round3(v: Double) = Math.round(v * 1000) / 1000.0
    }
}

object StockLogic {
    private val small = setOf("для", "или", "под", "без", "при", "передн", "задн", "лев", "прав", "замена", "ремонт", "комплект")

    private fun words(s: String): Set<String> = s.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\d]+"))
        .filter { w -> w.length >= 4 && small.none { w.startsWith(it) } }.toSet()

    /** Одно слово в разных формах: масло — масла — масляный, колодки — колодок, свечи — свечей. */
    private fun same(a: String, b: String): Boolean = a.commonPrefixWith(b).length >= maxOf(4, minOf(a.length, b.length) - 2)

    /** «Есть на складе»: детали, о которых говорит название работы или отмеченный пункт регламента. */
    fun matching(items: List<StockItem>, title: String, planTitles: List<String>): List<StockItem> {
        val want = words(title) + planTitles.flatMap { words(it) }
        if (want.isEmpty()) return emptyList()
        return items.map { it to words(it.name).count { w -> want.any { x -> same(w, x) } } }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    /** Сколько предложить: штуки — по одной, жидкость — сколько осталось. */
    fun suggestQty(i: StockItem, left: Double): Double = if (i.unit == "л") left else minOf(1.0, left)

    fun toPart(i: StockItem, qty: Double, recordId: String): Part = Part(
        recordId = recordId, name = i.name, brand = i.brand, partNumber = i.partNumber, shop = i.shop,
        price = Math.round(i.unitCost * qty * 100) / 100.0, quantity = qty, stockId = i.id, warrantyUntil = i.warrantyUntil,
    )
}
