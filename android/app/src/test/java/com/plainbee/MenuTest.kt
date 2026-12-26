package com.plainbee

import com.plainbee.data.DailyMenu
import com.plainbee.data.Meal
import com.plainbee.data.MenuSelection
import com.plainbee.data.NinovaError
import com.plainbee.data.NinovaSource
import com.plainbee.data.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.Collections

class MenuTest {
    private val today = LocalDate.of(2026, 12, 24)

    @Test fun requestMatchesThePortal() {
        // 22:30 UTC is already the next day in Istanbul.
        val day = MenuSelection.today(Instant.parse("2026-12-24T22:30:00Z"))
        val page = Page.menu(Meal.DINNER, false, day)
        assertEquals(
            "https://portal.itu.edu.tr/apps/default/service/service.aspx/GetFoodMenu2?notIncludeKey=%27vejeteryan%27&ogunKey=%27itu-aksam-yemegi-genel%27&date=%2725.12.2026%27",
            page.site.url(page.path),
        )
        assertTrue(Page.menu(Meal.LUNCH, true, day).path.endsWith("?notIncludeKey=%27ana-yemek%27&ogunKey=%27itu-ogle-yemegi-vegan%27&date=%2725.12.2026%27"))
    }

    @Test fun dishesChoicesCaloriesAndAllergens() = runBlocking {
        val store = store()
        val dinner = store.load(Page.menu(Meal.DINNER, false, today)).value
        assertEquals(listOf("Örnek Domates Çorbası", "Örnek Köfte", "Peynirli Erişte"), dinner.dishes.map { it.name })
        assertEquals(listOf("Mevsim Salatası", "Limonata"), dinner.choices.map { it.name })
        assertEquals(433.49, dinner.dishes[1].calories)
        assertEquals(listOf("Yumurta", "Gluten içeren tahıllar", "Süt (laktoz dahil)"), dinner.dishes[1].allergens)

        // A side dish listed after the choices is still part of the meal, and stray spaces are gone.
        val lunch = store.load(Page.menu(Meal.LUNCH, false, today)).value
        assertEquals(listOf("Örnek Sebze Çorbası", "Fırında Örnek Tavuk", "Sade Pilav", "Garnitür Havuç"), lunch.dishes.map { it.name })
        assertEquals("Zeytinyağlı Örnek Fasulye", store.load(Page.menu(Meal.LUNCH, true, today)).value.dishes[1].name)
    }

    @Test fun daysWithoutAMenu() = runBlocking {
        assertTrue(store().load(Page.menu(Meal.LUNCH, false, today.plusDays(30))).value.isEmpty)
        val holiday = DailyMenu.decode("""{"d":{"FoodList":null,"StatusCode":1}}""")
        assertTrue(holiday.isHoliday && !holiday.isEmpty)
        assertFails(NinovaError.MenuUnavailable) { DailyMenu.decode("""{"d":{"FoodList":null,"StatusCode":2}}""") }
    }

    @Test fun incompleteDishesAndUnknownAllergenNamesAreKept() {
        val menu = DailyMenu.decode(
            """{"d":{"StatusCode":0,"FoodList":[{"ObjectId":1,"FoodName":"Örnek","FoodType":null,"TotalWeight":"","FoodSideEffectInformationList":
            [{"ObjectId":12,"SideEffectName":"Kükürt dioksit ve sülfitler"}]},{"ObjectId":2,"FoodName":"Örnek 2","FoodType":null,"TotalWeight":null,"FoodSideEffectInformationList":null}]}}""",
        )
        assertEquals(listOf(null, null), menu.dishes.map { it.calories })
        assertEquals(listOf(listOf("Kükürt dioksit ve sülfitler"), emptyList()), menu.dishes.map { it.allergens })
    }

    @Test fun allergensAreShortenedOnlyWithoutLoss() = mapOf(
        "Süt ve süt ürünleri (laktoz dahil)" to "Süt (laktoz dahil)",
        "Gluten içeren tahıllar ve bunların ürünleri" to "Gluten içeren tahıllar",
        "Kereviz  ve kereviz ürünleri" to "Kereviz",
        "Susam ve hardal ürünleri" to "Susam ve hardal ürünleri",
        "Susam ve hardal ve hardal ürünleri" to "Susam ve hardal ve hardal ürünleri",
    ).forEach { (name, expected) ->
        val menu = DailyMenu.decode("""{"d":{"StatusCode":0,"FoodList":[{"ObjectId":1,"FoodName":"Örnek","FoodSideEffectInformationList":[{"ObjectId":1,"SideEffectName":"$name"}]}]}}""")
        assertEquals(listOf(expected), menu.dishes.first().allergens)
    }

    @Test fun menusAreCachedPerDayAndMeal() = runBlocking {
        val store = store(cache = temporaryCache())
        val dinner = Page.menu(Meal.DINNER, false, today)
        val loaded = store.load(dinner).value
        assertEquals(loaded, store.cached(dinner)?.value)
        assertNull(store.cached(Page.menu(Meal.LUNCH, false, today)))
        assertNull(store.cached(Page.menu(Meal.DINNER, false, today.plusDays(1))))
    }

    /** Counts requests and can fail or stall like a real connection. */
    private class CountingSource : NinovaSource {
        private val sample = sampleNinova(Instant.now())
        val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var failure: NinovaError? = null
        var pause = 0L

        override suspend fun text(path: String): String {
            requests += path
            failure?.let { throw it }
            Thread.sleep(pause) // Like a request that is already on its way, this does not stop when the caller is cancelled.
            return sample.text(path)
        }

        override suspend fun download(path: String) = throw NinovaError.Offline
    }

    @Test fun aWeekIsCachedOncePerDay() = runBlocking {
        val source = CountingSource()
        val now = Instant.now()
        val store = store(source, cache = temporaryCache())
        store.cacheWeekOfMenus(false, now)
        assertEquals(14, source.requests.size)
        assertEquals(14, source.requests.toSet().size)
        for (offset in 0L..6L) {
            Meal.entries.forEach { assertNotNull(store.cached(Page.menu(it, false, MenuSelection.today(now).plusDays(offset)))) }
        }
        store.cacheWeekOfMenus(false, now)
        assertEquals(14, source.requests.size)

        // The next day everything is fetched again, because menus can change.
        store.cacheWeekOfMenus(false, now.plusSeconds(86_400))
        assertEquals(28, source.requests.size)
    }

    @Test fun cachingStopsWhenALoginIsNeeded() = runBlocking {
        val source = CountingSource().apply { failure = NinovaError.LoginRequired }
        assertFails(NinovaError.LoginRequired) { store(source, cache = temporaryCache()).cacheWeekOfMenus(false, Instant.now()) }
        assertTrue(source.requests.size <= 2)
    }

    @Test fun nothingIsCachedAfterSigningOut() = runBlocking {
        val source = CountingSource().apply { pause = 300 }
        val store = store(source, cache = temporaryCache())
        val now = Instant.now()
        val work = async(kotlinx.coroutines.Dispatchers.IO) { store.cacheWeekOfMenus(false, now) }
        while (source.requests.isEmpty()) delay(5)
        store.close()
        work.cancel()
        try {
            work.await()
        } catch (_: CancellationException) {
        }
        work.join()
        assertTrue(source.requests.size <= 2)
        Meal.entries.forEach { assertNull(store.cached(Page.menu(it, false, MenuSelection.today(now)))) }
    }

    @Test fun selectionFollowsTheClockUntilPicked() {
        val morning = christmasEve
        val evening = Instant.parse("2026-12-24T15:00:00Z")
        val nextDay = Instant.parse("2026-12-25T07:00:00Z")
        var selection = MenuSelection()
        assertEquals(today, selection.day(morning))
        assertEquals(Meal.LUNCH, selection.meal(morning))
        assertEquals(Meal.DINNER, selection.meal(evening))

        selection = selection.pick(Meal.DINNER, morning).move(2, morning)
        assertEquals(today.plusDays(2), selection.day(evening))
        assertEquals(Meal.DINNER, selection.meal(morning))

        // Yesterday's picks do not hide today's menu.
        assertEquals(today.plusDays(1), selection.day(nextDay))
        assertEquals(Meal.LUNCH, selection.meal(nextDay))
    }
}
