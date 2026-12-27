package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import it.polito.wa2.group8.payments.repository.PaymentRepository
import it.polito.wa2.group8.payments.repository.UnprocessedPaymentSession
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import java.time.OffsetDateTime
import java.util.UUID

class PaymentReconciliationServiceTest {

    private val paymentRepository = mock(PaymentRepository::class.java)
    private val stripePaymentService = mock(StripePaymentService::class.java)

    private fun anyOffsetDateTime(): OffsetDateTime {
        any(OffsetDateTime::class.java)
        return OffsetDateTime.MIN
    }

    private fun serviceReturning(session: Session) =
        object : PaymentReconciliationService(paymentRepository, stripePaymentService, 300_000) {
            override fun retrieveSession(sessionId: String): Session = session
        }

    @Test
    fun `reconcile recovers completed and paid session from Stripe`() {
        val paymentId = UUID.randomUUID()
        val session = Session().apply {
            id = "cs_rec_paid"
            clientReferenceId = paymentId.toString()
            paymentIntent = "pi_rec_1"
            status = "complete"
            paymentStatus = "paid"
        }

        `when`(paymentRepository.findStaleUnprocessedSessions(anyOffsetDateTime()))
            .thenReturn(listOf(UnprocessedPaymentSession(paymentId, session.id, "corr-1")))

        serviceReturning(session).reconcileUnprocessedPayments()

        verify(stripePaymentService).handleCheckoutCompleted(session, session.toJson())
        verify(stripePaymentService, never()).handleCheckoutExpired(session, session.toJson())
    }

    @Test
    fun `reconcile recovers expired session from Stripe`() {
        val paymentId = UUID.randomUUID()
        val session = Session().apply {
            id = "cs_rec_exp"
            clientReferenceId = paymentId.toString()
            status = "expired"
            paymentStatus = "unpaid"
        }

        `when`(paymentRepository.findStaleUnprocessedSessions(anyOffsetDateTime()))
            .thenReturn(listOf(UnprocessedPaymentSession(paymentId, session.id, "corr-2")))

        serviceReturning(session).reconcileUnprocessedPayments()

        verify(stripePaymentService).handleCheckoutExpired(session, session.toJson())
        verify(stripePaymentService, never()).handleCheckoutCompleted(session, session.toJson())
    }

    @Test
    fun `reconcile leaves open session untouched`() {
        val paymentId = UUID.randomUUID()
        val session = Session().apply {
            id = "cs_rec_open"
            clientReferenceId = paymentId.toString()
            status = "open"
            paymentStatus = "unpaid"
        }

        `when`(paymentRepository.findStaleUnprocessedSessions(anyOffsetDateTime()))
            .thenReturn(listOf(UnprocessedPaymentSession(paymentId, session.id, "corr-3")))

        serviceReturning(session).reconcileUnprocessedPayments()

        verify(stripePaymentService, never()).handleCheckoutCompleted(session, session.toJson())
        verify(stripePaymentService, never()).handleCheckoutExpired(session, session.toJson())
    }
}
