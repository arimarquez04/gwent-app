package com.arimar.gwent.authservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// Claves propias de los tests (se generan en target/ la primera vez): nunca se tocan las del entorno local.
@SpringBootTest(properties = "gwent.jwt.keys-dir=target/test-jwt-keys")
class AuthServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
