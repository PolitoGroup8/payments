package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import com.stripe.net.RequestOptions
import com.stripe.param.checkout.SessionCreateParams
import it.polito.wa2.group8.payments.correlation.CorrelationId
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderDataEntity
import it.polito.wa2.group8.payments.domain.types.Amount
import it.polito.wa2.group8.payments.domain.types.Currency
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.domain.types.PaymentStatus
import it.polito.wa2.group8.payments.domain.types.ProvidersCode
import it.polito.wa2.group8.payments.repository.PaymentProviderDataRepository
import it.polito.wa2.group8.payments.repository.PaymentProviderRepository
import it.polito.wa2.group8.payments.repository.PaymentRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.util.UUID

@Service
class StripePaymentService(
    private val paymentRepository: PaymentRepository,
    private val paymentProviderRepository: PaymentProviderRepository,
    private val paymentProviderDataRepository: PaymentProviderDataRepository,
    private val transactionTemplate: TransactionTemplate,

    @Value("\${stripe.success-url}") private val successUrl: String,
    @Value("\${stripe.cancel-url}") private val cancelUrl: String
) {

    private val log = LoggerFactory.getLogger(StripePaymentService::class.java)

    @Transactional
    fun handleCheckoutCompleted(session: Session, rawPayload: String) {
        val paymentIdRaw = session.clientReferenceId
            ?: session.metadata?.get("paymentId")
            ?: throw IllegalStateException("Missing paymentId in Stripe session ${session.id}")

        val paymentId = UUID.fromString(paymentIdRaw)
        val payment = paymentRepository
            .findById(paymentId)
            .orElseThrow { IllegalStateException("Payment $paymentId not found") }

        // Stripe does not send our header: the id of the purchase is the one stored at checkout.
        CorrelationId.continueWith(payment.correlationId)

        if (payment.status == PaymentStatus.SUCCEEDED.toString() ||
            paymentProviderDataRepository.existsByPaymentId(paymentId)
        ) {
            log.info("Payment {} already marked as paid, ignoring duplicate event", paymentId)
            return
        }

        val providerPaymentId = session.paymentIntent
            ?: throw IllegalStateException("Missing paymentIntent in completed session ${session.id}")

        payment.status = PaymentStatus.SUCCEEDED.toString()
        paymentRepository.save(payment)

        val providerData = PaymentProviderDataEntity(
            payment = payment,
            providerPaymentId = providerPaymentId,
            providerSessionId = session.id,
            paymentMethodType = session.paymentMethodTypes?.firstOrNull(),
            rawPayload = rawPayload
        )

        try {
            paymentProviderDataRepository.save(providerData)
        } catch (ex: DataIntegrityViolationException) {
            if (paymentProviderDataRepository.existsByPaymentId(paymentId)) {
                log.info("Concurrent duplicate webhook for paymentId={}, ignoring", paymentId)
                return
            }
            throw ex
        }

        log.info("Payment {} succeeded, orderId={}", paymentId, payment.salesOrderId)
    }

    fun simulateStripeCheckout(
        amount: Amount,
        currency: Currency,
        orderId: EntityId,
        customerId: EntityId,
    ): String {

        val paymentId: UUID = transactionTemplate.execute<UUID?> {
            createPendingPayment(amount, currency, orderId, customerId)
        } ?: throw IllegalStateException("Unable to create payment for order $orderId")

        log.info("Creating Stripe checkout session for payment {}, orderId={}", paymentId, orderId)
        val session = try {
            createCheckoutSession(
                paymentId = EntityId(paymentId),
                orderId = orderId,
                amount = amount,
                currency = currency
            )
        } catch (ex: Exception) {
            log.error("Stripe checkout session creation failed for payment {}", paymentId, ex)
            markPaymentAsFailed(paymentId)
            throw ex
        }
        log.info("Stripe checkout session {} created for payment {}", session.id, paymentId)

        val checkoutUrl = session.url
            ?: throw IllegalStateException("Stripe session ${session.id} has no checkout url")

        transactionTemplate.executeWithoutResult {
            val payment = paymentRepository.findById(paymentId)
                .orElseThrow { IllegalStateException("Payment $paymentId not found") }
            payment.checkoutUrl = checkoutUrl
            paymentRepository.save(payment)
        }

        return checkoutUrl
    }

    private fun createPendingPayment(
        amount: Amount,
        currency: Currency,
        orderId: EntityId,
        customerId: EntityId,
    ): UUID {
        val providerEntity = paymentProviderRepository
            .findByCode(ProvidersCode.STRIPE.name)
            ?: throw IllegalStateException("Stripe provider not found")

        check(providerEntity.isActive) { "Stripe provider not active" }

        val alreadyPaid = paymentRepository.existsBySalesOrderIdAndStatus(
            salesOrderId = orderId.value,
            status = PaymentStatus.SUCCEEDED.toString()
        )
        check(!alreadyPaid) { "Order $orderId is already paid" }

        val newPayment = PaymentEntity(
            salesOrderId = orderId.value,
            salesCustomerId = customerId.value,
            salesAmount = amount.value,
            salesCurrency = currency.value,
            status = PaymentStatus.UNPROCESSED.toString(),
            provider = providerEntity,
            checkoutUrl = "",
            correlationId = CorrelationId.current()
        )

        return paymentRepository.save(newPayment).id
    }

    private fun markPaymentAsFailed(paymentId: UUID) {
        try {
            transactionTemplate.executeWithoutResult {
                paymentRepository.findById(paymentId).ifPresent {
                    it.status = PaymentStatus.FAILED.toString()
                    paymentRepository.save(it)
                }
            }
        } catch (ex: Exception) {
            log.error("Unable to mark payment {} as FAILED", paymentId, ex)
        }
    }

    private fun buildSessionCreateParams(
        paymentId: UUID,
        orderId: UUID,
        amount: String,
        currency: String,
    ): SessionCreateParams {
        val paymentIdStr = paymentId.toString()
        val amountInMinorUnits = amount.toBigDecimal()
            .multiply(BigDecimal(100))
            .longValueExact()

        return SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setSuccessUrl(successUrl)
            .setCancelUrl(cancelUrl)
            .setClientReferenceId(paymentIdStr)
            .putMetadata("paymentId", paymentIdStr)
            .putMetadata("orderId", orderId.toString())
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setQuantity(1)
                    .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                            .setCurrency(currency.lowercase())
                            .setUnitAmount(amountInMinorUnits)
                            .setProductData(
                                SessionCreateParams.LineItem.PriceData.ProductData
                                    .builder()
                                    .setName("Order $orderId")
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()
    }

    private fun createCheckoutSession(
        paymentId: EntityId,
        orderId: EntityId,
        amount: Amount,
        currency: Currency,
    ): Session {
        val params = buildSessionCreateParams(
            paymentId = paymentId.value,
            orderId = orderId.value,
            amount = amount.value,
            currency = currency.value,
        )
        val options = RequestOptions.builder()
            .setIdempotencyKey(paymentId.value.toString())
            .build()

        return Session.create(params, options)
    }
}