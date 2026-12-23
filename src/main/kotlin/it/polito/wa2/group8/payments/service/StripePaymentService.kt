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
import it.polito.wa2.group8.payments.exception.InvalidPaymentRequestException
import it.polito.wa2.group8.payments.exception.PaymentNotFoundException
import it.polito.wa2.group8.payments.exception.PaymentProviderException
import it.polito.wa2.group8.payments.repository.PaymentProviderDataRepository
import it.polito.wa2.group8.payments.repository.PaymentProviderRepository
import it.polito.wa2.group8.payments.repository.PaymentRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

@Service
class StripePaymentService(
    private val paymentRepository: PaymentRepository,
    private val paymentProviderRepository: PaymentProviderRepository,
    private val paymentProviderDataRepository: PaymentProviderDataRepository,
    private val outgoingMessagesService: OutgoingMessagesService,
    private val transactionTemplate: TransactionTemplate,

    @Value("\${stripe.success-url}") private val successUrl: String,
    @Value("\${stripe.cancel-url}") private val cancelUrl: String
) {

    private val log = LoggerFactory.getLogger(StripePaymentService::class.java)

    @Transactional
    fun handleCheckoutCompleted(session: Session, rawPayload: String) {
        val paymentId = extractPaymentId(session)

        val providerPaymentId = session.paymentIntent
            ?: throw InvalidPaymentRequestException("Missing paymentIntent in completed session ${session.id}")

        val updatedRows = paymentRepository.markSucceededIfUnprocessed(paymentId)

        if (updatedRows == 0) {
            val existing = paymentRepository.findById(paymentId).orElse(null)
                ?: throw PaymentNotFoundException(paymentId)

            CorrelationId.continueWith(existing.correlationId)

            log.info(
                "Payment {} not transitioned to SUCCEEDED (current status={}), ignoring event for session {}",
                paymentId,
                existing.status,
                session.id,
            )
            return
        }

        val payment = paymentRepository.findById(paymentId)
            .orElseThrow { PaymentNotFoundException(paymentId) }

        CorrelationId.continueWith(payment.correlationId)

        try {
            persistProviderData(payment, providerPaymentId, session, rawPayload)
            outgoingMessagesService.recordPaymentSucceeded(payment)
            log.info("Payment {} succeeded", paymentId)
        } catch (ex: DataIntegrityViolationException) {
            log.info("Duplicate provider data for paymentId={} session={}, ignoring", paymentId, session.id)
        }
    }

    @Transactional
    fun handleCheckoutExpired(session: Session, rawPayload: String) {
        val paymentId = extractPaymentId(session)

        val updatedRows = paymentRepository.markExpiredIfUnprocessed(paymentId)

        if (updatedRows == 0) {
            val existing = paymentRepository.findById(paymentId).orElse(null)
                ?: throw PaymentNotFoundException(paymentId)

            CorrelationId.continueWith(existing.correlationId)

            log.info(
                "Payment {} not transitioned to EXPIRED (current status={}), ignoring expired event for session {}",
                paymentId,
                existing.status,
                session.id,
            )
            return
        }

        val payment = paymentRepository.findById(paymentId)
            .orElseThrow { PaymentNotFoundException(paymentId) }

        CorrelationId.continueWith(payment.correlationId)

        try {
            persistProviderData(payment, session.paymentIntent, session, rawPayload)
            outgoingMessagesService.recordPaymentTimeout(payment)
            log.info("Payment {} expired", paymentId)
        } catch (ex: DataIntegrityViolationException) {
            log.info("Duplicate provider data for expired paymentId={} session={}, ignoring", paymentId, session.id)
        }
    }

    private fun persistProviderData(
        payment: PaymentEntity,
        providerPaymentId: String?,
        session: Session,
        rawPayload: String,
    ) {
        val paymentMethodType = session.paymentMethodTypes?.firstOrNull()
        val updated = paymentProviderDataRepository.updateProviderData(
            paymentId = payment.id,
            providerPaymentId = providerPaymentId,
            providerSessionId = session.id,
            paymentMethodType = paymentMethodType,
            rawPayload = rawPayload,
        )
        if (updated == 0) {
            paymentProviderDataRepository.saveAndFlush(
                PaymentProviderDataEntity(
                    payment = payment,
                    providerPaymentId = providerPaymentId,
                    providerSessionId = session.id,
                    paymentMethodType = paymentMethodType,
                    rawPayload = rawPayload,
                )
            )
        }
    }

    private fun extractPaymentId(session: Session): UUID {
        val paymentIdRaw = session.clientReferenceId
            ?: session.metadata?.get("paymentId")
            ?: throw InvalidPaymentRequestException("Missing paymentId in Stripe session ${session.id}")

        return try {
            UUID.fromString(paymentIdRaw)
        } catch (ex: IllegalArgumentException) {
            throw InvalidPaymentRequestException("Invalid paymentId '$paymentIdRaw' in Stripe session ${session.id}", ex)
        }
    }

    fun simulateStripeCheckout(
        amount: Amount,
        currency: Currency,
        orderId: EntityId,
        customerId: EntityId,
    ): String {

        val paymentId = createPendingPayment(amount, currency, orderId, customerId)

        val session = try {
            createCheckoutSession(
                paymentId = EntityId(paymentId),
                orderId = orderId,
                amount = amount,
                currency = currency
            )
        } catch (ex: Exception) {
            log.error("Stripe checkout session creation failed for payment {}", paymentId, ex)
            paymentRepository.updateStatus(
                paymentId = paymentId,
                status = PaymentStatus.FAILED.name
            )
            throw PaymentProviderException("Stripe checkout session creation failed for payment $paymentId", ex)
        }

        val checkoutUrl = session.url

        val updatedRows = paymentRepository.updateCheckoutUrl(paymentId, checkoutUrl)
        if (updatedRows != 1) {
            throw PaymentNotFoundException(paymentId)
        }

        // Persist provider_session_id immediately so reconciliation can query Stripe even if the webhook is lost.
        paymentProviderDataRepository.saveAndFlush(
            PaymentProviderDataEntity(
                payment = paymentRepository.getReferenceById(paymentId),
                providerPaymentId = null,
                providerSessionId = session.id,
            )
        )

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
            ?: throw PaymentProviderException("Payment provider ${ProvidersCode.STRIPE.name} not found")

        if (!providerEntity.isActive) {
            throw PaymentProviderException("Stripe provider is not active")
        }

        val newPayment = PaymentEntity(
            salesOrderId = orderId.value,
            salesCustomerId = customerId.value,
            salesAmount = amount.value,
            salesCurrency = currency.value,
            status = PaymentStatus.UNPROCESSED.toString(),
            provider = providerEntity,
            checkoutUrl = null,
            correlationId = CorrelationId.current()
        )

        val paymentId = paymentRepository.saveAndFlush(newPayment).id

        return paymentId
    }

    private fun buildSessionCreateParams(
        paymentId: UUID,
        orderId: UUID,
        amount: Amount,
        currency: Currency,
    ): SessionCreateParams {
        val paymentIdStr = paymentId.toString()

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
                            .setCurrency(currency.value.lowercase())
                            .setUnitAmount(amount.value)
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
            amount = amount,
            currency = currency,
        )
        val options = RequestOptions.builder()
            .setIdempotencyKey(paymentId.value.toString())
            .build()

        val newSession = Session.create(params, options)

        return newSession
    }
}