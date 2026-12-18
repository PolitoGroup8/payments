package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.PreUpdate
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.OffsetDateTime

@Entity
@Table(name = "payment_provider_data")
class PaymentProviderDataEntity(
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, unique = true)
    var payment: PaymentEntity,

    @Column(name = "provider_payment_id", nullable = false, unique = true, length = 128)
    var providerPaymentId: String,

    @Column(name = "provider_session_id", nullable = false, length = 128)
    var providerSessionId: String,

    @Column(name = "payment_method_type", length = 64)
    var paymentMethodType: String? = null,

    @Column(name = "failure_code", length = 128)
    var failureCode: String? = null,

    @Column(name = "failure_message", columnDefinition = "TEXT")
    var failureMessage: String? = null,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", columnDefinition = "jsonb")
    var rawPayload: String? = null,

    @Column(name = "processed_at", nullable = false)
    var processedAt: OffsetDateTime = OffsetDateTime.now(),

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