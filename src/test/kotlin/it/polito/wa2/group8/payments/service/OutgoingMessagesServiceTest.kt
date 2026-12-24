package it.polito.wa2.group8.payments.service

import it.polito.wa2.group8.payments.db.entity.OutgoingMessageEntity
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.domain.types.PaymentStatus
import it.polito.wa2.group8.payments.messagging.contstant.MessageTypes
import it.polito.wa2.group8.payments.messagging.dto.PaymentSucceededEventDTO
import it.polito.wa2.group8.payments.messagging.dto.RabbitEventDTO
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
            salesAmount = 5000L,
            salesCurrency = "EUR",
            status = PaymentStatus.SUCCEEDED.name,
            correlationId = "acquisto-prova-1",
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
        assertEquals("acquisto-prova-1", json.get("correlationId").asString())

        // Same polymorphic deserialization Sales performs on the RabbitMQ message.
        val event = objectMapper.readValue(saved.payload, RabbitEventDTO::class.java)
        assertEquals("acquisto-prova-1", event.correlationId)
        assertEquals(orderId.toString(), (event as PaymentSucceededEventDTO).payload.orderId)
        assertEquals(paymentId.toString(), event.payload.paymentId)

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
        assertNull(pending[0].correlationId)
    }

    @Test
    fun `findPendingMessages reads correlationId from the stored payload`() {
        val entity = OutgoingMessageEntity(
            messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
            payload = """{"type":"PAYMENT_SUCCESS","correlationId":"acquisto-prova-1"}""",
        ).apply { id = UUID.randomUUID() }
        `when`(repository.findAllByPublishedAtIsNullOrderByCreatedAtAsc()).thenReturn(listOf(entity))

        val pending = service.findPendingMessages()

        assertEquals(1, pending.size)
        assertEquals("acquisto-prova-1", pending[0].correlationId)
    }

    @Test
    fun `markAsPublished updates publishedAt atomically`() {
        val id = UUID.randomUUID()
        val publishedAt = OffsetDateTime.now()

        `when`(repository.markAsPublishedIfUnpublished(id, publishedAt)).thenReturn(1)

        service.markAsPublished(EntityId(id), publishedAt)

        verify(repository).markAsPublishedIfUnpublished(id, publishedAt)
    }

    @Test
    fun `markAsPublished throws when message does not exist or is already published`() {
        val id = UUID.randomUUID()
        val publishedAt = OffsetDateTime.now()
        `when`(repository.markAsPublishedIfUnpublished(id, publishedAt)).thenReturn(0)

        assertThrows(IllegalStateException::class.java) {
            service.markAsPublished(EntityId(id), publishedAt)
        }
    }
}
