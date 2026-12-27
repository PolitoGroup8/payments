package it.polito.wa2.group8.payments.repository


import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderDataEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

data class UnprocessedPaymentSession(
    val paymentId: UUID,
    val providerSessionId: String,
    val correlationId: String?,
)

interface PaymentProviderRepository : JpaRepository<PaymentProviderEntity, UUID> {
    fun findByCode(code: String): PaymentProviderEntity?
}

interface PaymentRepository : JpaRepository<PaymentEntity, UUID> {
    fun existsBySalesOrderIdAndStatus(salesOrderId: UUID, status: String): Boolean

    @Query("""
    SELECT new it.polito.wa2.group8.payments.repository.UnprocessedPaymentSession(
        p.id, p.providerSessionId, p.correlationId
    )
    FROM PaymentEntity p
    WHERE p.status = 'UNPROCESSED'
      AND p.providerSessionId IS NOT NULL
      AND p.createdAt <= :cutoff
    ORDER BY p.createdAt ASC""")
    fun findStaleUnprocessedSessions(
        @Param("cutoff") cutoff: OffsetDateTime,
    ): List<UnprocessedPaymentSession>

    @Modifying
    @Transactional
    @Query("""
    UPDATE PaymentEntity p
    SET p.status = :status, p.updatedAt = CURRENT_TIMESTAMP
    WHERE p.id = :paymentId""")
    fun updateStatus(
        paymentId: UUID,
        status: String
    ): Int

    @Modifying
    @Query("""
    UPDATE PaymentEntity p
    SET p.status = 'SUCCEEDED', p.updatedAt = CURRENT_TIMESTAMP
    WHERE p.id = :paymentId AND p.status = 'UNPROCESSED'""")
    fun markSucceededIfUnprocessed(
        paymentId: UUID
    ): Int

    @Modifying
    @Query("""
    UPDATE PaymentEntity p
    SET p.status = 'EXPIRED', p.updatedAt = CURRENT_TIMESTAMP
    WHERE p.id = :paymentId AND p.status = 'UNPROCESSED'""")
    fun markExpiredIfUnprocessed(
        paymentId: UUID
    ): Int

    @Modifying
    @Transactional
    @Query("""
    UPDATE PaymentEntity p
    SET p.checkoutUrl = :checkoutUrl, p.providerSessionId = :providerSessionId, p.updatedAt = CURRENT_TIMESTAMP
    WHERE p.id = :paymentId
""")
    fun updateCheckoutSession(
        paymentId: UUID,
        checkoutUrl: String,
        providerSessionId: String,
    ): Int
}

interface PaymentProviderDataRepository : JpaRepository<PaymentProviderDataEntity, UUID> {
    fun existsByPaymentId(paymentId: UUID): Boolean
}