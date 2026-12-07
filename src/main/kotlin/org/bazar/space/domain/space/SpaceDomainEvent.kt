package org.bazar.space.domain.space

import java.time.Instant

sealed interface SpaceDomainEvent {
    val spaceId: Long
    val updatedAt: Instant

    data class Deleted(override val spaceId: Long, override val updatedAt: Instant) : SpaceDomainEvent
}
