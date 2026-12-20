package it.polito.wa2.group8.payments.service

import com.stripe.model.checkout.Session
import com.stripe.net.RequestOptions
import com.stripe.param.checkout.SessionCreateParams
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
    private val outgoingMessagesService: OutgoingMessagesService,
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
            outgoingMessagesService.recordPaymentSucceeded(payment)
        } catch (ex: DataIntegrityViolationException) {
            if (paymentProviderDataRepository.existsByPaymentId(paymentId)) {
                log.info("Concurrent duplicate webhook for paymentId={}, ignoring", paymentId)
                return
            }
            throw ex
        }
    }

    fun simulateStripeCheckout(
        amount: Amount,
        currency: Currency,
        orderId: EntityId,
        customerId: EntityId,
    ): String {

        val paymentId = try {
            createPendingPayment(amount, currency, orderId, customerId)
        } catch (ex: Exception) {
            when(ex){
                is DataIntegrityViolationException -> {
                    throw ex
                }
                is IllegalArgumentException -> {
                    throw ex
                }
                else -> {
                    throw ex
                }
            }
        }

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
            throw ex
        }

        val checkoutUrl = session.url

        val updatedRows = try {
            paymentRepository.updateCheckoutUrl(paymentId, checkoutUrl)
        }
        catch (ex: Exception) {
            throw ex
        }

        check(updatedRows == 1) {"Payment checkout failed for payment $paymentId not found" }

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

        check(providerEntity != null) {"Provider entity not found"}
        check(providerEntity.isActive) { "Stripe provider not active" }

        val newPayment = PaymentEntity(
            salesOrderId = orderId.value,
            salesCustomerId = customerId.value,
            salesAmount = amount.value,
            salesCurrency = currency.value,
            status = PaymentStatus.UNPROCESSED.toString(),
            provider = providerEntity,
            checkoutUrl = null
        )

        val paymentId = paymentRepository.saveAndFlush(newPayment).id

        return paymentId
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

        val newSession = Session.create(params, options)

        return newSession
    }
}