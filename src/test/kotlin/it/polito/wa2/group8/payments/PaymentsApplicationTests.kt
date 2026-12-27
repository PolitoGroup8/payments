package it.polito.wa2.group8.payments

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

@Import(TestcontainersConfiguration::class)
@SpringBootTest
class PaymentsApplicationTests {

	@Test
	fun contextLoads() {
	}

}
