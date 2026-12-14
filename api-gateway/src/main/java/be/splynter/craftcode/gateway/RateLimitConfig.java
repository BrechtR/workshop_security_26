package be.splynter.craftcode.gateway;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {

	/**
	 * One bucket per client and per user: the client id ("azp") and the subject ("sub") from the validated token.
	 * A partner ERP (client credentials) has one subject, so it keeps one bucket per client.
	 * A public client such as the mobile app is shared by all its users: per user, one modified app
	 * cannot use up the quota of everyone else.
	 * Not the IP address: many users share a NAT or proxy, and an attacker can change IPs.
	 */
	@Bean
	KeyResolver clientKeyResolver() {
		return exchange -> exchange.getPrincipal()
				.filter(JwtAuthenticationToken.class::isInstance)
				.map(JwtAuthenticationToken.class::cast)
				.map(auth -> auth.getToken().getClaimAsString("azp") + ":" + auth.getToken().getSubject())
				.switchIfEmpty(Mono.just("anonymous"));
	}
}
