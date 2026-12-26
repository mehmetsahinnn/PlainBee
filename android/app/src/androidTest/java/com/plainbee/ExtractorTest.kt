package com.plainbee

import androidx.test.platform.app.InstrumentationRegistry
import com.plainbee.data.Course
import com.plainbee.data.FileItem
import com.plainbee.data.LabeledItem
import com.plainbee.data.NinovaError
import com.plainbee.data.Page
import com.plainbee.data.PageStore
import com.plainbee.data.SampleNinova
import com.plainbee.session.HtmlExtractor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

/** Runs the real extractors over the invented sample pages. */
class ExtractorTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val extractor = HtmlExtractor(context)
    private val store = PageStore(
        SampleNinova(Instant.parse("2026-12-24T09:00:00Z"), { name -> runCatching { context.assets.open("Samples/$name").bufferedReader().readText() }.getOrNull() }),
        cache = null, extractor = extractor,
    )
    private val algorithms = Course("/Sinif/1.10", "BLG 101E", "CRN: 10001")
    private val design = Course("/Sinif/2.20", "BLG 202", "CRN: 20002")

    private fun <T> load(page: Page<T>): T = runBlocking { store.load(page).value }
    private fun time(text: String) = Instant.parse(text)

    @Test fun courses() = assertEquals(listOf(algorithms, design), load(Page.courses))

    @Test fun announcementsAcrossCourses() {
        val items = load(Page.announcements)
        assertEquals(listOf("Sunum programı", "Ara sınav sonuçları", "Derslik değişikliği"), items.map { it.title })
        val first = items.first()
        assertEquals("BLG 101E - Örnek Algoritmalar", first.course)
        assertEquals("CRN: 10001", first.className)
        assertEquals("Deniz Örnek", first.author)
        assertEquals(time("2026-12-23T08:51:00Z"), first.date)
        // The entity Ninova cuts in half is dropped instead of being shown.
        assertEquals("Merhaba, sunum programı sınıf dosyalarına eklendi. Her grubun s...", first.excerpt)
    }

    @Test fun announcementsOfOneCourse() {
        val item = load(Page.announcements(design)).single()
        assertNull(item.course)
        assertEquals("Ara sınav notları açıklandı.", item.excerpt)
        assertEquals("Ekin Deneme", item.author)
    }

    @Test fun announcementBodyKeepsStyleAndLinks() {
        val body = load(Page.announcement("/Sinif/1.10/Duyuru/1")).body
        assertEquals(
            listOf(
                "Merhaba,", "Sunum programı sınıf dosyalarına eklendi. Her grubun süresi 12 dakika.",
                "• Sunumu PDF olarak yükleyin.", "• Ayrıntılar: https://example.com/program", "Yardım sayfası",
            ),
            body.map { runs -> runs.joinToString("") { it.text } },
        )
        assertEquals(listOf("sınıf dosyalarına", "12 dakika"), body[1].filter { it.bold }.map { it.text })
        assertEquals("https://example.com/program", body[3].last().link)
        assertEquals("https://ninova.itu.edu.tr/tr/yardim/", body[4].first().link)
    }

    @Test fun assignments() {
        val items = load(Page.assignments)
        assertEquals(listOf(false, true), items.map { it.isComplete })
        assertEquals(time("2026-12-25T20:00:00Z"), items[0].end)
        assertEquals("BLG 101E - Örnek Algoritmalar", items[0].course)
        assertEquals(listOf(true, false), load(Page.assignments(algorithms)).map { it.canSubmit })
    }

    @Test fun assignmentDetail() {
        val detail = load(Page.assignment("/Sinif/1.10/Odev/7"))
        assertTrue(detail.canSubmit)
        assertEquals(time("2026-12-17T21:00:00Z"), detail.start)
        assertEquals(time("2026-12-25T20:00:00Z"), detail.end)
        assertEquals(
            listOf("Derste anlatılan yöntemleri örnek veri üzerinde uygulayın.", "• Teslim:", "◦ Geç gönderilen dosyalar kabul edilmez."),
            detail.body.map { runs -> runs.joinToString("") { it.text } },
        )
        assertEquals(listOf("odev-aciklama.pdf"), detail.files.map { it.name })
        assertEquals(listOf(LabeledItem("Rapor", ".pdf, .docx")), detail.requirements)
        assertFalse(load(Page.assignment("/Sinif/1.10/Odev/6")).canSubmit)
    }

    @Test fun filesFoldersAndLinks() {
        val files = load(Page.files("/Sinif/1.10/SinifDosyalari"))
        assertEquals(listOf(FileItem.Kind.FOLDER, FileItem.Kind.FILE, FileItem.Kind.LINK), files.map { it.kind })
        assertEquals("pdf", files[1].type)
        assertEquals(listOf("Hafta 1", "Hafta 2"), load(Page.files(files[0].path)).map { it.name })
        assertTrue(load(Page.files("/Sinif/1.10/DersDosyalari")).isEmpty())
    }

    @Test fun gradesWithStatistics() {
        val book = load(Page.grades(algorithms))
        assertEquals(listOf("74,00", "90,00", null), book.items.map { it.value })
        assertTrue(LabeledItem("Sıralamanız", "12") in book.items[0].stats)
        assertTrue(LabeledItem("Ortalama", "78,10") in book.items[1].stats)
        assertTrue(book.items[2].stats.isEmpty())
        assertEquals(LabeledItem("Ağırlıklı Ortalamanız", "40,20"), book.average)
    }

    @Test fun attendance() {
        val sections = load(Page.attendance(algorithms))
        assertEquals(listOf("Kepler Yoklama Bilgileri"), sections.map { it.title })
        assertEquals(LabeledItem("3. Hafta", "1 1 0"), sections[0].items[2])
        assertTrue(load(Page.attendance(design)).isEmpty())
    }

    @Test fun courseInfo() {
        val info = load(Page.info(algorithms))
        assertEquals("Örnek Algoritmalar", info.name)
        val items = info.sections.flatMap { it.items }
        assertTrue(items.containsAll(listOf(LabeledItem("Ders Kodu", "BLG 101E"), LabeledItem("Perşembe 09:30 - 12:29", "D-201"), LabeledItem("Kredi", "3"))))
        assertFalse(items.any { it.label == "Sınıf Yardımcıları" })
    }

    @Test fun changedLayoutIsReported() = runBlocking {
        try {
            extractor.run("grades", "<html><body>Bakım çalışması</body></html>")
            fail("Expected an error")
        } catch (error: NinovaError) {
            assertEquals(NinovaError.UnexpectedPage, error)
        }
    }
}
