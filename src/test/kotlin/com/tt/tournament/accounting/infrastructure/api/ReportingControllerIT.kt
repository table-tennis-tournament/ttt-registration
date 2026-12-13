package com.tt.tournament.accounting.infrastructure.api

import com.tt.tournament.infrastructure.db.MariaDBTestDatabase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.TestRestTemplate
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
import org.springframework.boot.resttestclient.getForEntity
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.collections.take
import kotlin.collections.toByteArray

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Runs the production migrations plus test data against real MariaDB
    properties = ["spring.flyway.locations=classpath:db/migration,classpath:db/testdata"]
)
@AutoConfigureTestRestTemplate
@Testcontainers
@Import(MariaDBTestDatabase::class)
class ReportingControllerIT(
    @param:Autowired val restTemplate: TestRestTemplate
) {

    private val authenticatedClient = restTemplate.withBasicAuth("admin", "password")

    @Test
    fun `Given sunday disciplines in MariaDB when the sunday report is requested then a PDF is returned`() {
        // given - all disciplines in the test data start on Sunday, 2019-01-06

        // when
        val entity = authenticatedClient.getForEntity<String>("/sunday-report")

        // then
        assertThat(entity.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(entity.body).startsWith("%PDF-")
    }

    @Test
    fun `Given no saturday disciplines in MariaDB when the saturday report is requested then a PDF is still returned`() {
        // given - the test data has no discipline starting on a Saturday

        // when
        val entity = authenticatedClient.getForEntity<String>("/saturday-report")

        // then - a "Keine Anmeldungen" page instead of an empty, unreadable download
        assertThat(entity.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(entity.body).startsWith("%PDF-")
    }

    @Test
    fun `should generate player lists successfully`() {
        val entity = authenticatedClient.getForEntity<String>("/player-lists")

        assertThat(entity.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(entity.body).isNotNull()
        assertThat(entity.body).isNotEmpty
        assertThat(entity.headers.contentType.toString()).contains("application/pdf")
        assertThat(entity.headers.contentDisposition.toString()).contains("attachment")
        assertThat(entity.headers.contentDisposition.toString()).contains("spielerliste.pdf")

        // verify PDF magic bytes
        val pdfMagicBytes = "%PDF-".toByteArray()
        val actualMagicBytes = entity.body!!.take(5).toByteArray()
        assertThat(actualMagicBytes).isEqualTo(pdfMagicBytes)
    }

    @Test
    fun `should generate double lists successfully`() {
        val entity = authenticatedClient.getForEntity<String>("/double-lists")

        assertThat(entity.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(entity.body).isNotNull()
        assertThat(entity.body).isNotEmpty
        assertThat(entity.headers.contentType.toString()).contains("application/pdf")
        assertThat(entity.headers.contentDisposition.toString()).contains("attachment")
        assertThat(entity.headers.contentDisposition.toString()).contains("doppellisten.pdf")

        // verify PDF magic bytes
        val pdfMagicBytes = "%PDF-".toByteArray()
        val actualMagicBytes = entity.body!!.take(5).toByteArray()
        assertThat(actualMagicBytes).isEqualTo(pdfMagicBytes)
    }
}
