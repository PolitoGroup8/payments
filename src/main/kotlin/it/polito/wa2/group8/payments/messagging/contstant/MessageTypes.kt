package it.polito.wa2.group8.payments.messagging.contstant

enum class MessageTypes(val wireValue: String) {
    PAYMENT_SUCCESS("PAYMENT_SUCCESS"),
    UNKNOWN("UNKNOWN"),
    PAYMENT_REQUESTED("PAYMENT_REQUESTED"),
    PAYMENT_TIMEOUT("PAYMENT_TIMEOUT"),
    PAYMENT_FAILED("PAYMENT_FAILED");

    companion object {
        fun from(value: String?): MessageTypes {
            return entries.firstOrNull { it.wireValue == value } ?: UNKNOWN
        }
    }
}