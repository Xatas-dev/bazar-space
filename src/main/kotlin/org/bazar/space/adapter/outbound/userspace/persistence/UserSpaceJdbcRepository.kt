package org.bazar.space.adapter.outbound.userspace.persistence

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations
import org.springframework.stereotype.Repository
import java.sql.Timestamp

@Repository
class UserSpaceJdbcRepository(
    private val jdbcOperations: NamedParameterJdbcOperations,
    private val userSpaceRowMapper: UserSpaceRowMapper
) {

    companion object {
        private val INSERT_ALL_IGNORING_EXISTING = """
            insert into user_space (space_id, user_id, creator, created_at, updated_at)
            values :rows
            on conflict (space_id, user_id) do nothing
            returning id, space_id, user_id, creator, created_at, updated_at
        """.trimIndent()
    }

    fun insertAllIgnoringExisting(entities: Collection<UserSpaceEntity>): List<UserSpaceEntity> {
        if (entities.isEmpty()) return emptyList()
        val rows = entities.map {
            arrayOf<Any>(it.spaceId, it.userId, it.creator, Timestamp.from(it.createdAt), Timestamp.from(it.updatedAt))
        }
        val params = MapSqlParameterSource("rows", rows)

        return jdbcOperations.query(INSERT_ALL_IGNORING_EXISTING, params, userSpaceRowMapper)
    }
}
