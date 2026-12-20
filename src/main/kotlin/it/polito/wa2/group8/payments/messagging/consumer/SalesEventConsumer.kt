package it.polito.wa2.group8.payments.messagging.consumer

import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.messagging.dto.PaymentRequestEventDTO
import it.polito.wa2.group8.payments.messagging.dto.RabbitEventDTO
import it.polito.wa2.group8.payments.messagging.dto.UnknownEventDTO
import it.polito.wa2.group8.payments.messagging.contstant.RabbitQueues
import org.slf4j.LoggerFactory
import org.springframework.amqp.AmqpRejectAndDontRequeueException
import org.springframework.amqp.rabbit.annotation.RabbitListener
import tools.jackson.core.JacksonException

class SalesEventConsumer {
    private val logger = LoggerFactory.getLogger(SalesEventConsumer::class.java)

    @RabbitListener(queues = [RabbitQueues.PAYMENTS_EVENTS_QUEUE])
    fun consume(rabbitEventDTO: RabbitEventDTO) =
        CorrelationId.with(CorrelationId.orNew(rabbitEventDTO.correlationId)) { handle(rabbitEventDTO) }

    private fun handle(rabbitEventDTO: RabbitEventDTO) {
        try {
            when (rabbitEventDTO) {
                is PaymentRequestEventDTO ->{}
                is UnknownEventDTO -> logger.warn(
                    "Event ignored, type='{}', eventId={}",
                    rabbitEventDTO.type.ifBlank { "<missing>" },
                    rabbitEventDTO.eventId,
                )
            }
        } catch (ex: Exception) {
            when (ex) {
                is IllegalArgumentException -> {
                    logger.error("Non-retryable error consuming eventId={}: {}", rabbitEventDTO.eventId, ex.message, ex)
                    ex.message?.let { throw AmqpRejectAndDontRequeueException(it, ex) }
                }
                is JacksonException -> {
                    logger.error("Error serializing object", ex)
                }
                else -> throw ex
            }
        }
    }
}