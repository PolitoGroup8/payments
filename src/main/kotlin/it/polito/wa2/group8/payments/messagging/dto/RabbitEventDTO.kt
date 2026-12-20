package it.polito.wa2.group8.payments.messagging.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo

@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.EXISTING_PROPERTY,
    property = "type",
    visible = true,
    defaultImpl = UnknownEventDTO::class,
)
@JsonSubTypes(
    JsonSubTypes.Type(
        value = PaymentRequestEventDTO::class, name = "PAYMENT_REQUEST"
    ),
)
@JsonIgnoreProperties(ignoreUnknown = true)
interface RabbitEventDTO {
    val eventId: String
    val occurredAt: String
    val type: String
    val message: String

    /** Id that follows the purchase through the services (package correlation). Null if the sender did not set it. */
    val correlationId: String?
}

data class UnknownEventDTO(
    override val eventId: String = "",
    override val occurredAt: String = "",
    override val type: String = "",
    override val message: String = "",
    override val correlationId: String? = null,
) : RabbitEventDTO