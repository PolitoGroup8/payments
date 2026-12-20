package it.polito.wa2.group8.payments.messagging.service

import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.messagging.contstant.MessageTypes
import it.polito.wa2.group8.payments.messagging.contstant.RabbitExchanges
import it.polito.wa2.group8.payments.messagging.contstant.RabbitRoutingKeys
import it.polito.wa2.group8.payments.messagging.sender.RabbitMessageSender
import it.polito.wa2.group8.payments.service.OutgoingMessagesService
import it.polito.wa2.group8.payments.service.PendingOutgoingMessage
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.amqp.AmqpException
import java.time.OffsetDateTime
import java.util.UUID

class OutboxPublisherServiceTest {

    private val outgoingMessagesService = mock(OutgoingMessagesService::class.java)
    private val rabbitMessageSender = mock(RabbitMessageSender::class.java)
    private val publisher = OutboxPublisherService(outgoingMessagesService, rabbitMessageSender)

    private fun anyOffsetDateTime(): OffsetDateTime {
        any(OffsetDateTime::class.java)
        return OffsetDateTime.MIN
    }

    private fun eqEntityId(id: EntityId): EntityId {
        eq(id.value)
        return id
    }

    @Test
    fun `publishPendingMessages sends PAYMENT_SUCCESS to payments-events and marks published`() {
        val msgId = EntityId(UUID.randomUUID())
        val payload = """{"type":"PAYMENT_SUCCESS"}"""
        `when`(outgoingMessagesService.findPendingMessages()).thenReturn(
            listOf(PendingOutgoingMessage(msgId, MessageTypes.PAYMENT_SUCCESS, payload)),
        )

        publisher.publishPendingMessages()

        verify(rabbitMessageSender).sendJson(
            exchange = RabbitExchanges.PAYMENTS_EVENTS_EXCHANGE,
            routingKey = RabbitRoutingKeys.PAYMENT_SUCCEEDED_ROUTING_KEY,
            messageId = msgId.value.toString(),
            messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
            jsonPayload = payload,
        )
        verify(outgoingMessagesService).markAsPublished(eqEntityId(msgId), anyOffsetDateTime())
    }

    @Test
    fun `publishPendingMessages does not mark failed message as published and continues`() {
        val failedId = EntityId(UUID.randomUUID())
        val okId = EntityId(UUID.randomUUID())
        `when`(outgoingMessagesService.findPendingMessages()).thenReturn(
            listOf(
                PendingOutgoingMessage(failedId, MessageTypes.PAYMENT_SUCCESS, """{"id":"1"}"""),
                PendingOutgoingMessage(okId, MessageTypes.PAYMENT_SUCCESS, """{"id":"2"}"""),
            ),
        )
        doThrow(AmqpException("broker unavailable")).`when`(rabbitMessageSender).sendJson(
            exchange = RabbitExchanges.PAYMENTS_EVENTS_EXCHANGE,
            routingKey = RabbitRoutingKeys.PAYMENT_SUCCEEDED_ROUTING_KEY,
            messageId = failedId.value.toString(),
            messageType = MessageTypes.PAYMENT_SUCCESS.wireValue,
            jsonPayload = """{"id":"1"}""",
        )

        publisher.publishPendingMessages()

        verify(outgoingMessagesService, never()).markAsPublished(eqEntityId(failedId), anyOffsetDateTime())
        verify(outgoingMessagesService).markAsPublished(eqEntityId(okId), anyOffsetDateTime())
    }

    @Test
    fun `publishPendingMessages skips unsupported message types`() {
        val msgId = EntityId(UUID.randomUUID())
        `when`(outgoingMessagesService.findPendingMessages()).thenReturn(
            listOf(PendingOutgoingMessage(msgId, MessageTypes.PAYMENT_FAILED, """{}""")),
        )

        publisher.publishPendingMessages()

        verify(outgoingMessagesService, never()).markAsPublished(eqEntityId(msgId), anyOffsetDateTime())
    }
}
