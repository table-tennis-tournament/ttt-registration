package com.tt.tournament.infrastructure.security

import com.tt.tournament.infrastructure.db.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.util.UUID

class AdminUserInitializerTest {

    private val passwordEncoder = BCryptPasswordEncoder()
    private val jdbcClient = migratedEmptyDatabase()
    private val userRepository = UserRepository(jdbcClient)

    @Test
    fun `Given no users and admin password configured when application starts then admin user is created`() {
        // given
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, "s3cret-Passw0rd")

        // when
        initializer.run(DefaultApplicationArguments())

        // then
        val admin = userRepository.findByUsername("admin")
        assertThat(admin).isNotNull
        assertThat(admin!!.enabled).isTrue()
        assertThat(passwordEncoder.matches("s3cret-Passw0rd", admin.password)).isTrue()
        assertThat(admin.authorities.map { it.authority }).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN")
    }

    @Test
    fun `Given no users and admin password configured when application starts then password is not stored in plain text`() {
        // given
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, "s3cret-Passw0rd")

        // when
        initializer.run(DefaultApplicationArguments())

        // then
        assertThat(userRepository.findByUsername("admin")!!.password).isNotEqualTo("s3cret-Passw0rd")
    }

    @Test
    fun `Given existing user when application starts then existing users are left untouched`() {
        // given
        userRepository.createUser("admin", passwordEncoder.encode("old-password")!!, listOf("ROLE_USER"))
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, "new-password")

        // when
        initializer.run(DefaultApplicationArguments())

        // then
        val admin = userRepository.findByUsername("admin")!!
        assertThat(passwordEncoder.matches("old-password", admin.password)).isTrue()
        assertThat(admin.authorities.map { it.authority }).containsExactly("ROLE_USER")
        assertThat(userRepository.count()).isEqualTo(1)
    }

    @Test
    fun `Given existing user and no admin password when application starts then it starts normally`() {
        // given
        userRepository.createUser("admin", passwordEncoder.encode("old-password")!!, listOf("ROLE_USER"))
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, null)

        // when / then - no exception
        initializer.run(DefaultApplicationArguments())
        assertThat(userRepository.count()).isEqualTo(1)
    }

    @Test
    fun `Given no users and no admin password when application starts then startup fails with a clear message`() {
        // given
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, null)

        // when / then
        assertThatThrownBy { initializer.run(DefaultApplicationArguments()) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("ADMIN_PASSWORD")
        assertThat(userRepository.count()).isZero()
    }

    @Test
    fun `Given no users and blank admin password when application starts then startup fails`() {
        // given
        val initializer = AdminUserInitializer(userRepository, passwordEncoder, "   ")

        // when / then
        assertThatThrownBy { initializer.run(DefaultApplicationArguments()) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("ADMIN_PASSWORD")
        assertThat(userRepository.count()).isZero()
    }

    private fun migratedEmptyDatabase(): JdbcClient {
        val dataSource = DriverManagerDataSource("jdbc:h2:mem:${UUID.randomUUID()};DB_CLOSE_DELAY=-1;MODE=MYSQL")
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate()
        return JdbcClient.create(dataSource)
    }
}
