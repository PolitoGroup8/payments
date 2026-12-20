package it.polito.wa2.group8.payments.repository

import it.polito.wa2.group8.payments.db.entity.OutgoingMessageEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface OutgoingMessagesRepository : JpaRepository<OutgoingMessageEntity, UUID> {
    fun findAllByPublishedAtIsNullOrderByCreatedAtAsc(): List<OutgoingMessageEntity>
}
