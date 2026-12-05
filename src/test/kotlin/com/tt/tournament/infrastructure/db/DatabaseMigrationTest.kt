package com.tt.tournament.infrastructure.db

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.util.UUID
import javax.sql.DataSource

class DatabaseMigrationTest {

    private val expectedTables = listOf(
        "bezirkekreise", "cashjournal", "club", "doubles", "grouprounds", "groupschedule", "handicap",
        "kind", "lastchange", "masterdataplayer", "matches", "matchtable", "matchtype", "platzierungen",
        "player", "playerpergroup", "playerpermatch", "playerperteam", "playgroups", "playsystem",
        "play_evolutions", "schedule", "settings", "tables", "team", "teamsystem", "teamsystemmatches",
        "tournament", "type", "typeperplayer", "users", "authorities"
    )

    @Test
    fun `Given empty database when migrating then initial schema with all tables is created`() {
        // given
        val dataSource = freshDatabase()

        // when
        val result = flyway(dataSource).migrate()

        // then
        assertThat(result.success).isTrue()
        assertThat(result.targetSchemaVersion).isEqualTo("1")
        assertThat(tableNames(dataSource)).containsAll(expectedTables)
    }

    @Test
    fun `Given empty database when migrating then no users exist so the admin must be created at startup`() {
        // given
        val dataSource = freshDatabase()

        // when
        flyway(dataSource).migrate()

        // then
        val userCount = JdbcClient.create(dataSource).sql("SELECT COUNT(*) FROM users").query(Int::class.java).single()
        assertThat(userCount).isZero()
    }

    @Test
    fun `Given migrated database when migrating again then nothing is applied twice`() {
        // given
        val dataSource = freshDatabase()
        flyway(dataSource).migrate()

        // when
        val secondRun = flyway(dataSource).migrate()

        // then
        assertThat(secondRun.migrationsExecuted).isZero()
    }

    @Test
    fun `Given database with existing tables but no migration history when migrating then it fails without touching data`() {
        // given - a database created by hand, e.g. an old tournament database
        val dataSource = freshDatabase()
        JdbcClient.create(dataSource).sql("CREATE TABLE legacy_table (id INT)").update()

        // when / then
        assertThatThrownBy { flyway(dataSource).migrate() }
            .isInstanceOf(FlywayException::class.java)
            .hasMessageContaining("non-empty schema")
        assertThat(tableNames(dataSource)).containsExactly("legacy_table")
    }

    private fun freshDatabase(): DataSource =
        DriverManagerDataSource("jdbc:h2:mem:${UUID.randomUUID()};DB_CLOSE_DELAY=-1;MODE=MYSQL")

    private fun flyway(dataSource: DataSource): Flyway =
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()

    private fun tableNames(dataSource: DataSource): List<String> =
        JdbcClient.create(dataSource)
            .sql("SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC'")
            .query(String::class.java)
            .list()
            .filterNotNull()
}
