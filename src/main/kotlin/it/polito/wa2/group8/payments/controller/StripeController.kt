package it.polito.wa2.group8.payments.controller

import com.stripe.exception.SignatureVerificationException
import com.stripe.net.Webhook
import it.polito.wa2.group8.payments.domain.types.Amount
import it.polito.wa2.group8.payments.domain.types.Currency
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.exception.InvalidWebhookException
import it.polito.wa2.group8.payments.service.IncomingMessagesService
import it.polito.wa2.group8.payments.service.StripePaymentService
import org.slf4j.LoggerFactory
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
import java.nio.charset.StandardCharsets
import java.util.UUID

@RestController
@RequestMapping("/api/payments")
class StripeController(
    @Value("\${stripe.webhook-secret}") private val webhookSecret: String,
    private val stripePaymentService: StripePaymentService,
    private val incomingMessagesService: IncomingMessagesService,
) {
    private val log = LoggerFactory.getLogger(StripeController::class.java)

    @GetMapping("/checkout")
    fun checkout(
        @RequestParam(defaultValue = "2500") amountMinorUnits: Long,
        @RequestParam(defaultValue = "EUR") currencyStr: String
    ): ResponseEntity<Void> {

        val amount = Amount(amountMinorUnits)
        val currency = Currency(currencyStr)

        val checkoutUrl = stripePaymentService
            .startStripeCheckout(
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
        @RequestBody payload: ByteArray,
        @RequestHeader("Stripe-Signature") sigHeader: String,
    ): ResponseEntity<String> {
        val rawPayload = String(payload, StandardCharsets.UTF_8)
        val event = try {
            Webhook.constructEvent(rawPayload, sigHeader, webhookSecret)
        } catch (ex: SignatureVerificationException) {
            throw InvalidWebhookException("Invalid signature: ${ex.message}", ex)
        } catch (ex: Exception) {
            throw InvalidWebhookException("Invalid payload", ex)
        }

        val recorded = incomingMessagesService.recordWebhookEvent(
            externalMessageId = event.id,
            messageType = event.type,
            payload = rawPayload,
        )
        if (!recorded) {
            log.info("Duplicate Stripe webhook eventId={} type={} ignored", event.id, event.type)
        } else {
            log.info("Received Stripe webhook eventId={} type={}", event.id, event.type)
        }

        return ResponseEntity.ok("")
    }
}