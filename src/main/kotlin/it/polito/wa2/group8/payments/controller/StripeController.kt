package it.polito.wa2.group8.payments.controller

import com.stripe.exception.SignatureVerificationException
import com.stripe.model.checkout.Session
import com.stripe.net.Webhook
import it.polito.wa2.group8.payments.domain.types.Amount
import it.polito.wa2.group8.payments.domain.types.Currency
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.domain.types.StripeEventType
import it.polito.wa2.group8.payments.service.StripePaymentService
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/payments")
class StripeController(
    @Value("\${stripe.webhook-secret}") private val webhookSecret: String,
    private val stripePaymentService: StripePaymentService
) {

    @GetMapping("/simulate")
    fun simulate(
        @RequestParam(defaultValue = "25.00") amountStr: String,
        @RequestParam(defaultValue = "EUR") currencyStr: String
    ): ResponseEntity<Void> {

        val amount = Amount(amountStr)
        val currency = Currency(currencyStr)

        val checkoutUrl = stripePaymentService
            .simulateStripeCheckout(
                amount = amount,
                currency = currency,
                orderId = EntityId(UUID.randomUUID()),
                customerId = EntityId(UUID.randomUUID())
            )

        return ResponseEntity.status(HttpStatus.FOUND)
            .location(URI.create(checkoutUrl))
            .build()
    }


    @PostMapping("/payment-complete")
    fun handleStripeWebhook(
        @RequestBody payload: String,
        @RequestHeader("Stripe-Signature") sigHeader: String,
    ): ResponseEntity<String> {
        val event = try {
            Webhook.constructEvent(payload, sigHeader, webhookSecret)
        } catch (ex: SignatureVerificationException) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid signature")
        } catch (ex: Exception) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid payload")
        }

        when (StripeEventType.fromEventName(event.type)) {
            StripeEventType.CHECKOUT_SESSION_COMPLETED -> {

                val session = event.dataObjectDeserializer.`object`
                    .orElse(null) as? Session
                    ?: return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Unable to deserialize session")

                stripePaymentService.handleCheckoutCompleted(session, payload)
            }

            StripeEventType.CHECKOUT_SESSION_EXPIRED -> {}

            else -> {}
        }

        return ResponseEntity.ok("")
    }
}