package it.polito.wa2.group8.payments.messagging.dto

data class PaymentTimeoutEventDTO(
    override val type: String,
    override val message: String,
    override val eventId: String,
    override val occurredAt: String,
    val payload: PaymentTimeoutDTO,
    override val correlationId: String? = null,
) : RabbitEventDTO

data class PaymentTimeoutDTO(
    val orderId: String,
    val paymentId: String,
)
