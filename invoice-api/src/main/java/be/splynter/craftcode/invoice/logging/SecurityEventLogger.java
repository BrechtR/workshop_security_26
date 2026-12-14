package be.splynter.craftcode.invoice.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.security.authorization.AuthorizationEventPublisher;
import org.springframework.security.authorization.SpringAuthorizationEventPublisher;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.FilterInvocation;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Step 6: every denied call is a security event in the log, with user, organisation and resource,
 * so the SOC can see probing (BOLA, BFLA) instead of a silent 403. BOLA probing gives a 404 (an invoice of
 * another organisation does not exist for the caller), so an authenticated 404 is a security event too.
 */
@Configuration
public class SecurityEventLogger {

	private static final Logger log = LoggerFactory.getLogger("security");

	/** Without a publisher, Spring Security does not publish authorization events at all. */
	@Bean
	AuthorizationEventPublisher authorizationEventPublisher(ApplicationEventPublisher publisher) {
		return new SpringAuthorizationEventPublisher(publisher);
	}

	@EventListener
	public void onDenied(AuthorizationDeniedEvent<?> event) {
		securityEvent("authorization_denied", event.getAuthentication().get(), path(event.getSource()));
	}

	/** A 404 for a logged-in caller: an id that is not his. Runs inside the security filter chain. */
	@Bean
	OncePerRequestFilter notFoundSecurityEvents() {
		return new OncePerRequestFilter() {
			@Override
			protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
					throws ServletException, IOException {
				chain.doFilter(request, response);
				Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
				if (response.getStatus() == HttpServletResponse.SC_NOT_FOUND && request.getRequestURI().startsWith("/api/")
						&& authentication instanceof JwtAuthenticationToken) {
					securityEvent("resource_not_found", authentication, request.getRequestURI());
				}
			}
		};
	}

	private static void securityEvent(String action, Authentication authentication, String path) {
		String user = authentication.getName();
		String org = null;
		if (authentication instanceof JwtAuthenticationToken jwt) {
			user = jwt.getToken().getClaimAsString("preferred_username");
			org = jwt.getToken().getClaimAsString("org");
		}
		log.atWarn()
				.setMessage("Security event: {}").addArgument(action)
				.addKeyValue("event.action", action)
				.addKeyValue("user.name", user)
				.addKeyValue("organization.id", org)
				.addKeyValue("url.path", path)
				.log();
	}

	private static String path(Object source) {
		if (source instanceof FilterInvocation invocation) {
			return invocation.getRequestUrl();
		}
		if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
			return attributes.getRequest().getRequestURI();
		}
		return null;
	}
}
