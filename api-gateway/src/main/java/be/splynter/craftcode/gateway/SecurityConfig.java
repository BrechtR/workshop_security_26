package be.splynter.craftcode.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * The gateway checks the token (signature, issuer, expiry) for every request.
 * Only the API itself can check whether the caller may see this invoice.
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityWebFilterChain gateway(ServerHttpSecurity http) {
		return http
				.authorizeExchange(ex -> ex
						.pathMatchers("/actuator/health").permitAll()
						// Browsers cannot send a token on the WebSocket handshake: the notification service
						// checks the token in the STOMP CONNECT frame.
						.pathMatchers("/ws/**").permitAll()
						.anyExchange().authenticated())
				.oauth2ResourceServer(rs -> rs.jwt(Customizer.withDefaults()))
				.csrf(ServerHttpSecurity.CsrfSpec::disable)
				.build();
	}
}
