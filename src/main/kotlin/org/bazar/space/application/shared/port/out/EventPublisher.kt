package org.bazar.space.application.shared.port.out

import org.bazar.space.domain.space.SpaceDomainEvent
import org.bazar.space.domain.userspace.SpaceMemberDomainEvent

/** Must be called inside an active transaction: events are written to the outbox together with the data change. */
interface EventPublisher {
    fun publish(event: SpaceDomainEvent) = publishSpaceEvents(listOf(event))

    fun publish(event: SpaceMemberDomainEvent) = publishMemberEvents(listOf(event))

    fun publishSpaceEvents(events: List<SpaceDomainEvent>)

    fun publishMemberEvents(events: List<SpaceMemberDomainEvent>)
}
