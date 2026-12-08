package org.bazar.space.adapter.outbound.space.event

import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntity
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.shared.outbox.OutboxRepositoryAdapter
import org.bazar.space.adapter.outbound.shared.outbox.OutboxStatus
import org.bazar.space.adapter.outbound.userspace.event.SpaceMemberEventDto
import org.bazar.space.application.shared.port.out.EventPublisher
import org.bazar.space.domain.space.SpaceDomainEvent
import org.bazar.space.domain.userspace.SpaceMemberDomainEvent
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronizationManager
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@Service
class OutboxEventPublisher(
    private val outboxRepository: OutboxRepositoryAdapter,
    private val objectMapper: ObjectMapper
) : EventPublisher {

    override fun publishSpaceEvents(events: List<SpaceDomainEvent>) = insert(events.map { it.toOutbox() })

    override fun publishMemberEvents(events: List<SpaceMemberDomainEvent>) = insert(events.map { it.toOutbox() })

    private fun insert(outboxes: List<OutboxEntity>) {
        require(TransactionSynchronizationManager.isActualTransactionActive()) {
            "OutboxEventPublisher must be called within an active transaction"
        }
        if (outboxes.isNotEmpty()) outboxRepository.insertAll(outboxes)
    }

    private fun SpaceDomainEvent.toOutbox(): OutboxEntity = outbox(
        OutboxEntityType.SPACE,
        spaceId.toString(),
        when (this) {
            is SpaceDomainEvent.Created -> SpaceEventDto.Created(spaceId, updatedAt, createdByUserId, name, avatarUrl)
            is SpaceDomainEvent.Updated -> SpaceEventDto.Updated(spaceId, updatedAt, name, avatarUrl)
            is SpaceDomainEvent.Deleted -> SpaceEventDto.Deleted(spaceId, updatedAt)
        }
    )

    private fun SpaceMemberDomainEvent.toOutbox(): OutboxEntity = when (this) {
        is SpaceMemberDomainEvent.Added ->
            outbox(OutboxEntityType.SPACE_MEMBER, membershipKey(spaceId, userId), SpaceMemberEventDto.Added(spaceId, userId, updatedAt, addedByUserId))

        is SpaceMemberDomainEvent.Removed ->
            outbox(OutboxEntityType.SPACE_MEMBER, membershipKey(spaceId, userId), SpaceMemberEventDto.Removed(spaceId, userId, updatedAt, removedByUserId))
    }

    /** Key of `space.membership.events`: orders events per membership (space + user). */
    private fun membershipKey(spaceId: Long, userId: UUID) = "$spaceId:$userId"

    private fun outbox(entity: OutboxEntityType, entityId: String, payload: Any) = OutboxEntity(
        entity = entity,
        entityId = entityId,
        payload = objectMapper.writeValueAsString(payload),
        status = OutboxStatus.NEW
    )
}
