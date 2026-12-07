package org.bazar.space.adapter.outbound.shared.outbox

/**
 * Values of `outbox.entity` (stored by [name]). Each entity is its own stream with its own topic,
 * drained by its own job in `id` order. Order is kept within one stream (per key) only, not across streams.
 */
enum class OutboxEntityType {
    /** Space events → topic `space.events`, keyed by spaceId. */
    SPACE,

    /** Space membership events → topic `space.membership.events`, keyed by `spaceId:userId`. */
    SPACE_MEMBER
}
