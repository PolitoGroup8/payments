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


@Entity
@Table(name = "payments")
class PaymentEntity(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_provider_id", nullable = false)
    var provider: PaymentProviderEntity,

    @Column(name = "sales_order_id", nullable = false)
    var salesOrderId: UUID,

    @Column(name = "sales_customer_id", nullable = false)
    var salesCustomerId: UUID,

    @Column(name = "sales_amount", nullable = false)
    var salesAmount: Long,

    @Column(name = "sales_currency", nullable = false, length = 3)
    var salesCurrency: String,

    @Column(name = "status", nullable = false, length = 32)
    var status: String,

    @Column(name = "checkout_url", columnDefinition = "TEXT")
    var checkoutUrl: String? = null,

    @Column(name = "provider_session_id", length = 128)
    var providerSessionId: String? = null,

    @Column(name = "correlation_id", length = 100)
    var correlationId: String? = null,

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