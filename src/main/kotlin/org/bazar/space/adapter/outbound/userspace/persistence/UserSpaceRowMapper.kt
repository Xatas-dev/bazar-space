package org.bazar.space.adapter.outbound.userspace.persistence

import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.util.*

@Component
class UserSpaceRowMapper : RowMapper<UserSpaceEntity> {

    override fun mapRow(rs: ResultSet, rowNum: Int): UserSpaceEntity =
        UserSpaceEntity(
            id = rs.getLong("id"),
            spaceId = rs.getLong("space_id"),
            userId = rs.getObject("user_id", UUID::class.java),
            creator = rs.getBoolean("creator"),
            createdAt = rs.getTimestamp("created_at").toInstant(),
            updatedAt = rs.getTimestamp("updated_at").toInstant()
        )
}
