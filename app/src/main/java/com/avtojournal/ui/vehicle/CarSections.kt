package com.avtojournal.ui.vehicle

import androidx.compose.runtime.remember
import com.avtojournal.ui.kit.pressScale
import com.avtojournal.ui.kit.glow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import com.avtojournal.ui.tour.tourTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Разделы карточки машины (с 4.21.0 — 8 штук). 4 из них пользователь ставит на нижнюю панель, остальные — в меню ☰.
 * MENU — сама кнопка меню: её тоже можно поставить в ячейку (по умолчанию — справа внизу).
 * Шины и Запчасти — вкладки Паспорта, Итоги месяца — вкладка Статистики, Осмотр/ДТП/Граница — вкладки «На дороге».
 */
enum class CarSection(val title: String, val icon: ImageVector, val group: String, val full: String = title, val sub: String? = null) {
    HOME("Главная", Icons.Filled.Home, "Машина", sub = "что сделать"),
    JOURNAL("Журнал", Icons.Filled.FormatListBulleted, "Машина", sub = "все записи"),
    MAINTENANCE("План", Icons.Filled.CalendarMonth, "Машина", sub = "регламент, бюджет"),
    DOCUMENTS("Документы", Icons.Filled.Description, "Машина", sub = "сроки"),
    PASSPORT("Паспорт", Icons.Filled.DirectionsCar, "Машина", "Паспорт автомобиля", "данные, запчасти, шины"),
    STATS("Статистика", Icons.Filled.BarChart, "Анализ", sub = "месяц, год, всё время"),
    MAP("Карта", Icons.Filled.Map, "Дорога", "Карта: всё для машины рядом", "АЗС, СТО рядом"),
    SITUATIONS("На дороге", Icons.Filled.ReportProblem, "Дорога", sub = "осмотр, ДТП, граница"),
    MENU("Меню", Icons.Filled.Menu, "");

    /** Цвет плашки в меню — из общей палитры категорий. */
    val tint: androidx.compose.ui.graphics.Color get() = when (this) {
        HOME, JOURNAL, MENU -> com.avtojournal.ui.Palette.service
        MAINTENANCE -> com.avtojournal.ui.Palette.service
        DOCUMENTS -> com.avtojournal.ui.Palette.docs
        PASSPORT -> com.avtojournal.ui.Palette.money
        STATS -> com.avtojournal.ui.Palette.fuel
        MAP -> com.avtojournal.ui.Palette.repair
        SITUATIONS -> androidx.compose.ui.graphics.Color(0xFFE11D48)
    }

    companion object {
        /** Понимает и старые имена разделов (до 4.21.0): «TIRES» → PASSPORT и т.п. */
        fun of(name: String): CarSection? = com.avtojournal.data.NavSlots.section(name)?.let { n -> entries.firstOrNull { it.name == n } }

        val DEFAULT = listOf(HOME, JOURNAL, MAINTENANCE, MENU)

        /** Ровно 4 разных раздела; старые переводим в новые, повреждённые настройки — по умолчанию. */
        fun slots(names: List<String>): List<CarSection> {
            val list = com.avtojournal.data.NavSlots.migrate(names).mapNotNull { n -> entries.firstOrNull { it.name == n } }.distinct()
            return if (list.size == 4) list else DEFAULT
        }
    }
}

/** Вкладки Паспорта. */
enum class PassportPage(val title: String) { DATA("Данные"), PARTS("Запчасти"), TIRES("Шины") }

/** Вкладки раздела «На дороге». */
enum class SituationPage(val title: String) { INSPECTION("Осмотр"), ACCIDENT("ДТП"), BORDER("Граница") }

/** Вкладки внутри раздела (как в Плане: Регламент · Бюджет · Жалобы). */
@Composable
fun SubTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // обычная строка, не LazyRow: 3 вкладки помещаются, а второй прокручиваемый список мешает прокрутке экрана
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        titles.forEachIndexed { i, t ->
            com.avtojournal.ui.kit.FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { com.avtojournal.ui.AutoSizeText(t, style = MaterialTheme.typography.labelLarge, minSize = 9.sp) })
        }
    }
}

/**
 * Нижняя панель: 2 раздела | большая «+» | 2 раздела.
 * Разделы — вкладки (Role.Tab), «+» — новая запись в журнал.
 */
@Composable
fun CarBottomBar(
    slots: List<CarSection>,
    selected: CarSection,
    onSelect: (CarSection) -> Unit,
    onAdd: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 8.dp) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                slots.take(2).forEach { NavItem(it, it == selected, Modifier.weight(1f)) { onSelect(it) } }
                val press = remember { MutableInteractionSource() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .then(Modifier.tourTarget("plus"))
                            .pressScale(press, 0.92f)
                            .glow(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.primary)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onAdd)
                            .semantics { contentDescription = "Новая запись" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
                    }
                }
                slots.drop(2).take(2).forEach { NavItem(it, it == selected, Modifier.weight(1f)) { onSelect(it) } }
            }
        }
    }
}

@Composable
private fun NavItem(section: CarSection, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .height(60.dp)
            .then(Modifier.tourTarget("nav_" + section.name))
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, role = if (section == CarSection.MENU) Role.Button else Role.Tab, onClick = onClick)
            .semantics { if (section == CarSection.MENU) contentDescription = "Ещё" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 14.dp, vertical = 3.dp),
        ) { Icon(section.icon, null, tint = color, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(3.dp))
        com.avtojournal.ui.AutoSizeText(
            section.title,
            maxSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = color,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Кнопка «+ Добавить …» в начале списка раздела (в стиле макета: пунктирная рамка). */
@Composable
fun AddRowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Icon(Icons.Filled.Add, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Ячейка-образец панели на экране настройки. */
@Composable
fun SlotPreview(index: Int, section: CarSection, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(14.dp),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Ячейка ${index + 1}: ${section.title}" }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(section.icon, null, tint = if (selected) primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        com.avtojournal.ui.AutoSizeText(section.title, maxSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 2.dp))
    }
}
