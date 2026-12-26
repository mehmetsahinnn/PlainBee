package com.plainbee.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

enum class Meal(val key: String, val title: String) {
    LUNCH("ogle", "Öğle"),
    DINNER("aksam", "Akşam"),
}

/** One meal of one day in İTÜ's dining halls. */
data class DailyMenu(
    val dishes: List<Dish>,
    /** "Seçmeli 4. Çeşit": the diner picks one of these. */
    val choices: List<Dish>,
    val isHoliday: Boolean,
) {
    val isEmpty: Boolean get() = dishes.isEmpty() && choices.isEmpty() && !isHoliday

    companion object {
        private const val CHOICE_TYPE = "Tatlı-Salata-Meyve-İçecek Çeşitleri"

        /** Decodes the portal's `GetFoodMenu2` response. */
        fun decode(json: String): DailyMenu {
            val content = ninovaJson.decodeFromString<MenuResponse>(json).d
            // The portal's own page treats 1 as a holiday and anything above as a failure.
            if (content.StatusCode !in 0..1) throw NinovaError.MenuUnavailable
            val isHoliday = content.StatusCode == 1
            val foods = if (isHoliday) emptyList() else content.FoodList.orEmpty()
            val (choices, dishes) = foods.partition { it.FoodType == CHOICE_TYPE }
            return DailyMenu(dishes.map(::dish), choices.map(::dish), isHoliday)
        }

        private fun dish(food: MenuResponse.Food) = Dish(
            id = food.ObjectId,
            name = food.FoodName.tidied,
            calories = food.TotalWeight?.replace(',', '.')?.toDoubleOrNull(),
            // The portal repeats an allergen once per ingredient.
            allergens = food.FoodSideEffectInformationList.orEmpty().distinctBy { it.ObjectId }.map { shortAllergen(it.SideEffectName.tidied) },
        )

        private val repeatedName = Regex("(.+?) ve (.+?) ürünleri( \\(.+\\))?")

        /**
         * "Süt ve süt ürünleri (laktoz dahil)" -> "Süt (laktoz dahil)".
         * Shortened only when the second half repeats the first, so no allergen can get lost.
         */
        private fun shortAllergen(name: String): String {
            val (first, second, rest) = repeatedName.matchEntire(name)?.destructured ?: return name
            return if (second == "bunların" || second.lowercase() == first.lowercase()) first + rest else name
        }
    }
}

data class Dish(val id: Int, val name: String, val calories: Double?, val allergens: List<String>)

@Serializable
@Suppress("PropertyName") // The portal's own names.
private data class MenuResponse(val d: Content) {
    @Serializable
    data class Content(val FoodList: List<Food>? = null, val StatusCode: Int)

    @Serializable
    data class Food(
        val ObjectId: Int,
        val FoodName: String,
        val FoodType: String? = null,
        /** Calories in spite of the name, with a decimal comma. */
        val TotalWeight: String? = null,
        val FoodSideEffectInformationList: List<Allergen>? = null,
    )

    @Serializable
    data class Allergen(val ObjectId: Int, val SideEffectName: String)
}

/**
 * The day and meal on screen. Until the user picks something it follows the clock,
 * and a pick is dropped the next day so the tab always opens on the current menu.
 */
data class MenuSelection(
    private val pickedDay: LocalDate? = null,
    private val pickedMeal: Meal? = null,
    private val pickedOn: LocalDate? = null,
) {
    fun day(now: Instant): LocalDate = current(now).pickedDay ?: today(now)

    /** Switches to dinner at 14:00, as the portal does. */
    fun meal(now: Instant): Meal = current(now).pickedMeal ?: if (now.atZone(istanbul).hour < 14) Meal.LUNCH else Meal.DINNER

    fun pick(day: LocalDate, now: Instant) = current(now).copy(pickedDay = day.takeIf { it != today(now) }, pickedOn = today(now))

    fun pick(meal: Meal, now: Instant) = current(now).copy(pickedMeal = meal, pickedOn = today(now))

    fun move(days: Long, now: Instant) = pick(day(now).plusDays(days), now)

    private fun current(now: Instant) = if (pickedOn == today(now)) this else MenuSelection()

    companion object {
        fun today(now: Instant): LocalDate = now.atZone(istanbul).toLocalDate()
    }
}
