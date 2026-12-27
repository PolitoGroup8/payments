package it.polito.wa2.group8.payments.correlation

import com.stripe.Stripe
import com.stripe.net.Webhook
import com.sun.net.httpserver.HttpServer
import it.polito.wa2.group8.payments.TestcontainersConfiguration
import it.polito.wa2.group8.payments.domain.types.Amount
import it.polito.wa2.group8.payments.domain.types.Currency
import it.polito.wa2.group8.payments.domain.types.EntityId
import it.polito.wa2.group8.payments.domain.types.PaymentStatus
import it.polito.wa2.group8.payments.repository.PaymentRepository
import it.polito.wa2.group8.payments.service.StripePaymentService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checkout and confirmation against a fake Stripe server: needs Docker, not the real Stripe. */
@Import(TestcontainersConfiguration::class)
@SpringBootTest(
    properties = [
        "stripe.secret-key=sk_test_fake",
        "stripe.webhook-secret=$WEBHOOK_SECRET",
        "stripe.success-url=http://localhost/success",
        "stripe.cancel-url=http://localhost/cancel",
    ]
)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
class CheckoutCorrelationTest {

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var payments: PaymentRepository
    @Autowired lateinit var stripePayments: StripePaymentService

    private lateinit var fakeStripe: HttpServer
    private val realStripe = Stripe.getApiBase()

    @BeforeEach
    fun startFakeStripe() {
        payments.deleteAll()
        fakeStripe = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        fakeStripe.createContext("/v1/checkout/sessions") { exchange ->
            val body = """{"id":"cs_1","object":"checkout.session","url":"http://localhost/pay"}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        fakeStripe.start()
        Stripe.overrideApiBase("http://localhost:${fakeStripe.address.port}")
    }

    @AfterEach
    fun stopFakeStripe() {
        Stripe.overrideApiBase(realStripe)
        fakeStripe.stop(0)
    }

    @Test
    fun `the Stripe confirmation continues with the id of the checkout`(output: CapturedOutput) {
        CorrelationId.with("corr-checkout-1") {
            stripePayments.startStripeCheckout(
                Amount(2500), Currency("EUR"), EntityId(UUID.randomUUID()), EntityId(UUID.randomUUID())
            )
        }

        val payment = payments.findAll().single()
        assertEquals("corr-checkout-1", payment.correlationId)

        // As Stripe sends it: signed, and without our header.
        val event = """
            {"id":"evt_1","object":"event","api_version":"${Stripe.API_VERSION}","type":"checkout.session.completed",
             "data":{"object":{"id":"cs_1","object":"checkout.session","client_reference_id":"${payment.id}","payment_intent":"pi_1"}}}
        """.trimIndent()
        val time = System.currentTimeMillis() / 1000
        val signature = Webhook.Util.computeHmacSha256(WEBHOOK_SECRET, "$time.$event")
        mvc.post("/api/payments/payment-complete") {
            contentType = MediaType.APPLICATION_JSON
            content = event
            header("Stripe-Signature", "t=$time,v1=$signature")
        }.andExpect { status { isOk() } }

        // The webhook is only stored: a scheduled job confirms the payment shortly after.
        val deadline = System.nanoTime() + 15_000_000_000
        while (payments.findById(payment.id).get().status == PaymentStatus.UNPROCESSED.name && System.nanoTime() < deadline) {
            Thread.sleep(200)
        }
        assertEquals(PaymentStatus.SUCCEEDED.name, payments.findById(payment.id).get().status)
        val confirmation = output.all.lines().single { "Payment ${payment.id} succeeded" in it }
        assertTrue("[corr-checkout-1]" in confirmation, confirmation)
    }
}

private const val WEBHOOK_SECRET = "whsec_test"
