package be.splynter.craftcode.invoice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain api(HttpSecurity http) throws Exception {
		http
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health").permitAll()
						// The WebSocket handshake carries no token (browsers cannot send one): the client authenticates
						// in the STOMP CONNECT frame instead, see StompAuthenticationInterceptor.
						.requestMatchers("/ws", "/ws/**").permitAll()
						.anyRequest().authenticated())
				.oauth2ResourceServer(rs -> rs.jwt(Customizer.withDefaults()))
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				// Bearer tokens only, no cookies: CSRF does not apply to this API.
				.csrf(csrf -> csrf.disable());
		return http.build();
	}

	/** Keycloak puts the realm roles in a flat "roles" claim (see the realm export). */
	@Bean
	JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(jwt -> {
			List<String> roles = jwt.getClaimAsStringList("roles");
			return roles == null ? List.of() : roles.stream()
					.map(role -> new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()))
					.map(a -> (org.springframework.security.core.GrantedAuthority) a)
					.toList();
		});
		return converter;
	}
}
