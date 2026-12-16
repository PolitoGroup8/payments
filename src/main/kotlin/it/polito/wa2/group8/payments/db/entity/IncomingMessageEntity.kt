package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Entity

import jakarta.persistence.Column
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.OffsetDateTime
import java.util.UUID

@Entity
@Table(name = "incoming_messages")
class IncomingMessageEntity(
    @Column(name = "external_message_id", nullable = false, unique = true)
    val externalMessageId: UUID,

    @Column(name = "message_type", nullable = false, length = 100)
    val messageType: String,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "JSONB")
    val payload: String,

    @Column(name = "processed_at", nullable = false)
    val processedAt: OffsetDateTime = OffsetDateTime.now()
) : EntityI()