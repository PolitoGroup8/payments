package it.polito.wa2.group8.payments.exception

import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    @ExceptionHandler(PaymentNotFoundException::class)
    fun handleNotFound(ex: PaymentNotFoundException): ResponseEntity<Map<String, String>> =
        ResponseEntity.status(HttpStatus.NOT_FOUND).body(mapOf("error" to (ex.message ?: "Not found")))

    @ExceptionHandler(
        InvalidPaymentRequestException::class,
        InvalidWebhookException::class,
        IllegalArgumentException::class,
        MissingRequestHeaderException::class,
    )
    fun handleBadRequest(ex: Exception): ResponseEntity<Map<String, String>> {
        log.warn("Bad request: {}", ex.message)
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(mapOf("error" to (ex.message ?: "Bad request")))
    }

    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleConflict(ex: DataIntegrityViolationException): ResponseEntity<Map<String, String>> {
        log.warn("Database constraint violation: {}", ex.mostSpecificCause.message)
        return ResponseEntity.status(HttpStatus.CONFLICT).body(mapOf("error" to "Conflict with existing payment data"))
    }

    @ExceptionHandler(PaymentProviderException::class)
    fun handleProviderError(ex: PaymentProviderException): ResponseEntity<Map<String, String>> {
        log.error("Payment provider error: {}", ex.message, ex)
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(mapOf("error" to "Payment provider error"))
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(ex: Exception): ResponseEntity<Map<String, String>> {
        log.error("Unexpected error handling request", ex)
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(mapOf("error" to "Internal server error"))
    }
}
