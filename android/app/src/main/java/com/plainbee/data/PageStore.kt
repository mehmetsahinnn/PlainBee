package com.plainbee.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.time.Instant

interface NinovaSource {
    suspend fun text(path: String): String
    suspend fun download(path: String): File
}

fun interface Extractor {
    /** Runs a function of `Extractors.js` over a page and returns its JSON. */
    suspend fun run(name: String, html: String): String
}

data class Snapshot<T>(val value: T, val date: Instant)

/**
 * Reads pages through a source and keeps the last good result of each on disk.
 * `source` serves every site that has no source of its own in `others`; sample data serves them all.
 */
class PageStore(
    val source: NinovaSource,
    private val others: Map<Site, NinovaSource> = emptyMap(),
    private val cache: PageCache?,
    private val extractor: Extractor,
) {
    @Volatile
    private var isClosed = false

    /** Signing out clears the cache; answers that arrive later must not fill it again. */
    fun close() {
        isClosed = true
    }

    fun <T> cached(page: Page<T>): Snapshot<T>? {
        val (text, date) = cache?.read(page.cacheKey) ?: return null
        return runCatching { Snapshot(page.decode(text), date) }.getOrNull()
    }

    suspend fun <T> load(page: Page<T>): Snapshot<T> {
        val text = (others[page.site] ?: source).text(page.path)
        val json = page.extractor?.let { extractor.run(it, text) } ?: text
        return withContext(Dispatchers.Default) {
            val value = try {
                page.decode(json)
            } catch (error: IllegalArgumentException) { // Includes SerializationException.
                throw NinovaError.UnexpectedPage
            }
            if (!isClosed) cache?.write(page.cacheKey, json)
            Snapshot(value, Instant.now())
        }
    }

    /**
     * Fetches the menus of today and the next six days, today first, so the tab opens without waiting.
     * Menus already fetched today are skipped. Stops at the first error; the next call picks up from there.
     */
    suspend fun cacheWeekOfMenus(vegan: Boolean, now: Instant) {
        for (offset in 0L..6L) {
            currentCoroutineContext().ensureActive()
            val day = MenuSelection.today(now).plusDays(offset)
            coroutineScope { Meal.entries.map { meal -> async { cache(Page.menu(meal, vegan, day), now) } } }
        }
    }

    /** Loads a page unless that was already done on the day of `now`. */
    suspend fun cache(page: Page<*>, now: Instant) {
        if (cached(page)?.date?.let(MenuSelection::today) == MenuSelection.today(now)) return
        load(page)
    }
}

/** One JSON file per page in the app's private storage. */
class PageCache(private val directory: File) {
    fun read(key: String): Pair<String, Instant>? {
        val file = file(key)
        return runCatching { file.readText() to Instant.ofEpochMilli(file.lastModified()) }.getOrNull()
    }

    fun write(key: String, text: String) {
        runCatching {
            directory.mkdirs()
            // Written aside first, so an interrupted write cannot damage the last good copy.
            val draft = File.createTempFile("page", null, directory)
            draft.writeText(text)
            draft.renameTo(file(key))
        }
    }

    fun clear() {
        directory.deleteRecursively()
    }

    private fun file(key: String) = File(directory, URLEncoder.encode(key, "UTF-8").replace("*", "%2A") + ".json")
}
