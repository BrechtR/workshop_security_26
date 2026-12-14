package be.splynter.craftcode.gateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step 2: D · a modified app floods the API -> quota per client from step 1 (deck: "Step 2: from threat to check").
 * RED on step-2-start: every user of the mobile app shares one bucket, because they all have azp=invoice-mobile.
 */
class Step2RateLimitTest {

	private final KeyResolver resolver = new RateLimitConfig().clientKeyResolver();

	private String keyFor(String clientId, String subject) {
		Jwt jwt = Jwt.withTokenValue("token").header("alg", "RS256")
				.claim("azp", clientId).subject(subject).build();
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/mobile/invoices"));
		return resolver.resolve(exchange.mutate().principal(Mono.just(new JwtAuthenticationToken(jwt))).build()).block();
	}

	@Test
	@DisplayName("D · Two users of the mobile app each get their own quota")
	void everyUserOfThePublicAppGetsItsOwnBucket() {
		assertThat(keyFor("invoice-mobile", "alice-id")).isNotEqualTo(keyFor("invoice-mobile", "bob-id"));
	}

	@Test
	@DisplayName("D · One user gets the same bucket on every request")
	void oneUserKeepsTheSameBucket() {
		assertThat(keyFor("invoice-mobile", "alice-id")).isEqualTo(keyFor("invoice-mobile", "alice-id"));
	}

	@Test
	@DisplayName("D · Two partner ERPs still get their own quota (step 1)")
	void twoPartnersGetTheirOwnBucket() {
		assertThat(keyFor("partner-acme-erp", "sa-acme")).isNotEqualTo(keyFor("partner-globex-erp", "sa-globex"));
	}
}
