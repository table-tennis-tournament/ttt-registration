package com.tt.tournament.xmlimport.application

import com.tt.tournament.xmlimport.infrastructure.database.TypeKind
import com.tt.tournament.xmlimport.infrastructure.database.TypeRepository
import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CompetitionMatcherServiceTest {

    @Autowired
    private lateinit var competitionMatcherService: CompetitionMatcherService

    @Autowired
    private lateinit var typeRepository: TypeRepository

    @Test
    fun `Given competition with age group and type when building name then format correctly`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Senioren 40",
            type = "Einzel",
            ttrRemarks = " "
        )

        // when
        val name = competitionMatcherService.buildCompetitionName(competition)

        // then
        Assertions.assertThat(name).isEqualTo("Senioren 40 Einzel")
    }

    @Test
    fun `Given competition with TTR remarks when building name then include remarks`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Jugend 19",
            type = "Einzel",
            ttrRemarks = "B"
        )

        // when
        val name = competitionMatcherService.buildCompetitionName(competition)

        // then
        Assertions.assertThat(name).isEqualTo("Jugend 19 B Einzel")
    }

    @Test
    fun `Given competition with empty TTR remarks when building name then exclude remarks`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Mädchen 19",
            type = "Doppel",
            ttrRemarks = null
        )

        // when
        val name = competitionMatcherService.buildCompetitionName(competition)

        // then
        Assertions.assertThat(name).isEqualTo("Mädchen 19 Doppel")
    }


    @Test
    fun `Given existing competition when matching or creating then return existing type`() {
        // given - create a type first
        val uniqueTimestamp = System.currentTimeMillis()
        val typeName = "Existing Type $uniqueTimestamp"
        val existingTypeId = typeRepository.create(typeName, 5.0)

        val competition = CompetitionDto(
            ageGroup = "Existing Type",
            type = "$uniqueTimestamp",
            ttrRemarks = null
        )

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result).isNotNull
        Assertions.assertThat(result.id).isEqualTo(existingTypeId)
        Assertions.assertThat(result.name).isEqualTo(typeName)
        Assertions.assertThat(result.startGebuehr).isEqualTo(5.0)
    }

    @Test
    fun `Given non-existent competition when matching or creating then create new type`() {
        // given
        val uniqueTimestamp = System.currentTimeMillis()
        val competition = CompetitionDto(
            ageGroup = "New Competition",
            type = "Test $uniqueTimestamp",
            ttrRemarks = null
        )
        val expectedName = "New Competition Test $uniqueTimestamp"

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result).isNotNull
        Assertions.assertThat(result.name).isEqualTo(expectedName)
        Assertions.assertThat(result.startGebuehr).isEqualTo(0.0)
        Assertions.assertThat(result.active).isEqualTo(1)
        Assertions.assertThat(result.id).isGreaterThan(0)

        // Verify type was actually created in database
        val createdType = typeRepository.findByName(expectedName)
        Assertions.assertThat(createdType).isNotNull
        Assertions.assertThat(createdType?.id).isEqualTo(result.id)
    }

    @Test
    fun `Given a new singles competition when matching or creating then the type gets kind, fee and start time from click-tt`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Senioren 60 ${System.currentTimeMillis()}",
            type = "Einzel",
            entryFee = "13.0",
            startDate = "2027-01-02 11:30"
        )

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result.kind).isEqualTo(TypeKind.SINGLES)
        Assertions.assertThat(result.startGebuehr).isEqualTo(13.0)
        Assertions.assertThat(result.startTime).isEqualTo(LocalDateTime.of(2027, 1, 2, 11, 30))
    }

    @Test
    fun `Given a new doubles competition when matching or creating then the type is stored as doubles`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Senioren 60 ${System.currentTimeMillis()}",
            type = "Doppel",
            entryFee = "0.0",
            startDate = "2027-01-02 11:30"
        )

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result.kind).isEqualTo(TypeKind.DOUBLES)
    }

    @Test
    fun `Given a type imported without kind, fee and start time when the competition is imported again then the missing values are filled in`() {
        // given - a type as v1.0.0 created it
        val ageGroup = "Senioren 70 ${System.currentTimeMillis()}"
        typeRepository.create("$ageGroup Einzel", 0.0)
        val competition = CompetitionDto(ageGroup = ageGroup, type = "Einzel", entryFee = "13.0", startDate = "2027-01-03 09:30")

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result.kind).isEqualTo(TypeKind.SINGLES)
        Assertions.assertThat(result.startGebuehr).isEqualTo(13.0)
        Assertions.assertThat(result.startTime).isEqualTo(LocalDateTime.of(2027, 1, 3, 9, 30))
    }

    @Test
    fun `Given a type with its own fee when the competition is imported again then the fee is kept`() {
        // given
        val ageGroup = "Senioren 75 ${System.currentTimeMillis()}"
        typeRepository.create("$ageGroup Einzel", 15.0)
        val competition = CompetitionDto(ageGroup = ageGroup, type = "Einzel", entryFee = "13.0", startDate = "2027-01-03 09:30")

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result.startGebuehr).isEqualTo(15.0)
    }

    @Test
    fun `Given a competition with an unreadable start date and unknown type when creating then the type is still created`() {
        // given
        val competition = CompetitionDto(
            ageGroup = "Sonderwertung ${System.currentTimeMillis()}",
            type = "Mannschaft",
            entryFee = "kostenlos",
            startDate = "irgendwann"
        )

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result.id).isGreaterThan(0)
        Assertions.assertThat(result.kind).isNull()
        Assertions.assertThat(result.startTime).isNull()
        Assertions.assertThat(result.startGebuehr).isEqualTo(0.0)
    }

    @Test
    fun `Given competition with TTR remarks when creating then include remarks in type name`() {
        // given
        val uniqueTimestamp = System.currentTimeMillis()
        val competition = CompetitionDto(
            ageGroup = "Jugend 15",
            type = "Einzel $uniqueTimestamp",
            ttrRemarks = "A"
        )
        val expectedName = "Jugend 15 A Einzel $uniqueTimestamp"

        // when
        val result = competitionMatcherService.matchOrCreateCompetitionType(competition)

        // then
        Assertions.assertThat(result).isNotNull
        Assertions.assertThat(result.name).isEqualTo(expectedName)

        // Verify correct name format in database
        val createdType = typeRepository.findByName(expectedName)
        Assertions.assertThat(createdType).isNotNull
    }
}