package it.polito.wa2.group8.payments.security

import it.polito.wa2.group8.payments.TestcontainersConfiguration
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Payments table of the role by endpoint matrix (M4), with real HTTP requests and signed
 * tokens: everything is as in production except the key, which is of the test.
 */
@Import(TestcontainersConfiguration::class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "stripe.secret-key=sk_test_fake",
        "stripe.webhook-secret=whsec_test",
        "stripe.success-url=http://localhost/success",
        "stripe.cancel-url=http://localhost/cancel",
    ],
)
class SecurityTest {

    companion object {
        @DynamicPropertySource
        @JvmStatic
        fun keycloak(registry: DynamicPropertyRegistry) {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri") { TestTokens.ISSUER }
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri") { TestTokens.jwkSetUri }
        }
    }

    @Autowired private lateinit var environment: Environment
    @Autowired private lateinit var jsonMapper: JsonMapper

    private fun call(method: String, path: String, token: String?): HttpResponse<String> {
        val port = environment.getRequiredProperty("local.server.port")
        val request = HttpRequest.newBuilder(URI.create("http://localhost:$port$path"))
            .method(method, HttpRequest.BodyPublishers.noBody())
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    }

    private fun assertProblem(status: Int, code: String, response: HttpResponse<String>) {
        assertEquals(status, response.statusCode(), response.body())
        assertEquals("application/problem+json", response.headers().firstValue("Content-Type").orElse(null))
        assertEquals(code, jsonMapper.readTree(response.body())["code"].asString())
    }

    /** 400, and not 401: the webhook is open, but only a request signed by Stripe is accepted. */
    @Test
    fun `the webhook needs the signature of Stripe, not a token`() {
        assertProblem(400, "malformed-request", call("POST", "/api/payments/payment-complete", null))
    }

    @ParameterizedTest
    @ValueSource(strings = ["CUSTOMER", "ORGANIZER", "GATE_STAFF"])
    fun `a user cannot create a payment directly`(role: String) {
        assertProblem(403, "forbidden", call("POST", "/api/v1/payments", TestTokens.token(role)))
    }

    @Test
    fun `only Sales can create a payment`() {
        assertProblem(401, "unauthenticated", call("POST", "/api/v1/payments", null))
        // Any answer except 401 and 403: the request gets past the rules.
        val status = call("POST", "/api/v1/payments", TestTokens.token("SALES_SERVICE")).statusCode()
        assertTrue(status !in listOf(401, 403), "$status")
    }

    // Checkout is the trial endpoint of the M4: it starts a payment for an order that does not exist.
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(
        "GET,  /api/payments/checkout",
        "GET,  /api/payments/payment-complete",
        "GET,  /api/v1/payments",
        "GET,  /api/v1/not-in-the-matrix",
        "GET,  /error",
    )
    fun `everything else is closed`(method: String, path: String) {
        val anonymous = call(method, path, null)
        assertProblem(401, "unauthenticated", anonymous)
        assertEquals("Bearer", anonymous.headers().firstValue("WWW-Authenticate").orElse(null))

        for (role in listOf("CUSTOMER", "ORGANIZER", "GATE_STAFF", "SALES_SERVICE")) {
            assertProblem(403, "forbidden", call(method, path, TestTokens.token(role)))
        }
    }

    /** 401, and not the 403 of a valid token: the token itself is refused. */
    @ParameterizedTest
    @ValueSource(
        strings = ["expired", "wrong issuer", "wrong audience", "forged signature", "unknown key", "alg none", "garbage"]
    )
    fun `a token that is not valid is refused`(problem: String) {
        val token = when (problem) {
            "expired" -> TestTokens.token("SALES_SERVICE", expiresAt = Instant.now().minusSeconds(120))
            "wrong issuer" -> TestTokens.token("SALES_SERVICE", issuer = "http://keycloak.test/realms/other")
            "wrong audience" -> TestTokens.token("SALES_SERVICE", audience = "other-api")
            "forged signature" -> TestTokens.token("SALES_SERVICE", signedWith = TestTokens.forgedKey)
            "unknown key" -> TestTokens.token("SALES_SERVICE", signedWith = TestTokens.unknownKey)
            "alg none" -> TestTokens.unsignedToken("SALES_SERVICE")
            else -> "garbage"
        }

        assertProblem(401, "unauthenticated", call("POST", "/api/v1/payments", token))
    }
}
