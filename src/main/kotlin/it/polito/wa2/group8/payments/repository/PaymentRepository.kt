package it.polito.wa2.group8.payments.repository


import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderDataEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface PaymentProviderRepository : JpaRepository<PaymentProviderEntity, UUID> {
    fun findByCode(code: String): PaymentProviderEntity?
}

interface PaymentRepository : JpaRepository<PaymentEntity, UUID> {
    fun existsBySalesOrderIdAndStatus(salesOrderId: UUID, status: String): Boolean
}

interface PaymentProviderDataRepository : JpaRepository<PaymentProviderDataEntity, UUID> {
    fun existsByPaymentId(paymentId: UUID): Boolean
}