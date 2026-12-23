package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.OffsetDateTime

@Entity
@Table(name = "incoming_messages")
class IncomingMessageEntity(
    @Column(name = "external_message_id", nullable = false, unique = true, length = 128)
    val externalMessageId: String,

    @Column(name = "message_type", nullable = false, length = 100)
    val messageType: String,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "JSONB")
    val payload: String,

    @Column(name = "processed_at")
    var processedAt: OffsetDateTime? = null
) : EntityI()
