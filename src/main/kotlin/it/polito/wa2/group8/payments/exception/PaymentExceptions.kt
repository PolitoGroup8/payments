package it.polito.wa2.group8.payments.exception

import java.util.UUID

sealed class PaymentException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class PaymentNotFoundException(paymentId: UUID) :
    PaymentException("Payment $paymentId not found")

class InvalidPaymentRequestException(message: String, cause: Throwable? = null) :
    PaymentException(message, cause)

class PaymentProviderException(message: String, cause: Throwable? = null) :
    PaymentException(message, cause)

class InvalidWebhookException(message: String, cause: Throwable? = null) :
    PaymentException(message, cause)
