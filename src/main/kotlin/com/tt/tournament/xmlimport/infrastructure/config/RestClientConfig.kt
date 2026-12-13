package com.tt.tournament.xmlimport.infrastructure.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.web.client.RestClient

@Configuration
class RestClientConfig {

    @Bean
    fun restClient(): RestClient {
        return RestClient.builder()
            .defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
            .build()
    }

    companion object {
        /**
         * click-tt's bot protection answers 403 to Java HTTP clients and to custom user agents,
         * but serves the tournament export to curl. So the import identifies itself as curl.
         */
        const val USER_AGENT = "curl/8.11.1"
    }
}
