package org.bazar.space.adapter.outbound.userspace.event

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.awaitility.kotlin.withPollInterval
import org.bazar.space.BaseIntegrationTest
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntity
import org.bazar.space.adapter.outbound.shared.outbox.OutboxEntityType
import org.bazar.space.adapter.outbound.shared.outbox.OutboxRepositoryAdapter
import org.bazar.space.adapter.outbound.shared.outbox.OutboxStatus
import org.bazar.space.adapter.outbound.space.kafka.KafkaSenderAdapter
import org.bazar.space.adapter.outbound.space.kafka.KafkaSendingException
import org.bazar.space.config.kafka.TopicEventsTestConsumer
import org.bazar.space.infrastructure.config.kafka.KafkaProperties
import org.bazar.space.infrastructure.config.kafka.ProducerProperties
import org.bazar.space.utils.repository.OutboxTestHelper
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import tools.jackson.databind.ObjectMapper
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.random.Random

@TestPropertySource(properties = ["app.jobs.space-outbox.enabled=false", "app.jobs.space-member-outbox.enabled=false"])
class SpaceMemberOutboxProcessingJobTest : BaseIntegrationTest() {

    @Autowired
    lateinit var outboxRepositoryAdapter: OutboxRepositoryAdapter

    @Autowired
    lateinit var kafkaSenderAdapter: KafkaSenderAdapter

    @Autowired
    lateinit var kafkaProperties: KafkaProperties

    @Autowired
    lateinit var outboxTestHelper: OutboxTestHelper

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Test
    @DisplayName("process should send SPACE_MEMBER outboxes to space.membership.events keyed by spaceId:userId in the order they were written")
    fun process_shouldSendMembershipEventsInOrderAndMarkDone() {
        //given
        val spaceId = randomSpaceId()
        val userId = UUID.randomUUID()
        val key = "$spaceId:$userId"
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val actorId = UUID.randomUUID()
        val events = listOf(
            SpaceMemberEventDto.Added(spaceId, userId, now, actorId),
            SpaceMemberEventDto.Removed(spaceId, userId, now.plusMillis(1), actorId),
            SpaceMemberEventDto.Added(spaceId, userId, now.plusMillis(2), actorId),
        )
        insert(events.map { outbox(OutboxEntityType.SPACE_MEMBER, key, it) })

        TopicEventsTestConsumer.of<SpaceMemberEventDto>(kafkaProperties, PRODUCER, objectMapper).use { consumer ->
            //when
            job().process()

            //then
            await atMost Duration.ofSeconds(30) withPollInterval Duration.ofSeconds(1) untilAsserted {
                assertThat(consumer.events(key)).containsExactlyElementsOf(events)
            }
        }
        assertThat(outboxTestHelper.findAll())
            .hasSize(3)
            .allSatisfy {
                assertThat(it.status).isEqualTo(OutboxStatus.DONE)
                assertThat(it.updatedAt).isAfter(it.createdAt)
            }
    }

    @Test
    @DisplayName("process should not touch SPACE outboxes and SPACE_MEMBER outboxes that are not NEW")
    fun process_shouldIgnoreOtherEntitiesAndNotNewOutboxes() {
        //given
        val key = randomKey()
        insert(
            listOf(
                outbox(OutboxEntityType.SPACE, key, "{}"),
                outbox(OutboxEntityType.SPACE_MEMBER, key, "{}", OutboxStatus.DONE),
                outbox(OutboxEntityType.SPACE_MEMBER, key, "{}", OutboxStatus.ERROR),
            )
        )

        //when
        job().process()

        //then
        assertThat(outboxTestHelper.findAll())
            .extracting<Pair<OutboxEntityType, OutboxStatus>> { it.entity to it.status }
            .containsExactlyInAnyOrder(
                OutboxEntityType.SPACE to OutboxStatus.NEW,
                OutboxEntityType.SPACE_MEMBER to OutboxStatus.DONE,
                OutboxEntityType.SPACE_MEMBER to OutboxStatus.ERROR,
            )
    }

    @Test
    @DisplayName("process should mark outbox ERROR when sending to kafka fails")
    fun process_whenSendFails_shouldMarkError() {
        //given
        insert(listOf(outbox(OutboxEntityType.SPACE_MEMBER, randomKey(), "{}")))
        val failingSender = mock<KafkaSenderAdapter> {
            on { send(any(), any(), any(), any()) } doReturn
                CompletableFuture.failedFuture(KafkaSendingException("space.membership.events", "{}"))
        }

        //when
        job(sender = failingSender).process()

        //then
        assertThat(outboxTestHelper.findAll().single().status).isEqualTo(OutboxStatus.ERROR)
    }

    @Test
    @DisplayName("process should leave outboxes NEW when space-membership-events producer is disabled")
    fun process_whenProducerDisabled_shouldSkip() {
        //given
        insert(listOf(outbox(OutboxEntityType.SPACE_MEMBER, randomKey(), "{}")))
        val topic = kafkaProperties.producers.getValue(PRODUCER).name
        val disabled = KafkaProperties(mapOf(PRODUCER to ProducerProperties(topic, enabled = false)))

        //when
        job(properties = disabled).process()

        //then
        assertThat(outboxTestHelper.findAll().single().status).isEqualTo(OutboxStatus.NEW)
    }

    private fun job(sender: KafkaSenderAdapter = kafkaSenderAdapter, properties: KafkaProperties = kafkaProperties) =
        SpaceMemberOutboxProcessingJob(outboxRepositoryAdapter, sender, properties)

    private fun insert(outboxes: List<OutboxEntity>) = outboxRepositoryAdapter.insertAll(outboxes)

    private fun outbox(entity: OutboxEntityType, entityId: String, payload: Any, status: OutboxStatus = OutboxStatus.NEW) = OutboxEntity(
        entity = entity,
        entityId = entityId,
        payload = payload as? String ?: objectMapper.writeValueAsString(payload),
        status = status
    )

    // high random ids so keys never collide with spaces of other tests on the shared topic
    private fun randomSpaceId() = Random.nextLong(1_000_000_000, Long.MAX_VALUE)

    private fun randomKey() = "${randomSpaceId()}:${UUID.randomUUID()}"

    private companion object {
        const val PRODUCER = "space-membership-events"
    }
}
