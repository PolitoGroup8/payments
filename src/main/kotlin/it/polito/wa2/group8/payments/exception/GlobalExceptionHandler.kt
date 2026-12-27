package it.polito.wa2.group8.payments.exception

import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

/** Every error of the API is an RFC 9457 problem, with a stable code, as in the other services. */
@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    /** Token missing, expired or not valid. */
    @ExceptionHandler(AuthenticationException::class)
    fun handleUnauthenticated(): ResponseEntity<ProblemDetail> =
        problem(HttpStatus.UNAUTHORIZED, "unauthenticated")

    /** Valid token, but not of who can call this endpoint. */
    @ExceptionHandler(AccessDeniedException::class)
    fun handleForbidden(): ResponseEntity<ProblemDetail> = problem(HttpStatus.FORBIDDEN, "forbidden")

    @ExceptionHandler(PaymentNotFoundException::class)
    fun handleNotFound(): ResponseEntity<ProblemDetail> = problem(HttpStatus.NOT_FOUND, "not-found")

    @ExceptionHandler(
        InvalidPaymentRequestException::class,
        InvalidWebhookException::class,
        IllegalArgumentException::class,
        MissingRequestHeaderException::class,
        HttpMessageNotReadableException::class,
    )
    fun handleBadRequest(ex: Exception): ResponseEntity<ProblemDetail> {
        log.warn("Bad request: {}", ex.message)
        return problem(HttpStatus.BAD_REQUEST, "malformed-request")
    }

    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleConflict(ex: DataIntegrityViolationException): ResponseEntity<ProblemDetail> {
        log.warn("Database constraint violation: {}", ex.mostSpecificCause.message)
        return problem(HttpStatus.CONFLICT, "conflict")
    }

    @ExceptionHandler(PaymentProviderException::class)
    fun handleProviderError(ex: PaymentProviderException): ResponseEntity<ProblemDetail> {
        log.error("Payment provider error: {}", ex.message, ex)
        return problem(HttpStatus.BAD_GATEWAY, "payment-provider-error")
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(ex: Exception): ResponseEntity<ProblemDetail> {
        // Errors of the request that Spring has already classified: unknown address, wrong method...
        if (ex is ErrorResponse) return problem(ex.statusCode, "request-error")

        log.error("Unexpected error handling request", ex)
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error")
    }

    // No details in the body: they are in the logs, next to the correlation id.
    private fun problem(status: HttpStatusCode, code: String): ResponseEntity<ProblemDetail> {
        val response = ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
        if (status == HttpStatus.UNAUTHORIZED) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        return response.body(
            ProblemDetail.forStatus(status).apply {
                type = URI.create("https://tickets.example.com/problems/$code")
                title = code
                setProperty("code", code)
            }
        )
    }
}
