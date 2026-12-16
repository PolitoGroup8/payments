package it.polito.wa2.group8.payments.controller

import it.polito.wa2.group8.payments.service.PaymentService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/payments")
class PaymentController(
    private val paymentService: PaymentService
) {

    @GetMapping("/simulate")
    fun simulate(
        @RequestParam(defaultValue = "25.00") amount: String,
        @RequestParam(defaultValue = "EUR") currency: String
    ): ResponseEntity<Void> {

        val checkoutUrl = paymentService
            .simulateCheckout(
                amount = amount,
                currency = currency,
                orderId = UUID.randomUUID(),
                customerId = UUID.randomUUID()
            )

        return ResponseEntity.status(HttpStatus.FOUND)
            .location(URI.create(checkoutUrl))
            .build()
    }
}