package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import com.stripe.net.Webhook
import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.db.entity.IncomingMessageEntity
import it.polito.wa2.group8.payments.domain.types.StripeEventType
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate

@Service
class StripeWebhookProcessorService(
    private val incomingMessagesService: IncomingMessagesService,
    private val stripePaymentService: StripePaymentService,
    private val transactionTemplate: TransactionTemplate,
) {
    private val logger = LoggerFactory.getLogger(StripeWebhookProcessorService::class.java)

    @Scheduled(fixedDelayString = "\${app.inbox.poll-delay-ms:1000}")
    fun processPendingWebhooks() {
        val pendingMessages = incomingMessagesService.findUnprocessedMessages()
        for (message in pendingMessages) {
            try {
                processSingleMessage(message)
            } catch (ex: Exception) {
                logger.error(
                    "Failed to process incoming message id={} externalId={} type={}. Will retry later.",
                    message.id,
                    message.externalMessageId,
                    message.messageType,
                    ex,
                )
            }
        }
    }

    private fun processSingleMessage(message: IncomingMessageEntity) {
        CorrelationId.with(CorrelationId.current()) {
            logger.info(
                "Processing incoming webhook message id={} externalId={} type={}",
                message.id,
                message.externalMessageId,
                message.messageType,
            )
            transactionTemplate.execute {
                when (StripeEventType.fromEventName(message.messageType)) {
                    StripeEventType.CHECKOUT_SESSION_COMPLETED -> {
                        val session = deserializeSession(message)
                        stripePaymentService.handleCheckoutCompleted(session, message.payload)
                    }

                    StripeEventType.CHECKOUT_SESSION_EXPIRED -> {
                        val session = deserializeSession(message)
                        stripePaymentService.handleCheckoutExpired(session, message.payload)
                    }

                    null -> {
                        logger.info(
                            "Ignoring unsupported Stripe event type={} eventId={}",
                            message.messageType,
                            message.externalMessageId,
                        )
                    }
                }

                incomingMessagesService.markAsProcessed(message.id)
            }
            logger.info(
                "Processed incoming webhook message id={} externalId={} type={}",
                message.id,
                message.externalMessageId,
                message.messageType,
            )
        }
    }

    private fun deserializeSession(message: IncomingMessageEntity): Session {
        val event = Webhook.constructEventWithoutVerification(message.payload)
            ?: throw IllegalStateException("Unable to deserialize Stripe event ${message.externalMessageId}")

        return event.dataObjectDeserializer.`object`
            .orElse(null) as? Session
            ?: throw IllegalStateException("Unable to deserialize session for event ${message.externalMessageId}")
    }
}
