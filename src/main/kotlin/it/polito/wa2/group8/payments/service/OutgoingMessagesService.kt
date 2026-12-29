package it.polito.wa2.group8.payments.service

import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.db.entity.OutgoingMessageEntity
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.domain.types.Amount
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.messagging.contstant.MessageTypes
import it.polito.wa2.group8.payments.messagging.dto.MoneyDTO
import it.polito.wa2.group8.payments.messagging.dto.PaymentSucceededDTO
import it.polito.wa2.group8.payments.messagging.dto.PaymentSucceededEventDTO
import it.polito.wa2.group8.payments.messagging.dto.PaymentTimeoutDTO
import it.polito.wa2.group8.payments.messagging.dto.PaymentTimeoutEventDTO
import it.polito.wa2.group8.payments.repository.OutgoingMessagesRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper
import java.time.OffsetDateTime
import java.util.UUID

data class PendingOutgoingMessage(
    val id: EntityId,
    val messageType: MessageTypes,
    val payloadJson: String,
    val correlationId: String? = null,
)

@Service
class OutgoingMessagesService(
    private val outgoingMessagesRepository: OutgoingMessagesRepository,
    private val objectMapper: ObjectMapper,
) {
    private val logger = LoggerFactory.getLogger(OutgoingMessagesService::class.java)

    fun recordPaymentSucceeded(
        payment: PaymentEntity,
        occurredAt: OffsetDateTime = OffsetDateTime.now(),
    ) {
        val event = PaymentSucceededEventDTO(
            eventId = UUID.randomUUID().toString(),
            occurredAt = occurredAt.toInstant().toString(),
            type = MessageTypes.PAYMENT_SUCCESS.wireValue,
            message = "Payment succeeded",
            payload = PaymentSucceededDTO(
                amount = MoneyDTO(
                    amount = Amount(payment.salesAmount).toDecimalString(payment.salesCurrency),
                    currency = payment.salesCurrency,
                ),
                orderId = payment.salesOrderId.toString(),
                paymentId = payment.id.toString(),
            ),
            correlationId = payment.correlationId ?: CorrelationId.current(),
        )

        try {
            val payloadJson = objectMapper.writeValueAsString(event)
            val outboxEntity = OutgoingMessageEntity(
                messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
                payload = payloadJson,
                createdAt = occurredAt,
                publishedAt = null,
            )
            outgoingMessagesRepository.save(outboxEntity)
        } catch (e: Exception) {
            logger.error("Failed to record outgoing PAYMENT_SUCCESS message for paymentId={}", payment.id, e)
            throw e
        }
    }

    fun recordPaymentTimeout(
        payment: PaymentEntity,
        occurredAt: OffsetDateTime = OffsetDateTime.now(),
    ) {
        val event = PaymentTimeoutEventDTO(
            eventId = UUID.randomUUID().toString(),
            occurredAt = occurredAt.toInstant().toString(),
            type = MessageTypes.PAYMENT_TIMEOUT.wireValue,
            message = "Payment checkout session expired",
            payload = PaymentTimeoutDTO(
                orderId = payment.salesOrderId.toString(),
                paymentId = payment.id.toString(),
            ),
            correlationId = payment.correlationId ?: CorrelationId.current(),
        )

        try {
            val payloadJson = objectMapper.writeValueAsString(event)
            val outboxEntity = OutgoingMessageEntity(
                messageType = MessageTypes.PAYMENT_TIMEOUT.wireValue,
                payload = payloadJson,
                createdAt = occurredAt,
                publishedAt = null,
            )
            outgoingMessagesRepository.save(outboxEntity)
        } catch (e: Exception) {
            logger.error("Failed to record outgoing PAYMENT_TIMEOUT message for paymentId={}", payment.id, e)
            throw e
        }
    }

    fun findPendingMessages(batchSize: Int = 100): List<PendingOutgoingMessage> {
        return outgoingMessagesRepository.findPendingBatchForUpdate(batchSize)
            .mapNotNull { entity ->
                val type = MessageTypes.from(entity.messageType)
                if (type == MessageTypes.UNKNOWN) {
                    logger.warn("Ignoring outgoing message with unknown type={} id={}", entity.messageType, entity.id)
                    return@mapNotNull null
                }
                val correlationId = runCatching {
                    objectMapper.readTree(entity.payload).get("correlationId")?.asString()
                }.getOrNull()
                PendingOutgoingMessage(
                    id = EntityId(entity.id),
                    messageType = type,
                    payloadJson = entity.payload,
                    correlationId = correlationId,
                )
            }
    }

    @Transactional
    fun markAsPublished(
        messageId: EntityId,
        publishedAt: OffsetDateTime = OffsetDateTime.now(),
    ) {
        val updated = outgoingMessagesRepository.markAsPublishedIfUnpublished(messageId.value, publishedAt)
        if (updated == 0) {
            throw IllegalStateException("Outgoing message not found or already published for id=${messageId.value}")
        }
    }
}
