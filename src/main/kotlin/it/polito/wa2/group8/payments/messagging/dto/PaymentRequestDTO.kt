package it.polito.wa2.group8.payments.messagging.dto

/**
 * {
 *   "eventId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
 *   "correlationId": "acquisto-prova-1",
 *   "occurredAt": "2026-11-20T20:30:00Z",
 *   "type": "PAYMENT_REQUESTED",
 *   "message": "Payment requested for order",
 *   "payload": {
 *     "orderId": "66666666-6666-6666-6666-666666666661",
 *     "customerId": "11111111-1111-1111-1111-111111111111",
 *     "amount": {
 *       "amount": "75.00",
 *       "currency": "EUR"
 *     },
 *     "providerCode": "STRIPE",
 *     "expiresAt": "2026-11-20T20:45:00Z"
 *   }
 * }
 */

data class PaymentRequestEventDTO(
    override val type: String,
    override val message: String,
    override val eventId: String,
    override val occurredAt: String,
    val payload: PaymentRequestedDTO,
    override val correlationId: String? = null,
) : RabbitEventDTO

data class PaymentRequestedDTO(
    val orderId: String,
    val customerId: String,
    val amount: MoneyDTO,
    val providerCode: String,
    val expiresAt: String,
)
