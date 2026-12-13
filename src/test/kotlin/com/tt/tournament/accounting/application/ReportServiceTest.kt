package com.tt.tournament.accounting.application

import com.tt.tournament.xmlimport.application.XmlImportService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.openpdf.text.pdf.PdfReader
import org.openpdf.text.pdf.parser.PdfTextExtractor
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.io.File

/**
 * Generates the printed reports from the real click-tt exports of the 2027 tournament
 * (Saturday: Nachwuchs + Senioren, Sunday: Damen + Erwachsene) and reads the PDFs back.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReportServiceTest {

    @Autowired
    private lateinit var reportService: ReportService

    @Autowired
    private lateinit var xmlImportService: XmlImportService

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Test
    fun `Given the saturday export is imported when the saturday receipts are generated then every saturday player gets a receipt`() {
        // given
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generateSaturdayReportBytes()

        // then
        val pages = pagesOf(pdf)
        assertThat(pages.filter { it.contains("Michael Brickenstein") }).hasSize(1)
        assertThat(pages.filter { it.contains("Erik Lang") }).hasSize(1)
        assertThat(pages.filter { it.contains("Bernd Oberle") }).hasSize(1)
    }

    @Test
    fun `Given a player in two saturday disciplines when the saturday receipts are generated then the receipt shows both fees and their sum`() {
        // given - Bernd Oberle plays Senioren 40 and Senioren 50 Einzel, 13 EUR each
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generateSaturdayReportBytes()

        // then
        val receipt = pagesOf(pdf).single { it.contains("Bernd Oberle") }
        assertThat(receipt).contains("Senioren 40 Einzel", "Senioren 50 Einzel", "13€", "26€")
    }

    @Test
    fun `Given a player registered on both days when the sunday receipts are generated then only sunday disciplines are listed`() {
        // given - Nicole Schmidt plays Senioren 40 + 50 on Saturday and Damen Einzel on Sunday
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generateSundayReportBytes()

        // then
        val receipt = pagesOf(pdf).single { it.contains("Nicole Schmidt") }
        assertThat(receipt).contains("Damen Einzel", "13€")
        assertThat(receipt).doesNotContain("Senioren")
        assertThat(pagesOf(pdf)).noneMatch { it.contains("Michael Brickenstein") }
    }

    @Test
    fun `Given nobody is registered for saturday when the saturday receipts are generated then a valid PDF says so`() {
        // given - only the Sunday export, and the bundled test data starts on a Sunday as well
        xmlImportService.importTournamentData(readExport("tournamentExport_Sonntag_2027.xml"))

        // when
        val pdf = reportService.generateSaturdayReportBytes()

        // then
        assertThat(pagesOf(pdf)).singleElement().asString().contains("Keine Anmeldungen")
    }

    @Test
    fun `Given the exports are imported when the player lists are generated then a valid PDF lists the players of each singles discipline`() {
        // given
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generatePlayerListsBytes()

        // then
        val pages = pagesOf(pdf)
        val senioren40 = pages.single { it.contains("Senioren 40 Einzel") }
        assertThat(senioren40).contains("Brickenstein", "Clemense", "Marijic", "Özdemir")
        assertThat(pages.single { it.contains("Damen Einzel") }).contains("Schmidt")
        assertThat(pages).noneMatch { it.contains("Doppel") }
    }

    @Test
    fun `Given no singles enrollments exist when the player lists are generated then a valid PDF says so`() {
        // given
        jdbcClient.sql("DELETE FROM typeperplayer").update()

        // when
        val pdf = reportService.generatePlayerListsBytes()

        // then
        assertThat(pagesOf(pdf)).singleElement().asString().contains("Keine Anmeldungen")
    }

    private fun importSaturdayAndSunday() {
        listOf("tournamentExport_Samstag_2027.xml", "tournamentExport_Sonntag_2027.xml").forEach {
            val response = xmlImportService.importTournamentData(readExport(it))
            assertThat(response.success).describedAs("import of $it: ${response.errors}").isTrue()
        }
    }

    private fun readExport(name: String) = File("src/test/resources/$name").readText()

    /** Fails unless [pdf] is a readable PDF; returns the text of each page. */
    private fun pagesOf(pdf: ByteArray): List<String> {
        assertThat(pdf).describedAs("PDF bytes").isNotEmpty()
        PdfReader(pdf).use { reader ->
            val extractor = PdfTextExtractor(reader)
            return (1..reader.numberOfPages).map { extractor.getTextFromPage(it) }
        }
    }
}
