package org.bazar.space.domain.space

import java.time.Instant

sealed interface SpaceDomainEvent {
    val spaceId: Long

    /** The space's `updatedAt` after the change: last change to its public state (name or avatar). */
    val updatedAt: Instant

    /** Full current public state; consumers upsert. Also published on creation. */
    data class Updated(
        override val spaceId: Long,
        override val updatedAt: Instant,
        val name: String,
        val avatarUrl: String?
    ) : SpaceDomainEvent

    data class Deleted(override val spaceId: Long, override val updatedAt: Instant) : SpaceDomainEvent
}
