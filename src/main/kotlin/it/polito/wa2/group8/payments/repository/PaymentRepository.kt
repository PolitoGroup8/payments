package it.polito.wa2.group8.payments.repository


import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntityI
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface PaymentProviderRepository : JpaRepository<PaymentProviderEntityI, UUID> {
    fun findByCode(code: String): PaymentProviderEntityI?
}

interface PaymentRepository : JpaRepository<PaymentEntity, UUID>