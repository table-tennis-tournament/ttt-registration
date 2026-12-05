package com.tt.tournament.infrastructure.security

import com.tt.tournament.infrastructure.db.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Creates the first admin user on a fresh database, using the password from ADMIN_PASSWORD.
 * Does nothing once any user exists, so changing ADMIN_PASSWORD later has no effect.
 */
@Component
class AdminUserInitializer(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    @param:Value("\${application.admin.password:#{null}}") private val adminPassword: String?
) : ApplicationRunner {

    private val logger = LoggerFactory.getLogger(AdminUserInitializer::class.java)

    @Transactional
    override fun run(args: ApplicationArguments) {
        if (userRepository.count() > 0) {
            return
        }
        check(!adminPassword.isNullOrBlank()) {
            "No users exist yet. Set the ADMIN_PASSWORD environment variable to create the initial admin user."
        }
        userRepository.createUser(ADMIN_USERNAME, passwordEncoder.encode(adminPassword)!!, listOf("ROLE_USER", "ROLE_ADMIN"))
        logger.info("Created initial admin user '{}'", ADMIN_USERNAME)
    }

    companion object {
        const val ADMIN_USERNAME = "admin"
    }
}
