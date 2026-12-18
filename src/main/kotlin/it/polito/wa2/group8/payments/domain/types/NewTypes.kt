package it.polito.wa2.group8.payments.domain.types

import java.math.BigDecimal
import java.util.UUID

@JvmInline
value class EntityId(val value: UUID) {
    override fun toString(): String = value.toString()

    companion object {
        fun of(uuid: UUID): EntityId = EntityId(uuid)
        fun fromString(s: String): EntityId = EntityId(UUID.fromString(s))
        fun random(): EntityId = EntityId(UUID.randomUUID())
    }
}

@JvmInline
value class Amount(val value: String) {
    init {
        require(value.isNotBlank()) {
            "Amount must not be blank"
        }
        val parsed = value.toBigDecimalOrNull()
        require(parsed != null) {
            "Amount must be a valid decimal number: $value"
        }
        require(parsed > BigDecimal.ZERO) {
            "Amount must be greater than zero."
        }
    }

    override fun toString(): String = value
}

@JvmInline
value class Currency(val value: String) {
    init {
        require(value.matches(Regex("^[A-Z]{3}$"))) {
            "Invalid currency code: $value"
        }
    }
}
enum class PaymentStatus {
    UNPROCESSED, SUCCEEDED, FAILED, EXPIRED, CANCELLED
}

enum class ProvidersCode {
    STRIPE, SKRILL
}

enum class StripeEventType(val eventName: String) {
    CHECKOUT_SESSION_COMPLETED("checkout.session.completed"),
    CHECKOUT_SESSION_EXPIRED("checkout.session.expired");

    companion object {
        fun fromEventName(value: String?): StripeEventType? =
            entries.firstOrNull { it.eventName == value }
    }
}