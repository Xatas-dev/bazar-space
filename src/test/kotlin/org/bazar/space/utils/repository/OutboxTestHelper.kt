package org.bazar.space.utils.repository

import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntity
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.space.event.SpaceEventDto
import org.bazar.space.adapter.outbound.userspace.event.SpaceMemberEventDto
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

@Component
class OutboxTestHelper(
    private val jdbcTestHelper: JdbcTestHelper,
    private val objectMapper: ObjectMapper
) {
    fun findAll(): List<OutboxEntity> = jdbcTestHelper.findAll<OutboxEntity>("outbox").sortedBy { it.id }

    fun findAllByEntity(entity: OutboxEntityType): List<OutboxEntity> = findAll().filter { it.entity == entity }

    fun findSpaceEvents(): List<SpaceEventDto> =
        findAllByEntity(OutboxEntityType.SPACE).map { objectMapper.readValue(it.payload, SpaceEventDto::class.java) }

    fun findMemberEvents(): List<SpaceMemberEventDto> =
        findAllByEntity(OutboxEntityType.SPACE_MEMBER).map { objectMapper.readValue(it.payload, SpaceMemberEventDto::class.java) }

    /** `SPACE` outbox rows as (Kafka key, event), in insertion order. */
    fun findSpaceOutboxEvents(): List<Pair<String, SpaceEventDto>> =
        findAllByEntity(OutboxEntityType.SPACE).map { it.entityId to objectMapper.readValue(it.payload, SpaceEventDto::class.java) }

    /** `SPACE_MEMBER` outbox rows as (Kafka key, event), in insertion order. */
    fun findMemberOutboxEvents(): List<Pair<String, SpaceMemberEventDto>> =
        findAllByEntity(OutboxEntityType.SPACE_MEMBER).map { it.entityId to objectMapper.readValue(it.payload, SpaceMemberEventDto::class.java) }
}
