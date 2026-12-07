package org.bazar.space.adapter.outbound.userspace.event

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import java.time.Instant
import java.util.UUID

/** Payload of outbox entity `SPACE_MEMBER` (topic `space.membership.events`, key `spaceId:userId`). */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(SpaceMemberEventDto.Added::class, name = "MEMBER_ADDED"),
    JsonSubTypes.Type(SpaceMemberEventDto.Removed::class, name = "MEMBER_REMOVED"),
)
sealed class SpaceMemberEventDto {
    abstract val type: SpaceMemberEventType
    abstract val spaceId: Long
    abstract val userId: UUID
    abstract val updatedAt: Instant

    data class Added(
        override val spaceId: Long,
        override val userId: UUID,
        override val updatedAt: Instant,
        val addedByUserId: UUID
    ) : SpaceMemberEventDto() {
        override val type = SpaceMemberEventType.MEMBER_ADDED
    }

    data class Removed(
        override val spaceId: Long,
        override val userId: UUID,
        override val updatedAt: Instant,
        val removedByUserId: UUID
    ) : SpaceMemberEventDto() {
        override val type = SpaceMemberEventType.MEMBER_REMOVED
    }
}

enum class SpaceMemberEventType {
    MEMBER_ADDED,
    MEMBER_REMOVED
}
