package it.polito.wa2.group8.payments.domain.types

import java.math.BigDecimal
import java.math.RoundingMode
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
value class Amount(val value: Long) {
    init {
        require(value > 0L) {
            "Amount must be greater than zero: $value"
        }
    }

    fun toDecimalString(currency: String): String {
        val decimals = fractionDigits(currency)
        return BigDecimal.valueOf(value, decimals)
            .setScale(decimals, RoundingMode.UNNECESSARY)
            .toPlainString()
    }

    fun toDecimalString(currency: Currency): String = toDecimalString(currency.value)

    override fun toString(): String = value.toString()

    companion object {
        private val ZERO_DECIMAL_CURRENCIES = setOf("JPY")

        fun fractionDigits(currency: String): Int =
            if (currency.uppercase() in ZERO_DECIMAL_CURRENCIES) 0 else 2

        fun fromDecimalString(decimal: String, currency: String): Amount {
            require(decimal.isNotBlank()) { "Amount must not be blank" }
            val parsed = decimal.toBigDecimalOrNull()
                ?: throw IllegalArgumentException("Amount must be a valid decimal number: $decimal")
            val decimals = fractionDigits(currency)
            val minorUnits = parsed.movePointRight(decimals).longValueExact()
            return Amount(minorUnits)
        }
    }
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

enum class StripeSessionStatus(val value: String) {
    OPEN("open"),
    COMPLETE("complete"),
    EXPIRED("expired");

    companion object {
        fun from(value: String?): StripeSessionStatus? =
            entries.firstOrNull { it.value == value }
    }
}

enum class StripePaymentStatus(val value: String) {
    PAID("paid"),
    UNPAID("unpaid"),
    NO_PAYMENT_REQUIRED("no_payment_required");

    companion object {
        fun from(value: String?): StripePaymentStatus? =
            entries.firstOrNull { it.value == value }
    }
}