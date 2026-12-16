package it.polito.wa2.group8.payments.service

import com.stripe.param.checkout.SessionCreateParams
import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentStatus
import it.polito.wa2.group8.payments.repository.PaymentProviderRepository
import it.polito.wa2.group8.payments.repository.PaymentRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.util.UUID
import com.stripe.model.checkout.Session

@Service
class PaymentService(
    private val paymentRepository: PaymentRepository,
    private val paymentProviderRepository: PaymentProviderRepository,

    @Value("\${stripe.success-url}") private val successUrl: String,
    @Value("\${stripe.cancel-url}") private val cancelUrl: String
) {

    @Transactional
    fun simulateCheckout(
        amount: String,
        currency: String,
        orderId: UUID,
        customerId: UUID,
    ): String {

//        val provider = paymentProviderRepository
//            .findByCode("STRIPE")
//            .filter { it.isActive }
//            .orElseThrow {
//                IllegalStateException("Stripe provider is not active")
//            }
//
//        // 2. Create and persist payment
//        val payment = paymentRepository.save(
//            PaymentEntity(
//                orderId = orderId,
//                customerId = customerId,
//                amount = amount,
//                currency = currency,
//                status = PaymentStatus.UNPROCESSED.toString(),
//                provider = provider
//            )
//        )

        val randomId = UUID.randomUUID().toString()

        // 3. Create Stripe Checkout Session
        val amountInMinorUnits = amount.toBigDecimal()
            .multiply(BigDecimal(100))
            .longValueExact()

        val params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setSuccessUrl(successUrl)
            .setCancelUrl(cancelUrl)
            .setClientReferenceId(randomId)
            .putMetadata("paymentId", randomId)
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

        val session = Session.create(params)

//        payment.checkoutUrl = session.url
//        paymentRepository.save(payment)

        // 5. Return Checkout URL
        return session.url
    }
}