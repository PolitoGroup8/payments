package it.polito.wa2.group8.payments.repository


import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderDataEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface PaymentProviderRepository : JpaRepository<PaymentProviderEntity, UUID> {
    fun findByCode(code: String): PaymentProviderEntity?
}

interface PaymentRepository : JpaRepository<PaymentEntity, UUID> {
    fun existsBySalesOrderIdAndStatus(salesOrderId: UUID, status: String): Boolean

    @Modifying
    @Query("""
    UPDATE PaymentEntity p
    SET p.status = :status
    WHERE p.id = :paym""")
    fun updateStatus(
        paymentId: UUID,
        status: String
    ): Int

    @Modifying
    @Query("""
    UPDATE PaymentEntity p
    SET p.checkoutUrl = :checkoutUrl
    WHERE p.id = :paymentId
""")
    fun updateCheckoutUrl(
        paymentId: UUID,
        checkoutUrl: String
    ): Int
}

interface PaymentProviderDataRepository : JpaRepository<PaymentProviderDataEntity, UUID> {
    fun existsByPaymentId(paymentId: UUID): Boolean
}