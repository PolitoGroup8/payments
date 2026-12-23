package it.polito.wa2.group8.payments.repository


import it.polito.wa2.group8.payments.db.entity.PaymentEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderDataEntity
import it.polito.wa2.group8.payments.db.entity.PaymentProviderEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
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
        p.id, d.providerSessionId, p.correlationId
    )
    FROM PaymentEntity p
    JOIN PaymentProviderDataEntity d ON d.payment.id = p.id
    WHERE p.status = 'UNPROCESSED'
      AND p.createdAt <= :cutoff
    ORDER BY p.createdAt ASC""")
    fun findStaleUnprocessedSessions(
        @Param("cutoff") cutoff: OffsetDateTime,
    ): List<UnprocessedPaymentSession>

    @Modifying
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
    @Query("""
    UPDATE PaymentEntity p
    SET p.checkoutUrl = :checkoutUrl, p.updatedAt = CURRENT_TIMESTAMP
    WHERE p.id = :paymentId
""")
    fun updateCheckoutUrl(
        paymentId: UUID,
        checkoutUrl: String
    ): Int
}

interface PaymentProviderDataRepository : JpaRepository<PaymentProviderDataEntity, UUID> {
    fun existsByPaymentId(paymentId: UUID): Boolean

    @Modifying
    @Query("""
    UPDATE PaymentProviderDataEntity d
    SET d.providerPaymentId = COALESCE(:providerPaymentId, d.providerPaymentId),
        d.providerSessionId = :providerSessionId,
        d.paymentMethodType = COALESCE(:paymentMethodType, d.paymentMethodType),
        d.rawPayload = :rawPayload,
        d.processedAt = CURRENT_TIMESTAMP,
        d.updatedAt = CURRENT_TIMESTAMP
    WHERE d.payment.id = :paymentId""")
    fun updateProviderData(
        @Param("paymentId") paymentId: UUID,
        @Param("providerPaymentId") providerPaymentId: String?,
        @Param("providerSessionId") providerSessionId: String,
        @Param("paymentMethodType") paymentMethodType: String?,
        @Param("rawPayload") rawPayload: String,
    ): Int
}