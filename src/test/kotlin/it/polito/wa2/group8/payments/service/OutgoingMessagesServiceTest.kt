package it.polito.wa2.group8.payments.service

import it.polito.wa2.group8.payments.db.entity.OutgoingMessageEntity
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.domain.types.PaymentStatus
import it.polito.wa2.group8.payments.messagging.contstant.MessageTypes
import it.polito.wa2.group8.payments.repository.OutgoingMessagesRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import tools.jackson.databind.json.JsonMapper
import java.time.OffsetDateTime
import java.util.Optional
import java.util.UUID
import kotlin.time.Instant

class OutgoingMessagesServiceTest {

    private val repository = mock(OutgoingMessagesRepository::class.java)
    private val objectMapper = JsonMapper.builder().findAndAddModules().build()
    private val service = OutgoingMessagesService(repository, objectMapper)

    @Test
    fun `recordPaymentSucceeded saves PAYMENT_SUCCESS with payload matching sales contract`() {
        val paymentId = UUID.randomUUID()
        val orderId = UUID.randomUUID()
        val occurredAt = OffsetDateTime.parse("2026-11-20T20:30:00Z")
        val payment = PaymentEntity(
            provider = PaymentProviderEntity(code = "STRIPE", displayName = "Stripe"),
            salesOrderId = orderId,
            salesCustomerId = UUID.randomUUID(),
            salesAmount = "50.00",
            salesCurrency = "EUR",
            status = PaymentStatus.SUCCEEDED.name,
        ).apply { id = paymentId }

        service.recordPaymentSucceeded(payment, occurredAt)

        val captor = ArgumentCaptor.forClass(OutgoingMessageEntity::class.java)
        verify(repository).save(captor.capture())
        val saved = captor.value

        assertEquals(MessageTypes.PAYMENT_SUCCESS.wireValue, saved.messageType)
        assertEquals(occurredAt, saved.createdAt)
        assertNull(saved.publishedAt)

        val json = objectMapper.readTree(saved.payload)
        // Verify UUID eventId and ISO-8601 UTC occurredAt parseable by sales
        UUID.fromString(json.get("eventId").asString())
        assertEquals(occurredAt.toInstant(), Instant.parse(json.get("occurredAt").asString()).let {
            java.time.Instant.ofEpochSecond(it.epochSeconds, it.nanosecondsOfSecond.toLong())
        })
        assertEquals("PAYMENT_SUCCESS", json.get("type").asString())
        assertEquals("Payment succeeded", json.get("message").asString())

        val payloadNode = json.get("payload")
        assertEquals("50.00", payloadNode.get("amount").get("amount").asString())
        assertEquals("EUR", payloadNode.get("amount").get("currency").asString())
        assertEquals(orderId.toString(), payloadNode.get("orderId").asString())
        assertEquals(paymentId.toString(), payloadNode.get("paymentId").asString())
    }

    @Test
    fun `findPendingMessages filters out unknown message types`() {
        val valid = OutgoingMessageEntity(
            messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
            payload = "{}",
        ).apply { id = UUID.randomUUID() }
        val unknown = OutgoingMessageEntity(
            messageType = "NOT_A_TYPE",
            payload = "{}",
        ).apply { id = UUID.randomUUID() }

        `when`(repository.findAllByPublishedAtIsNullOrderByCreatedAtAsc())
            .thenReturn(listOf(valid, unknown))

        val pending = service.findPendingMessages()

        assertEquals(1, pending.size)
        assertEquals(valid.id, pending[0].id.value)
        assertEquals(MessageTypes.PAYMENT_SUCCESS, pending[0].messageType)
        assertEquals("{}", pending[0].payloadJson)
    }

    @Test
    fun `markAsPublished updates publishedAt and persists entity`() {
        val id = UUID.randomUUID()
        val entity = OutgoingMessageEntity(
            messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
            payload = "{}",
        ).apply { this.id = id }
        val publishedAt = OffsetDateTime.now()

        `when`(repository.findById(id)).thenReturn(Optional.of(entity))

        service.markAsPublished(EntityId(id), publishedAt)

        assertEquals(publishedAt, entity.publishedAt)
        verify(repository).save(entity)
    }

    @Test
    fun `markAsPublished throws when message does not exist`() {
        val id = UUID.randomUUID()
        `when`(repository.findById(id)).thenReturn(Optional.empty())

        assertThrows(IllegalStateException::class.java) {
            service.markAsPublished(EntityId(id))
        }
    }
}
