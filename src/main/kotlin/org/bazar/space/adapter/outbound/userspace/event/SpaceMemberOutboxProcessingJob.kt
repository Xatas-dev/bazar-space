package org.bazar.space.adapter.outbound.userspace.event

import org.bazar.space.adapter.outbound.shared.job.AbstractOutboxJob
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.shared.outbox.OutboxRepositoryAdapter
import org.bazar.space.adapter.outbound.space.kafka.KafkaSenderAdapter
import org.bazar.space.infrastructure.config.kafka.KafkaProperties
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** Sends `SPACE_MEMBER` outbox rows to `space.membership.events`, keyed by `spaceId:userId`, in `id` order. */
@Component
@ConditionalOnProperty(value = ["app.jobs.space-member-outbox.enabled"], havingValue = "true")
class SpaceMemberOutboxProcessingJob(
    outboxRepositoryAdapter: OutboxRepositoryAdapter,
    kafkaSenderAdapter: KafkaSenderAdapter,
    kafkaProperties: KafkaProperties,
) : AbstractOutboxJob(outboxRepositoryAdapter, kafkaSenderAdapter, kafkaProperties) {

    override val entityType = OutboxEntityType.SPACE_MEMBER
    override val producerConfig by lazy {
        kafkaProperties.producers["space-membership-events"]
            ?: throw IllegalStateException("No producer config found for space-membership-events")
    }

    @Scheduled(fixedDelay = 2000)
    fun run() = process()
}
