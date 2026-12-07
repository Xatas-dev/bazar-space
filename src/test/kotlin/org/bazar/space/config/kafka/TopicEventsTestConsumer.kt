package org.bazar.space.config.kafka

import org.bazar.space.infrastructure.config.kafka.KafkaProperties
import org.bazar.space.infrastructure.config.kafka.KafkaTestConsumer
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Reads the topic of producer [producerKey] and deserializes values into [type], in received order. */
class TopicEventsTestConsumer<T : Any>(
    kafkaProperties: KafkaProperties,
    producerKey: String,
    private val type: Class<T>,
    private val objectMapper: ObjectMapper
) : AutoCloseable {

    private val consumer = KafkaTestConsumer(kafkaProperties.producers.getValue(producerKey).name, JsonNode::class.java)

    /** Events with message key [key], in received order. */
    fun events(key: String): List<T> =
        consumer.poll()
            .filter { it.key() == key }
            .map { objectMapper.treeToValue(it.value(), type) }

    override fun close() = consumer.close()

    companion object {
        inline fun <reified T : Any> of(kafkaProperties: KafkaProperties, producerKey: String, objectMapper: ObjectMapper) =
            TopicEventsTestConsumer(kafkaProperties, producerKey, T::class.java, objectMapper)
    }
}
