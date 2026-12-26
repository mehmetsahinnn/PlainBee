package com.plainbee

import com.plainbee.data.Extractor
import com.plainbee.data.NinovaError
import com.plainbee.data.NinovaSource
import com.plainbee.data.PageCache
import com.plainbee.data.PageStore
import com.plainbee.data.SampleNinova
import com.plainbee.data.Site
import org.junit.Assert.fail
import java.io.File
import java.nio.file.Files
import java.time.Instant

val christmasEve: Instant = Instant.parse("2026-12-24T09:00:00Z")

/** The sample files the iOS app uses too. */
fun sampleNinova(now: Instant = christmasEve) = SampleNinova(now, { name ->
    File("../../PlainBee/Resources/Samples/$name").takeIf(File::exists)?.readText()
})

private val noExtractor = Extractor { _, _ -> error("HTML pages are tested on a device") }

fun store(source: NinovaSource = sampleNinova(), others: Map<Site, NinovaSource> = emptyMap(), cache: PageCache? = null) =
    PageStore(source, others, cache, noExtractor)

fun temporaryCache() = PageCache(Files.createTempDirectory("pages").toFile().apply { deleteOnExit() })

suspend fun assertFails(expected: NinovaError, work: suspend () -> Unit) {
    try {
        work()
    } catch (error: NinovaError) {
        if (error != expected) fail("Expected $expected, got $error")
        return
    }
    fail("Expected $expected")
}
