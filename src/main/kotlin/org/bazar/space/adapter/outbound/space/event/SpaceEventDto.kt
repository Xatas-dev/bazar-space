package org.bazar.space.adapter.outbound.space.event

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import java.time.Instant
import java.util.UUID

/** Payload of outbox entity `SPACE` (topic `space.events`, key spaceId). */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(SpaceEventDto.Created::class, name = "CREATE"),
    JsonSubTypes.Type(SpaceEventDto.Updated::class, name = "UPDATE"),
    JsonSubTypes.Type(SpaceEventDto.Deleted::class, name = "DELETE"),
)
sealed class SpaceEventDto {
    abstract val type: SpaceEventType
    abstract val spaceId: Long
    abstract val updatedAt: Instant

    data class Created(
        override val spaceId: Long,
        override val updatedAt: Instant,
        val createdByUserId: UUID,
        val name: String,
        // always written, as null when the space has no avatar
        @field:JsonInclude(JsonInclude.Include.ALWAYS)
        val avatarUrl: String?
    ) : SpaceEventDto() {
        override val type = SpaceEventType.CREATE
    }

    data class Updated(
        override val spaceId: Long,
        override val updatedAt: Instant,
        val name: String,
        @field:JsonInclude(JsonInclude.Include.ALWAYS)
        val avatarUrl: String?
    ) : SpaceEventDto() {
        override val type = SpaceEventType.UPDATE
    }

    data class Deleted(
        override val spaceId: Long,
        override val updatedAt: Instant
    ) : SpaceEventDto() {
        override val type = SpaceEventType.DELETE
    }
}

enum class SpaceEventType {
    CREATE,
    UPDATE,
    DELETE
}
