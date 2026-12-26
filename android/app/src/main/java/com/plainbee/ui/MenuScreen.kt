package com.plainbee.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.plainbee.data.Dish
import com.plainbee.data.Meal
import com.plainbee.data.MenuSelection
import com.plainbee.data.Page
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("d MMMM EEEE", turkish)

/** The dining hall menu of one meal, one day at a time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuScreen() {
    val app = LocalApp.current
    var selection by remember { mutableStateOf(MenuSelection()) }
    // Read again when the app comes back to the foreground, so "today" is right.
    val now = remember(app.reloadToken, selection) { Instant.now() }
    val day = selection.day(now)
    val meal = selection.meal(now)
    PageScreen(
        Page.menu(meal, app.isVegan, day), "Yemekhane", empty = Icons.Outlined.Restaurant to "Menü bulunamadı", isEmpty = { it.isEmpty },
        actions = {
            if (day != MenuSelection.today(now)) GlassButton({ selection = selection.pick(MenuSelection.today(now), now) }) { ButtonLabel("Bugün") }
            GlassButton(
                { app.isVegan = !app.isVegan }, Modifier.semantics { toggleableState = ToggleableState(app.isVegan) },
                tint = if (app.isVegan) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            ) {
                Icon(if (app.isVegan) Icons.Filled.Eco else Icons.Outlined.Eco, "Vejetaryen/vegan menüsü")
            }
        },
        top = {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
                DayPicker(day, { selection = selection.move(it, now) }, { selection = selection.pick(it, now) })
                GlassChoice(Meal.entries.size, meal.ordinal, { selection = selection.pick(Meal.entries[it], now) }, Modifier.fillMaxWidth().height(48.dp)) { index, color ->
                    Text(Meal.entries[index].title, color = color, style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { menu ->
        if (menu.isHoliday) {
            section { row { Text("Yemekhanelerde resmî tatil günlerinde yemek hizmeti verilmiyor.") } }
            return@PageScreen
        }
        section("Vejetaryen/vegan menüsü".takeIf { app.isVegan }) {
            (if (app.isVegan) menu.dishes + menu.choices else menu.dishes).forEach { row { DishLines(it) } }
        }
        if (!app.isVegan && menu.choices.isNotEmpty()) section("Seçmeli 4. çeşit") { menu.choices.forEach { row { DishLines(it) } } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(day: LocalDate, move: (Long) -> Unit, pick: (LocalDate) -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    var isOpen by remember { mutableStateOf(false) }
    GlassButton({ move(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Önceki gün") }
    GlassButton({ isOpen = true }) { ButtonLabel(day.format(dayFormat)) }
    GlassButton({ move(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Sonraki gün") }
    if (isOpen) {
        // The picker counts in UTC days.
        val state = rememberDatePickerState(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ isOpen = false }, confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { pick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                isOpen = false
            }) { Text("Tamam") }
        }, dismissButton = { TextButton({ isOpen = false }) { Text("Vazgeç") } }) { DatePicker(state) }
    }
}

@Composable
private fun DishLines(dish: Dish) = Lines {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(dish.name, Modifier.alignByBaseline().weight(1f), style = MaterialTheme.typography.bodyLarge)
        dish.calories?.let {
            Text("${it.roundToInt()} kcal", Modifier.alignByBaseline(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (dish.allergens.isNotEmpty()) Caption("Alerjen: ${dish.allergens.joinToString(", ")}")
}
