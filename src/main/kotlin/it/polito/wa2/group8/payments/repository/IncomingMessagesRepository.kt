package it.polito.wa2.group8.payments.repository

import it.polito.wa2.group8.payments.db.entity.IncomingMessageEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.OffsetDateTime
import java.util.UUID

interface IncomingMessagesRepository : JpaRepository<IncomingMessageEntity, UUID> {
    fun existsByExternalMessageId(externalMessageId: String): Boolean

    fun findByExternalMessageId(externalMessageId: String): IncomingMessageEntity?

    @Query(
        value = """
        SELECT * FROM incoming_messages
        WHERE processed_at IS NULL
        ORDER BY id ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findPendingBatchForUpdate(@Param("batchSize") batchSize: Int = 1): List<IncomingMessageEntity>

    @Modifying
    @Query(
        """
        UPDATE IncomingMessageEntity m
        SET m.processedAt = :processedAt
        WHERE m.id = :messageId AND m.processedAt IS NULL
        """
    )
    fun markAsProcessedIfPending(
        @Param("messageId") messageId: UUID,
        @Param("processedAt") processedAt: OffsetDateTime,
    ): Int

    @Modifying
    @Query(
        value = """
            INSERT INTO incoming_messages (external_message_id, message_type, payload, processed_at)
            VALUES (:externalMessageId, :messageType, CAST(:payload AS JSONB), NULL)
            ON CONFLICT (external_message_id) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("externalMessageId") externalMessageId: String,
        @Param("messageType") messageType: String,
        @Param("payload") payload: String,
    ): Int
}
