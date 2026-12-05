package com.tt.tournament.infrastructure.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.TestRestTemplate
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
import org.springframework.boot.resttestclient.getForEntity
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class GetHealthTest(
    @param:Autowired val restTemplate: TestRestTemplate
) {

    @Test
    fun `Given unauthenticated container healthcheck when get health then returns UP without login`() {
        // when
        val response = restTemplate.getForEntity<String>("/actuator/health")

        // then
        assertThat(response.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(response.body).contains("\"status\":\"UP\"")
    }

    @Test
    fun `Given unauthenticated user when get other actuator endpoints then access is denied`() {
        // when
        val response = restTemplate.getForEntity<String>("/actuator")

        // then - redirected to the login page instead of seeing actuator links
        assertThat(response.body).doesNotContain("_links")
        assertThat(response.body).contains("Login")
    }
}
