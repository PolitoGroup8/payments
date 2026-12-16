package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.PreUpdate
import jakarta.persistence.Table
import java.time.OffsetDateTime
import java.util.UUID

enum class PaymentStatus {
    UNPROCESSED, SUCCEEDED, FAILED, EXPIRED, CANCELLED
}

enum class CurrencyCode {
    EUR, USD, JPY, GBP
}

@Entity
@Table(name = "payments")
class PaymentEntity(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    var provider: PaymentProviderEntityI,

    @Column(name = "order_id", nullable = false)
    var orderId: UUID,

    @Column(name = "customer_id", nullable = false)
    var customerId: UUID,

    @Column(name = "amount", nullable = false, length = 20)
    var amount: String,

    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    var currency: String,

    @Column(name = "status", nullable = false, length = 32)
    var status: String = PaymentStatus.UNPROCESSED.name,

    @Column(name = "checkout_url", columnDefinition = "TEXT")
    var checkoutUrl: String? = null,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: OffsetDateTime = OffsetDateTime.now()
) : EntityI() {
    @PreUpdate
    fun onUpdate() {
        updatedAt = OffsetDateTime.now()
    }
}