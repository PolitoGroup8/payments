package it.polito.wa2.group8.payments.messagging.contstant

object RabbitExchanges {
    const val ORDERS_EVENTS_EXCHANGE = "orders-events"
    const val PAYMENTS_EVENTS_EXCHANGE = "payments-events"
}

object RabbitRoutingKeys {
    const val ORDER_PAID_ROUTING_KEY = "order.paid"
    const val PAYMENT_SUCCEEDED_ROUTING_KEY = "#"
}

object RabbitQueues {
    const val PAYMENTS_EVENTS_QUEUE = "sales.payments-events"
}