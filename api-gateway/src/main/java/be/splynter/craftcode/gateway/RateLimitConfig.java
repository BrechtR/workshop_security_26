package be.splynter.craftcode.gateway;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {

	/**
	 * One bucket per client: the client id ("azp") from the validated token.
	 * Not the IP address: many partners share a NAT or proxy, and an attacker can change IPs.
	 */
	@Bean
	KeyResolver clientKeyResolver() {
		return exchange -> exchange.getPrincipal()
				.filter(JwtAuthenticationToken.class::isInstance)
				.map(JwtAuthenticationToken.class::cast)
				.map(auth -> auth.getToken().getClaimAsString("azp"))
				.switchIfEmpty(Mono.just("anonymous"));
	}
}
