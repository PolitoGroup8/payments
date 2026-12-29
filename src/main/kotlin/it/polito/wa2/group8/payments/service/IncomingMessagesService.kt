package it.polito.wa2.group8.payments.service

import it.polito.wa2.group8.payments.db.entity.IncomingMessageEntity
import it.polito.wa2.group8.payments.repository.IncomingMessagesRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

@Service
class IncomingMessagesService(
    private val incomingMessagesRepository: IncomingMessagesRepository,
) {
    @Transactional
    fun recordWebhookEvent(
        externalMessageId: String,
        messageType: String,
        payload: String,
    ): Boolean {
        val inserted = incomingMessagesRepository.insertIfAbsent(
            externalMessageId = externalMessageId,
            messageType = messageType,
            payload = payload,
        )
        return inserted == 1
    }

    fun findUnprocessedMessages(batchSize: Int = 100): List<IncomingMessageEntity> {
        return incomingMessagesRepository.findPendingBatchForUpdate(batchSize)
    }

    @Transactional
    fun markAsProcessed(
        messageId: UUID,
        processedAt: OffsetDateTime = OffsetDateTime.now(),
    ) {
        val updated = incomingMessagesRepository.markAsProcessedIfPending(messageId, processedAt)
        if (updated == 0) {
            throw IllegalStateException("Incoming message not found or already processed for id=$messageId")
        }
    }
}
