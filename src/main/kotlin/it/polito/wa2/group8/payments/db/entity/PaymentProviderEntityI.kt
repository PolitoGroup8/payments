package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.time.OffsetDateTime

enum class PaymentProviderCode {
    STRIPE, SKRILL
}

@Entity
@Table(name = "payment_providers")
class PaymentProviderEntityI(
    @Column(name = "code", nullable = false, unique = true, length = 50)
    val code: String,

    @Column(name = "display_name", nullable = false, length = 100)
    var displayName: String,

    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,

    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: OffsetDateTime = OffsetDateTime.now(),
) : EntityI()