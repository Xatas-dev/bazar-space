package org.bazar.space.adapter.outbound.space.event

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import java.time.Instant

/** Payload of outbox entity `SPACE` (topic `space.events`). */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(SpaceEventDto.Deleted::class, name = "DELETE"),
)
sealed class SpaceEventDto {
    abstract val type: SpaceEventType
    abstract val spaceId: Long
    abstract val updatedAt: Instant

    data class Deleted(
        override val spaceId: Long,
        override val updatedAt: Instant
    ) : SpaceEventDto() {
        override val type = SpaceEventType.DELETE
    }
}

enum class SpaceEventType {
    DELETE
}
