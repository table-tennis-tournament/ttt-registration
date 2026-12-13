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
    fun `Given a discipline with 9 players when the player lists are generated then numbered blank rows fill its page`() {
        // given - Senioren 40 Einzel has 9 players
        importSaturdayAndSunday()

        // when
        val pdf = reportService.generatePlayerListsBytes()

        // then - rows 10 to 25 are blank but numbered, and the page is full
        val page = pagesOf(pdf).single { it.contains("Senioren 40 Einzel") }
        assertThat(rowNumbersOn(page)).isEqualTo((1..25).toList())
    }

    @Test
    fun `Given 15 players when the player lists are generated then the 10 blank rows still fit on one page`() {
        // given
        keepOnlyEnrollmentsOfDamenA(15)

        // when
        val pages = pagesOf(reportService.generatePlayerListsBytes())

        // then
        assertThat(pages).hasSize(1)
        assertThat(rowNumbersOn(pages[0])).isEqualTo((1..25).toList())
    }

    @Test
    fun `Given 16 players when the player lists are generated then the list continues on a full second page`() {
        // given - 16 players + 10 blank rows do not fit on the first page
        keepOnlyEnrollmentsOfDamenA(16)

        // when
        val pages = pagesOf(reportService.generatePlayerListsBytes())

        // then - the second page repeats the headers and is filled to the bottom
        assertThat(pages).hasSize(2)
        assertThat(rowNumbersOn(pages[0])).isEqualTo((1..25).toList())
        assertThat(pages[1].trimStart()).startsWith("Nr.")
        assertThat(rowNumbersOn(pages[1])).isEqualTo((26..52).toList())
    }

    @Test
    fun `Given disciplines with up to 87 players when the player lists are generated then every page is filled to the bottom`() {
        // given - the bundled test data: lists of 2 to 4 pages

        // when
        val pages = pagesOf(reportService.generatePlayerListsBytes())

        // then - 25 rows under the discipline name, 27 on each following page, never an empty page
        assertThat(pages).noneMatch { it.isBlank() }
        assertThat(pages.filter { !it.trimStart().startsWith("Nr.") }).isNotEmpty.allSatisfy {
            assertThat(rowNumbersOn(it)).hasSize(25)
        }
        assertThat(pages.filter { it.trimStart().startsWith("Nr.") }).isNotEmpty.allSatisfy {
            assertThat(rowNumbersOn(it)).hasSize(27)
        }
    }

    @Test
    fun `Given a club name too long for its column when the player lists are generated then the page layout is kept`() {
        // given
        keepOnlyEnrollmentsOfDamenA(15)
        jdbcClient.sql(
            "UPDATE club SET Club_Name = :name WHERE Club_ID IN " +
                "(SELECT P.Play_Club_ID FROM player P, typeperplayer tp WHERE tp.typl_play_id = P.Play_ID)"
        ).param("name", "Turn- und Sportgemeinschaft Tischtennisabteilung Albgau Ettlingen-Bruchhausen 1898 e.V.").update()

        // when
        val pages = pagesOf(reportService.generatePlayerListsBytes())

        // then
        assertThat(pages).hasSize(1)
        assertThat(rowNumbersOn(pages[0])).isEqualTo((1..25).toList())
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

    /** Leaves exactly [count] enrollments, all in the test data's "Damen A" singles (Type_ID 5). */
    private fun keepOnlyEnrollmentsOfDamenA(count: Int) {
        jdbcClient.sql("DELETE FROM typeperplayer WHERE typl_type_id <> 5").update()
        val ids = jdbcClient.sql("SELECT typl_id FROM typeperplayer ORDER BY typl_id").query(Int::class.java).list()
        assertThat(ids).describedAs("Damen A enrollments in the test data").hasSizeGreaterThanOrEqualTo(count)
        ids.drop(count).forEach { jdbcClient.sql("DELETE FROM typeperplayer WHERE typl_id = :id").param("id", it).update() }
    }

    /** The row numbers printed on a list page: the first word of each line, when it is a number. */
    private fun rowNumbersOn(page: String): List<Int> =
        page.lines().mapNotNull { it.trim().substringBefore(' ').toIntOrNull() }

    /** Fails unless [pdf] is a readable PDF; returns the text of each page. */
    private fun pagesOf(pdf: ByteArray): List<String> {
        assertThat(pdf).describedAs("PDF bytes").isNotEmpty()
        PdfReader(pdf).use { reader ->
            val extractor = PdfTextExtractor(reader)
            return (1..reader.numberOfPages).map { extractor.getTextFromPage(it) }
        }
    }
}
