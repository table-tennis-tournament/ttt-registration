package com.tt.tournament.xmlimport.infrastructure.database

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDateTime

private const val SELECT_TYPE =
    "SELECT Type_ID, Type_Name, Type_StartGebuehr, Type_Active, Type_Kind, Type_StartTime FROM type"

@Repository
class TypeRepository(val jdbcClient: JdbcClient) {

    fun findByName(typeName: String): TypeEntity? {
        return jdbcClient.sql("$SELECT_TYPE WHERE Type_Name = :typeName AND Type_Active = 1")
            .param("typeName", typeName)
            .query { rs, _ -> mapToType(rs) }
            .optional()
            .orElse(null)
    }

    fun findAll(): List<TypeEntity> {
        return jdbcClient.sql("$SELECT_TYPE WHERE Type_Active = 1")
            .query { rs, _ -> mapToType(rs) }
            .list()
    }

    fun create(
        typeName: String,
        startGebuehr: Double = 0.0,
        kind: TypeKind? = null,
        startTime: LocalDateTime? = null
    ): Int {
        val sql = """
            INSERT INTO type (Type_Name, Type_StartGebuehr, Type_Active, Type_Kind, Type_StartTime)
            VALUES (:typeName, :startGebuehr, 1, :kind, :startTime)
        """
        jdbcClient.sql(sql)
            .param("typeName", typeName)
            .param("startGebuehr", startGebuehr)
            .param("kind", kind?.dbValue)
            .param("startTime", startTime)
            .update()

        // Get the last inserted ID
        val idSql = "SELECT LAST_INSERT_ID() as id"
        return jdbcClient.sql(idSql)
            .query { rs, _ -> rs.getInt("id") }
            .single()
    }

    /**
     * Sets kind, fee and start time where the type has none yet (a fee of 0 counts as none).
     * Values entered by hand are kept.
     */
    fun fillMissingDetails(typeId: Int, kind: TypeKind?, startGebuehr: Double, startTime: LocalDateTime?) {
        val sql = """
            UPDATE type SET
                Type_Kind = COALESCE(Type_Kind, :kind),
                Type_StartGebuehr = CASE WHEN COALESCE(Type_StartGebuehr, 0) = 0 THEN :startGebuehr ELSE Type_StartGebuehr END,
                Type_StartTime = COALESCE(Type_StartTime, :startTime)
            WHERE Type_ID = :typeId
        """
        jdbcClient.sql(sql)
            .param("kind", kind?.dbValue)
            .param("startGebuehr", startGebuehr)
            .param("startTime", startTime)
            .param("typeId", typeId)
            .update()
    }

    private fun mapToType(rs: ResultSet): TypeEntity {
        val kind = rs.getInt("Type_Kind").takeUnless { rs.wasNull() }
        return TypeEntity(
            id = rs.getInt("Type_ID"),
            name = rs.getString("Type_Name"),
            startGebuehr = rs.getDouble("Type_StartGebuehr"),
            active = rs.getInt("Type_Active"),
            kind = TypeKind.entries.firstOrNull { it.dbValue == kind },
            startTime = rs.getTimestamp("Type_StartTime")?.toLocalDateTime()
        )
    }
}

data class TypeEntity(
    val id: Int,
    val name: String,
    val startGebuehr: Double,
    val active: Int,
    val kind: TypeKind? = null,
    val startTime: LocalDateTime? = null
)

/** Values of `type.Type_Kind`: the reports only print singles. */
enum class TypeKind(val dbValue: Int) {
    SINGLES(1),
    DOUBLES(2)
}
