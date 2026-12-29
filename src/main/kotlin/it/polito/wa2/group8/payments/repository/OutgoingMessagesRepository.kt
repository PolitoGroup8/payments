package it.polito.wa2.group8.payments.repository

import it.polito.wa2.group8.payments.db.entity.OutgoingMessageEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.OffsetDateTime
import java.util.UUID

interface OutgoingMessagesRepository : JpaRepository<OutgoingMessageEntity, UUID> {
    @Query(
        value = """
        SELECT * FROM outgoing_messages
        WHERE published_at IS NULL
        ORDER BY created_at ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findPendingBatchForUpdate(@Param("batchSize") batchSize: Int = 100): List<OutgoingMessageEntity>

    @Modifying
    @Query(
        """
        UPDATE OutgoingMessageEntity m
        SET m.publishedAt = :publishedAt
        WHERE m.id = :messageId AND m.publishedAt IS NULL
        """
    )
    fun markAsPublishedIfUnpublished(
        @Param("messageId") messageId: UUID,
        @Param("publishedAt") publishedAt: OffsetDateTime,
    ): Int
}
