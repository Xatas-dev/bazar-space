package org.bazar.space.domain.joinrequest

import org.bazar.space.domain.shared.DateTimeHelper
import java.time.Instant
import java.util.UUID

data class SpaceJoinRequest(
    val id: Long? = null,
    val spaceId: Long,
    val userId: UUID,
    val createdAt: Instant = DateTimeHelper.now(),
    val updatedAt: Instant = DateTimeHelper.now()
) {

    companion object {
        fun create(spaceId: Long, userId: UUID): SpaceJoinRequest =
            SpaceJoinRequest(spaceId = spaceId, userId = userId)
    }
}
