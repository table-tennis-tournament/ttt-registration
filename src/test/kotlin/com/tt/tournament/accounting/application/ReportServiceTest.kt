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

    @Test
    fun `Given the exports are imported when the doubles lists are generated then no page is blank`() {
        // given
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generateDoubleListsBytes()

        // then - Senioren 40 Einzel has 9 players: 24 rows on exactly one page
        val pages = pagesOf(pdf)
        assertThat(pages).noneMatch { it.isBlank() }
        assertThat(pages.filter { it.contains("Senioren 40 Einzel") }).hasSize(1)
    }

    @Test
    fun `Given a discipline with more than 48 players when the doubles lists are generated then its 48 rows continue on a second page with headers`() {
        // given - the bundled test data has disciplines with more than 48 singles players
        jdbcClient.sql("DELETE FROM typeperplayer WHERE typl_type_id <> 1").update()
        val players = jdbcClient.sql("SELECT COUNT(*) FROM typeperplayer").query(Int::class.java).single()
        assertThat(players).isBetween(49, 96)

        // when
        val pdf = reportService.generateDoubleListsBytes()

        // then
        val pages = pagesOf(pdf)
        assertThat(pages).hasSize(2).noneMatch { it.isBlank() }
        // the second page repeats the column headers and starts with a whole row 25
        assertThat(pages[1].trimStart()).startsWith("Nr.").contains("Spieler 1", "25", "48")
    }

    @Test
    fun `When the blank doubles list is generated then it is one page with the columns and no row numbers`() {
        // when
        val pdf = reportService.generateBlankDoubleListBytes()

        // then
        val page = pagesOf(pdf).single()
        assertThat(page).contains("Nr.", "Spieler 1", "Spieler 2")
        assertThat(page.replace("Spieler 1", "").replace("Spieler 2", "")).doesNotContainPattern("[0-9]")
    }

    @Test
    fun `Given nobody is registered when the blank doubles list is generated then it is still printed`() {
        // given
        jdbcClient.sql("DELETE FROM typeperplayer").update()

        // when
        val pdf = reportService.generateBlankDoubleListBytes()

        // then
        assertThat(pagesOf(pdf).single()).contains("Spieler 1").doesNotContain("Keine Anmeldungen")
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
