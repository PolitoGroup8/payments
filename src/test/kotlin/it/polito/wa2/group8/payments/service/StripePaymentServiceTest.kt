package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import it.polito.wa2.group8.payments.domain.types.PaymentStatus
import it.polito.wa2.group8.payments.repository.PaymentProviderDataRepository
import it.polito.wa2.group8.payments.repository.PaymentProviderRepository
import it.polito.wa2.group8.payments.repository.PaymentRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.transaction.support.TransactionTemplate
import java.time.OffsetDateTime
import java.util.Optional
import java.util.UUID

class StripePaymentServiceTest {

    private val paymentRepository = mock(PaymentRepository::class.java)
    private val paymentProviderRepository = mock(PaymentProviderRepository::class.java)
    private val paymentProviderDataRepository = mock(PaymentProviderDataRepository::class.java)
    private val outgoingMessagesService = mock(OutgoingMessagesService::class.java)
    private val transactionTemplate = mock(TransactionTemplate::class.java)

    private fun anyOffsetDateTime(): OffsetDateTime {
        any(OffsetDateTime::class.java)
        return OffsetDateTime.MIN
    }

    private val service = StripePaymentService(
        paymentRepository = paymentRepository,
        paymentProviderRepository = paymentProviderRepository,
        paymentProviderDataRepository = paymentProviderDataRepository,
        outgoingMessagesService = outgoingMessagesService,
        transactionTemplate = transactionTemplate,
        successUrl = "http://localhost/success",
        cancelUrl = "http://localhost/cancel",
    )

    @Test
    fun `handleCheckoutCompleted marks payment succeeded, stores provider data, and records outbox message`() {
        val paymentId = UUID.randomUUID()
        val payment = PaymentEntity(
            provider = PaymentProviderEntity(code = "STRIPE", displayName = "Stripe"),
            salesOrderId = UUID.randomUUID(),
            salesCustomerId = UUID.randomUUID(),
            salesAmount = "75.00",
            salesCurrency = "EUR",
            status = PaymentStatus.UNPROCESSED.name,
        ).apply { id = paymentId }
        val session = Session().apply {
            id = "cs_test_123"
            clientReferenceId = paymentId.toString()
            paymentIntent = "pi_test_123"
            paymentMethodTypes = listOf("card")
        }

        `when`(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment))
        `when`(paymentProviderDataRepository.existsByPaymentId(paymentId)).thenReturn(false)

        service.handleCheckoutCompleted(session, """{"id":"evt_1"}""")

        assertEquals(PaymentStatus.SUCCEEDED.name, payment.status)
        verify(paymentRepository).save(payment)
        verify(paymentProviderDataRepository).save(any())
        verify(outgoingMessagesService).recordPaymentSucceeded(eq(payment) ?: payment, anyOffsetDateTime())
    }

    @Test
    fun `handleCheckoutCompleted ignores duplicate webhook without recording outbox message`() {
        val paymentId = UUID.randomUUID()
        val payment = PaymentEntity(
            provider = PaymentProviderEntity(code = "STRIPE", displayName = "Stripe"),
            salesOrderId = UUID.randomUUID(),
            salesCustomerId = UUID.randomUUID(),
            salesAmount = "75.00",
            salesCurrency = "EUR",
            status = PaymentStatus.SUCCEEDED.name,
        ).apply { id = paymentId }
        val session = Session().apply {
            id = "cs_test_123"
            clientReferenceId = paymentId.toString()
            paymentIntent = "pi_test_123"
        }

        `when`(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment))

        service.handleCheckoutCompleted(session, """{"id":"evt_1"}""")

        verify(paymentRepository, never()).save(any())
        verify(paymentProviderDataRepository, never()).save(any())
        verify(outgoingMessagesService, never()).recordPaymentSucceeded(eq(payment) ?: payment, anyOffsetDateTime())
    }
}
