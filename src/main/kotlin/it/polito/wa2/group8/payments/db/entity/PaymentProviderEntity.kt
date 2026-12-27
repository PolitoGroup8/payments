package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.time.OffsetDateTime


@Entity
@Table(name = "payment_providers")
class PaymentProviderEntity(
    @Column(name = "code", nullable = false, unique = true, length = 50)
    var code: String,

    @Column(name = "display_name", nullable = false, length = 100)
    var displayName: String,

    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,

    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(),
) : EntityI()