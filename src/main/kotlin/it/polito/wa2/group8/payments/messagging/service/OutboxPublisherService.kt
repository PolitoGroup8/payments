package it.polito.wa2.group8.payments.messagging.service

import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.messagging.contstant.MessageTypes
import it.polito.wa2.group8.payments.messagging.contstant.RabbitExchanges
import it.polito.wa2.group8.payments.messagging.contstant.RabbitRoutingKeys
import it.polito.wa2.group8.payments.messagging.sender.RabbitMessageSender
import it.polito.wa2.group8.payments.service.OutgoingMessagesService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate

@Service
class OutboxPublisherService(
    private val outgoingMessagesService: OutgoingMessagesService,
    private val rabbitMessageSender: RabbitMessageSender,
    private val transactionTemplate: TransactionTemplate,
) {
    private val logger = LoggerFactory.getLogger(OutboxPublisherService::class.java)

    @Scheduled(fixedDelayString = "\${app.outbox.poll-delay-ms:1000}")
    fun publishPendingMessages() {
        transactionTemplate.execute {
            val pendingMessages = outgoingMessagesService.findPendingMessages()
            for ((id, messageType, payloadJson, correlationId) in pendingMessages) {
                CorrelationId.with(correlationId) {
                    try {
                        when (messageType) {
                            MessageTypes.PAYMENT_SUCCESS -> publishMessage(
                                id = id,
                                messageType = messageType,
                                payloadJson = payloadJson,
                                exchange = RabbitExchanges.PAYMENTS_EVENTS_EXCHANGE,
                                routingKey = RabbitRoutingKeys.PAYMENT_SUCCEEDED_ROUTING_KEY,
                            )
                            MessageTypes.PAYMENT_FAILED -> {
                                logger.info(
                                    "PAYMENT_FAILED handling not implemented yet for outgoing message id={}",
                                    id,
                                )
                            }
                            MessageTypes.PAYMENT_TIMEOUT -> {
                                logger.info(
                                    "PAYMENT_TIMEOUT handling not implemented yet for outgoing message id={}",
                                    id,
                                )
                            }
                            else -> {
                                logger.warn(
                                    "Unsupported outgoing message type={} for id={}, skipping",
                                    messageType,
                                    id,
                                )
                            }
                        }
                    } catch (ex: Exception) {
                        logger.error(
                            "Failed to publish outgoing message id={} type={}. Will retry later.",
                            id,
                            messageType,
                            ex,
                        )
                    }
                }
            }
        }
    }

    private fun publishMessage(
        id: EntityId,
        messageType: MessageTypes,
        payloadJson: String,
        exchange: String,
        routingKey: String,
    ) {
        rabbitMessageSender.sendJson(
            exchange = exchange,
            routingKey = routingKey,
            messageId = id.value.toString(),
            messageType = messageType.wireValue,
            jsonPayload = payloadJson,
        )

        outgoingMessagesService.markAsPublished(id)
        logger.info("Published outgoing message id={} type={}", id, messageType)
    }
}
