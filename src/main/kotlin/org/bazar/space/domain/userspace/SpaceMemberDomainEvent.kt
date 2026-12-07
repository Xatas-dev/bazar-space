package org.bazar.space.domain.userspace

import java.time.Instant
import java.util.UUID

sealed interface SpaceMemberDomainEvent {
    val spaceId: Long
    val userId: UUID
    val updatedAt: Instant

    data class Added(
        override val spaceId: Long,
        override val userId: UUID,
        override val updatedAt: Instant,
        val addedByUserId: UUID
    ) : SpaceMemberDomainEvent

    data class Removed(
        override val spaceId: Long,
        override val userId: UUID,
        override val updatedAt: Instant,
        val removedByUserId: UUID
    ) : SpaceMemberDomainEvent
}
