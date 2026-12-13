package com.tt.tournament.xmlimport.application

import com.tt.tournament.xmlimport.infrastructure.database.TypeEntity
import com.tt.tournament.xmlimport.infrastructure.database.TypeKind
import com.tt.tournament.xmlimport.infrastructure.database.TypeRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

@Service
class CompetitionMatcherService(private val typeRepository: TypeRepository) {

    private val logger = LoggerFactory.getLogger(CompetitionMatcherService::class.java)

    /**
     * Build competition name from XML data following tournament naming convention.
     * Example: "Jugend 19 B Einzel" or "Senioren 40 Einzel"
     */
    fun buildCompetitionName(competition: CompetitionDto): String {
        val ageGroup = competition.ageGroup.trim()
        val type = competition.type.trim()
        val ttrRemarks = competition.ttrRemarks?.trim() ?: ""

        return if (ttrRemarks.isNotBlank()) {
            "$ageGroup $ttrRemarks $type"
        } else {
            "$ageGroup $type"
        }
    }

    /**
     * Match competition to existing type by name, or create new type if not found.
     * Returns TypeEntity (either found or newly created).
     */
    fun matchOrCreateCompetitionType(competition: CompetitionDto): TypeEntity {
        val competitionName = buildCompetitionName(competition)
        val kind = kindOf(competition)
        val entryFee = competition.entryFee.trim().toDoubleOrNull() ?: 0.0
        val startTime = startTimeOf(competition)
        val existingType = typeRepository.findByName(competitionName)

        if (existingType != null) {
            logger.debug("Matched competition '$competitionName' to existing Type_ID: ${existingType.id}")
            // Types created by older imports lack kind, fee and start time, which the reports need
            typeRepository.fillMissingDetails(existingType.id, kind, entryFee, startTime)
            return typeRepository.findByName(competitionName) ?: existingType
        }

        // Create new type if no match found
        logger.info("No matching type found for competition: $competitionName - creating new type")
        typeRepository.create(competitionName, entryFee, kind, startTime)

        // Fetch the newly created type
        val newType = typeRepository.findByName(competitionName)
            ?: throw IllegalStateException("Failed to create or retrieve type: $competitionName")

        logger.info("Created new Type_ID: ${newType.id} for competition: $competitionName")
        return newType
    }

    private fun kindOf(competition: CompetitionDto): TypeKind? = when (competition.type.trim()) {
        "Einzel" -> TypeKind.SINGLES
        "Doppel" -> TypeKind.DOUBLES
        else -> null
    }

    /** click-tt writes start dates as "2027-01-02 09:30". */
    private fun startTimeOf(competition: CompetitionDto): LocalDateTime? = try {
        LocalDateTime.parse(competition.startDate.trim(), CLICK_TT_START_DATE)
    } catch (e: DateTimeParseException) {
        logger.warn("Unreadable start date '${competition.startDate}' for competition ${buildCompetitionName(competition)}")
        null
    }

    private companion object {
        val CLICK_TT_START_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    }

}
