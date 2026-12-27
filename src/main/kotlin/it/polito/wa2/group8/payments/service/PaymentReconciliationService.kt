package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.domain.types.StripePaymentStatus
import it.polito.wa2.group8.payments.domain.types.StripeSessionStatus
import it.polito.wa2.group8.payments.repository.PaymentRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

@Service
class PaymentReconciliationService(
    private val paymentRepository: PaymentRepository,
    private val stripePaymentService: StripePaymentService,
    @Value("\${app.reconciliation.min-age-ms:300000}") private val minAgeMs: Long = 300_000,
) {
    private val log = LoggerFactory.getLogger(PaymentReconciliationService::class.java)

    @Scheduled(fixedDelayString = "\${app.reconciliation.poll-delay-ms:60000}")
    fun reconcileUnprocessedPayments() {
        val cutoff = OffsetDateTime.now().minus(minAgeMs, ChronoUnit.MILLIS)
        val candidates = paymentRepository.findStaleUnprocessedSessions(cutoff)
        if (candidates.isEmpty()) return

        log.info("Reconciling {} stale UNPROCESSED payment(s) with Stripe", candidates.size)

        for ((paymentId, providerSessionId, correlationId) in candidates) {
            CorrelationId.with(correlationId) {
                try {
                    val session = retrieveSession(providerSessionId)
                    val sessionStatus = StripeSessionStatus.from(session.status)
                    val paymentStatus = StripePaymentStatus.from(session.paymentStatus)

                    when (sessionStatus) {
                        StripeSessionStatus.COMPLETE if paymentStatus == StripePaymentStatus.PAID -> {
                            log.info(
                                "Reconciliation recovered completed payment {} (session={})",
                                paymentId,
                                providerSessionId,
                            )
                            stripePaymentService.handleCheckoutCompleted(session, session.toJson())
                        }
                        StripeSessionStatus.EXPIRED -> {
                            log.info(
                                "Reconciliation recovered expired payment {} (session={})",
                                paymentId,
                                providerSessionId,
                            )
                            stripePaymentService.handleCheckoutExpired(session, session.toJson())
                        }
                        else -> {
                            log.debug(
                                "Reconciliation: payment {} still pending on Stripe (status={}, paymentStatus={})",
                                paymentId,
                                sessionStatus ?: session.status,
                                paymentStatus ?: session.paymentStatus,
                            )
                        }
                    }
                } catch (ex: Exception) {
                    log.error(
                        "Reconciliation failed for payment {} (session={})",
                        paymentId,
                        providerSessionId,
                        ex,
                    )
                }
            }
        }
    }

    protected fun retrieveSession(sessionId: String): Session = Session.retrieve(sessionId)
}
